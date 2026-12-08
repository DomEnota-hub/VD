package com.domenota.arcanum.database

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.net.URI
import kotlinx.coroutines.flow.Flow

@Entity(tableName="person_sources",primaryKeys=["personId","url"],foreignKeys=[
    ForeignKey(entity=PersonEntity::class,parentColumns=["id"],childColumns=["personId"],onDelete=ForeignKey.CASCADE)
])
data class PersonSourceEntity(val personId:String,val url:String,val title:String)

@Entity(tableName="person_auto_tags",primaryKeys=["personId","tagId"],foreignKeys=[
    ForeignKey(entity=PersonEntity::class,parentColumns=["id"],childColumns=["personId"],onDelete=ForeignKey.CASCADE),
    ForeignKey(entity=TagEntity::class,parentColumns=["id"],childColumns=["tagId"],onDelete=ForeignKey.CASCADE)
],indices=[Index("tagId")])
data class PersonAutoTagEntity(val personId:String,val tagId:String)

/** Only user-entered ordinary web URLs; never file/content/intent URI or credentials. */
fun validPersonSourceUrl(raw:String):String? {
    val url=raw.trim()
    if(url.length !in 1..2048 || url.any{it.isWhitespace() || it.isISOControl()})return null
    val uri=runCatching{URI(url)}.getOrNull() ?: return null
    return url.takeIf {
        uri.scheme?.lowercase(java.util.Locale.ROOT) in setOf("https","http") &&
        !uri.host.isNullOrBlank() && uri.rawUserInfo==null && uri.port in -1..65535
    }
}

/** The trigger fires only for a newly inserted direct person link. A template is
 * an assignment recipe, not an ownership relation. No reverse/delete trigger.
 * Existing tags are not touched, and old links are never silently backfilled. */
fun installPersonAutoTags(db:SupportSQLiteDatabase) {
    db.execSQL("""CREATE TRIGGER IF NOT EXISTS person_auto_tags_on_link
        AFTER INSERT ON media_people
        WHEN EXISTS (SELECT 1 FROM media m WHERE m.id=NEW.mediaId AND m.trashedAt IS NULL AND m.kind IN ('IMAGE','VIDEO'))
        BEGIN
            INSERT OR IGNORE INTO media_tags(mediaId,tagId)
            SELECT NEW.mediaId,a.tagId FROM person_auto_tags a WHERE a.personId=NEW.personId
            AND NOT EXISTS (SELECT 1 FROM media_tags mt WHERE mt.mediaId=NEW.mediaId AND mt.tagId=a.tagId);
        END""")
}

val MIGRATION_9_10=object:Migration(9,10) {
    override fun migrate(db:SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS person_sources (personId TEXT NOT NULL,url TEXT NOT NULL,title TEXT NOT NULL,
            PRIMARY KEY(personId,url),FOREIGN KEY(personId) REFERENCES people(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS person_auto_tags (personId TEXT NOT NULL,tagId TEXT NOT NULL,
            PRIMARY KEY(personId,tagId),FOREIGN KEY(personId) REFERENCES people(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(tagId) REFERENCES tags(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_person_auto_tags_tagId ON person_auto_tags(tagId)")
        installPersonAutoTags(db)
    }
}

data class PersonTemplateLabel(val personId:String,val personName:String,val tagId:String,val tagName:String)

@Dao
abstract class PersonExtrasDao {
    @Query("""SELECT p.id AS personId,p.name AS personName,t.id AS tagId,t.name AS tagName
        FROM person_auto_tags a JOIN people p ON p.id=a.personId JOIN tags t ON t.id=a.tagId
        WHERE a.personId IN (:people) ORDER BY p.normalizedName,t.normalizedName,p.id,t.id""")
    abstract fun templateLabels(people:List<String>):Flow<List<PersonTemplateLabel>>
    @Query("SELECT * FROM tags WHERE id IN (:ids) ORDER BY normalizedName,id")
    abstract fun selectedTagLabels(ids:List<String>):Flow<List<TagEntity>>
    @Query("SELECT * FROM person_sources WHERE personId=:person ORDER BY title COLLATE NOCASE,url")
    abstract fun sources(person:String):Flow<List<PersonSourceEntity>>
    @Query("SELECT * FROM person_sources WHERE personId=:person AND url=:url")
    protected abstract suspend fun source(person:String,url:String):PersonSourceEntity?
    @Query("SELECT tagId FROM person_auto_tags WHERE personId=:person ORDER BY tagId")
    abstract fun autoTags(person:String):Flow<List<String>>
    @Query("SELECT tagId FROM person_auto_tags WHERE personId=:person")
    abstract suspend fun autoTagIds(person:String):List<String>
    @Query("SELECT COUNT(*) FROM people WHERE id=:person")
    protected abstract suspend fun personExists(person:String):Int
    @Query("SELECT COUNT(*) FROM tags WHERE id=:tag")
    protected abstract suspend fun tagExists(tag:String):Int
    @Upsert protected abstract suspend fun putSource(row:PersonSourceEntity)
    @Query("DELETE FROM person_sources WHERE personId=:person AND url=:url")
    protected abstract suspend fun deleteSourceRow(person:String,url:String):Int
    @Insert(onConflict=OnConflictStrategy.IGNORE)
    protected abstract suspend fun addTemplate(row:PersonAutoTagEntity)
    @Query("DELETE FROM person_auto_tags WHERE personId=:person AND tagId=:tag")
    protected abstract suspend fun removeTemplate(person:String,tag:String)
    @Query("""INSERT OR IGNORE INTO media_tags(mediaId,tagId)
        SELECT p.mediaId,:tag FROM media_people p JOIN media m ON m.id=p.mediaId
        WHERE p.personId=:person AND m.trashedAt IS NULL AND m.kind IN ('IMAGE','VIDEO')
        AND NOT EXISTS(SELECT 1 FROM media_tags mt WHERE mt.mediaId=p.mediaId AND mt.tagId=:tag)""")
    protected abstract suspend fun applyNewTag(person:String,tag:String)

    @Transaction
    open suspend fun saveSource(person:String,oldUrl:String?,title:String,rawUrl:String,authorized:()->Boolean) {
        requireCatalogAccess(authorized);check(personExists(person)==1)
        val url=requireNotNull(validPersonSourceUrl(rawUrl))
        val label=title.trim();require(label.length in 1..120)
        if(oldUrl!=null)check(source(person,oldUrl)!=null){"SOURCE_CHANGED"}
        if(oldUrl!=url)check(source(person,url)==null){"SOURCE_DUPLICATE"}
        if(oldUrl!=null && oldUrl!=url)check(deleteSourceRow(person,oldUrl)==1)
        putSource(PersonSourceEntity(person,url,label))
        requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun removeSource(person:String,url:String,authorized:()->Boolean) {
        requireCatalogAccess(authorized);check(deleteSourceRow(person,url)==1)
        requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun saveAutoTags(person:String,baseline:Set<String>,selected:Set<String>,applyExisting:Boolean,authorized:()->Boolean) {
        requireCatalogAccess(authorized);check(personExists(person)==1)
        val previous=autoTagIds(person).toSet()
        check(previous==baseline){"AUTOTAGS_CHANGED"}
        val added=selected-previous
        for(tag in previous-selected){requireCatalogAccess(authorized);removeTemplate(person,tag)}
        for(tag in added){
            requireCatalogAccess(authorized);check(tagExists(tag)==1)
            addTemplate(PersonAutoTagEntity(person,tag))
            if(applyExisting)applyNewTag(person,tag)
        }
        requireCatalogAccess(authorized)
    }
}

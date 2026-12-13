package com.domenota.arcanum.database

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

enum class RuleState { ANY, YES, NO }

/** Only typed, bounded criteria. All query parameters are bound; no persisted SQL. */
data class SmartCollectionRule(
    val mode: MatchMode,
    val kind: LibraryKind = LibraryKind.ALL,
    val favorite: RuleState = RuleState.ANY,
    val watched: RuleState = RuleState.ANY,
    val categoryId: String? = null,
    val tags: Set<String> = emptySet(),
    val people: Set<String> = emptySet()
) {
    init {
        require(tags.size + people.size <= 40)
        require((tags + people + listOfNotNull(categoryId)).all { it.isNotBlank() && it.length <= 160 && '\n' !in it })
        require(kind != LibraryKind.ALL || favorite != RuleState.ANY || watched != RuleState.ANY ||
            categoryId != null || tags.isNotEmpty() || people.isNotEmpty())
    }
    internal fun predicate(): CatalogStatement {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<Any>()
        if (kind != LibraryKind.ALL) { clauses += "m.kind=?"; args += kind.name }
        if (favorite != RuleState.ANY) { clauses += "m.favorite=?"; args += if(favorite==RuleState.YES) 1 else 0 }
        if (watched != RuleState.ANY) {
            clauses += "(m.kind IN ('VIDEO','PDF') AND coalesce(vs.watched,0)=?)"
            args += if(watched==RuleState.YES) 1 else 0
        }
        categoryId?.let { clauses += "m.categoryId=?"; args += it }
        tags.sorted().forEachIndexed { index,id ->
            val p = ":smart_tag_$index"
            clauses += "(EXISTS(SELECT 1 FROM media_tags l WHERE l.mediaId=m.id AND l.tagId=$p) OR EXISTS(SELECT 1 FROM marker_tags l JOIN video_markers v ON v.id=l.markerId WHERE v.mediaId=m.id AND l.tagId=$p) OR EXISTS(SELECT 1 FROM bookmark_tags l JOIN pdf_bookmarks b ON b.id=l.bookmarkId WHERE b.mediaId=m.id AND l.tagId=$p))"
            args += id
        }
        people.sorted().forEachIndexed { index,id ->
            val p = ":smart_person_$index"
            clauses += "(EXISTS(SELECT 1 FROM media_people l WHERE l.mediaId=m.id AND l.personId=$p) OR EXISTS(SELECT 1 FROM marker_people l JOIN video_markers v ON v.id=l.markerId WHERE v.mediaId=m.id AND l.personId=$p) OR EXISTS(SELECT 1 FROM collection_people l JOIN media_collections c ON c.collectionId=l.collectionId WHERE c.mediaId=m.id AND l.personId=$p))"
            args += id
        }
        return CatalogStatement(clauses.joinToString(if(mode==MatchMode.ALL) " AND " else " OR ", "(", ")"),args)
    }
}

enum class OrganizationIssue(internal val predicate: String) {
    WITHOUT_TAGS("NOT EXISTS(SELECT 1 FROM media_tags t WHERE t.mediaId=m.id)"),
    WITHOUT_PEOPLE("m.kind IN ('IMAGE','VIDEO') AND NOT EXISTS(SELECT 1 FROM media_people p WHERE p.mediaId=m.id) AND NOT EXISTS(SELECT 1 FROM marker_people p JOIN video_markers v ON v.id=p.markerId WHERE v.mediaId=m.id) AND NOT EXISTS(SELECT 1 FROM collection_people p JOIN media_collections c ON c.collectionId=p.collectionId WHERE c.mediaId=m.id)"),
    WITHOUT_CATEGORY("m.kind IN ('IMAGE','VIDEO') AND m.categoryId IS NULL"),
    DUPLICATES("m.sha256 IS NOT NULL AND length(m.sha256)=64 AND EXISTS(SELECT 1 FROM media d WHERE d.id!=m.id AND d.trashedAt IS NULL AND d.sha256=m.sha256 AND d.sizeBytes=m.sizeBytes)"),
    INCOMPLETE("trim(m.title)=''")
}

/** Kept separate from ordinary membership tables: no import/assignment side effects.
 * Deleted referenced IDs do not silently broaden a saved condition. */
@Entity(tableName="smart_collections")
data class SmartCollectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val normalizedName: String = "",
    val matchMode: String = "ALL",
    val mediaKind: String = "ALL",
    val favoriteState: String = "ANY",
    val watchedState: String = "ANY",
    val categoryId: String? = null,
    val tagIds: String = "",
    val personIds: String = ""
) {
    fun rule() = SmartCollectionRule(MatchMode.valueOf(matchMode), LibraryKind.valueOf(mediaKind),
        RuleState.valueOf(favoriteState), RuleState.valueOf(watchedState), categoryId,
        decodeRuleIds(tagIds), decodeRuleIds(personIds))
}

fun decodeRuleIds(value: String): Set<String> = if(value.isEmpty()) emptySet() else value.split('\n').toSet()
fun encodeRuleIds(ids: Set<String>): String {
    require(ids.size <= 40 && ids.all { it.isNotBlank() && it.length<=160 && '\n' !in it })
    return ids.sorted().joinToString("\n")
}

@Dao
abstract class SmartCollectionDao {
    @Query("SELECT * FROM smart_collections WHERE (:term='' OR instr(normalizedName,:term)>0) ORDER BY normalizedName,id LIMIT :limit OFFSET :offset")
    abstract fun directory(term: String, limit: Int=100, offset: Int=0): Flow<List<SmartCollectionEntity>>
    @Query("SELECT * FROM smart_collections WHERE id=:id")
    abstract fun observe(id: String): Flow<SmartCollectionEntity?>
    @Insert(onConflict=OnConflictStrategy.REPLACE)
    protected abstract suspend fun write(row: SmartCollectionEntity)
    @Query("DELETE FROM smart_collections WHERE id=:id")
    protected abstract suspend fun remove(id: String)

    @Transaction
    open suspend fun save(row: SmartCollectionEntity, authorized: ()->Boolean) {
        requireCatalogAccess(authorized)
        val name = catalogName(row.name)
        require(row.id.isNotBlank() && name.length in 1..120)
        row.rule()
        write(row.copy(name=name,normalizedName=catalogKey(name)))
        requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun delete(id: String, authorized: ()->Boolean) {
        requireCatalogAccess(authorized)
        remove(id)
        requireCatalogAccess(authorized)
    }
}

val MIGRATION_13_14 = object : Migration(13,14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS smart_collections (
            id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, normalizedName TEXT NOT NULL,
            matchMode TEXT NOT NULL, mediaKind TEXT NOT NULL, favoriteState TEXT NOT NULL,
            watchedState TEXT NOT NULL, categoryId TEXT, tagIds TEXT NOT NULL, personIds TEXT NOT NULL)""")
    }
}

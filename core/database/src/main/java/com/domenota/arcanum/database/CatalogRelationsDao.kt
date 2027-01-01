package com.domenota.arcanum.database

import androidx.room.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

fun catalogName(value: String): String = Normalizer.normalize(value.trim().replace(Regex("\\s+"), " "), Normalizer.Form.NFKC)
fun catalogKey(value: String): String = catalogName(value).lowercase(Locale.ROOT).replace('ё', 'е')
fun requireCatalogAccess(authorized: () -> Boolean) { if (!authorized()) throw CancellationException("Catalog access revoked") }

data class DirectoryRow(val id: String, val name: String, val count: Int, val kind: String = "", val description: String = "", val warning: Boolean = false)
data class MaterialRelations(val collections: List<CollectionEntity>, val people: List<PersonEntity>)
data class SeriesProgress(val episodes:Int,val watched:Int)
data class SeriesEpisodeInfo(val season: Int?,val episode: Int?,val watched: Boolean,val viewedMillis: Long)

@Dao
abstract class CatalogRelationsDao {
    @Insert protected abstract suspend fun insertCollection(row: CollectionEntity)
    @Update protected abstract suspend fun updateCollection(row: CollectionEntity): Int
    @Query("SELECT * FROM collections WHERE id=:id") abstract suspend fun collection(id: String): CollectionEntity?
    @Query("SELECT * FROM collections WHERE id=:id") abstract fun observeCollection(id:String): Flow<CollectionEntity?>
    @Query("SELECT * FROM collections WHERE kind='SERIES' AND normalizedName=:key ORDER BY id LIMIT 2")
    protected abstract suspend fun exactCycles(key:String):List<CollectionEntity>
    @Query("SELECT COUNT(*) FROM media_collections WHERE collectionId=:id")
    protected abstract suspend fun memberCount(id:String):Int

    /** Exact-name resolution is transactional; never overwrite a matching collection. */
    @Transaction
    open suspend fun createOrSelectCycle(id:String,name:String,layout:String,authorized:()->Boolean):String {
        requireCatalogAccess(authorized)
        require(catalogName(name).length in 1..120 && layout in setOf("SEASONS","SEQUENCE"))
        val existing=exactCycles(catalogKey(name))
        check(existing.size<=1) {"AMBIGUOUS_CYCLE_NAME"}
        existing.firstOrNull()?.let { requireCatalogAccess(authorized);return it.id }
        check(collection(id)==null)
        insertCollection(CollectionEntity(id,catalogName(name),kind="SERIES",
            normalizedName=catalogKey(name),cycleLayout=layout))
        requireCatalogAccess(authorized)
        return id
    }
    @Query("SELECT id FROM people WHERE normalizedName=:key UNION SELECT personId FROM person_aliases WHERE normalizedName=:key LIMIT 2")
    protected abstract suspend fun exactPeople(key:String):List<String>
    @Query("SELECT id FROM tags WHERE replace(normalizedName,'ё','е')=:key UNION SELECT tagId FROM tag_aliases WHERE normalizedName=:key LIMIT 2")
    protected abstract suspend fun exactTagsForAssignment(key:String):List<String>
    @Query("SELECT id FROM categories WHERE normalizedName=:key ORDER BY id LIMIT 2")
    protected abstract suspend fun exactCategories(key:String):List<String>
    @Query("SELECT id FROM collections WHERE kind='PLAIN' AND normalizedName=:key ORDER BY id LIMIT 2")
    protected abstract suspend fun exactPlainCollections(key:String):List<String>

    @Transaction
    open suspend fun assignmentMatches(kind:String,name:String,authorized:()->Boolean):List<String> {
        requireCatalogAccess(authorized)
        val key=catalogKey(name)
        val matches=when(kind) {
            "TAG"->exactTagsForAssignment(key)
            "PERSON"->exactPeople(key)
            "CATEGORY"->exactCategories(key)
            "COLLECTION"->exactPlainCollections(key)
            else->error("Unsupported assignment")
        }
        requireCatalogAccess(authorized)
        return matches
    }

    /** Recheck exact names/aliases inside the write transaction, not just
     * the currently visible search page. Never overwrite an existing entity. */
    @Transaction
    open suspend fun createOrSelectAssignment(kind:String,name:String,authorized:()->Boolean):String {
        requireCatalogAccess(authorized)
        val clean=catalogName(name)
        require(clean.length in 1..120)
        val matches=assignmentMatches(kind,clean,authorized)
        check(matches.size<=1) {"AMBIGUOUS_ASSIGNMENT"}
        matches.firstOrNull()?.let {return it}
        val id=UUID.randomUUID().toString()
        when(kind) {
            "TAG"->saveTag(id,clean,emptyList(),emptyList(),authorized)
            "PERSON"->savePerson(PersonEntity(id,clean,catalogKey(clean)),emptyList(),emptyList(),authorized)
            "CATEGORY"->saveCategory(CategoryEntity(id,clean),authorized)
            "COLLECTION"->saveCollection(CollectionEntity(id,clean),authorized)
            else->error("Unsupported assignment")
        }
        requireCatalogAccess(authorized)
        return id
    }

    @Query("SELECT * FROM people WHERE id=:id") abstract suspend fun person(id: String): PersonEntity?
    @Query("SELECT COUNT(*) FROM people WHERE normalizedName=:key AND id!=:except")
    abstract fun matchingPersonNames(key: String,except: String): Flow<Int>
    @Query("SELECT c.* FROM collections c JOIN media_collections l ON l.collectionId=c.id WHERE l.mediaId=:id ORDER BY c.sortOrder,c.name,c.id")
    abstract suspend fun materialCollections(id: String): List<CollectionEntity>
    @Query("SELECT p.* FROM people p JOIN media_people l ON l.personId=p.id WHERE l.mediaId=:id ORDER BY p.normalizedName,p.id")
    abstract suspend fun materialPeople(id: String): List<PersonEntity>
    @Query("SELECT * FROM media_collections WHERE mediaId=:id ORDER BY collectionId")
    abstract suspend fun memberships(id: String): List<MediaCollectionEntity>
    @Query("SELECT * FROM person_aliases WHERE personId=:id ORDER BY normalizedName") abstract suspend fun personAliases(id: String): List<PersonAliasEntity>
    @Query("SELECT * FROM tag_aliases WHERE tagId=:id ORDER BY normalizedName") abstract suspend fun tagAliases(id: String): List<TagAliasEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addCollection(link: MediaCollectionEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addPerson(link: MediaPersonEntity)
    @Query("DELETE FROM media_collections WHERE mediaId=:media AND collectionId=:collection")
    abstract suspend fun removeCollectionLink(media: String, collection: String): Int
    @Query("DELETE FROM media_people WHERE mediaId=:media AND personId=:person")
    abstract suspend fun removePersonLink(media: String, person: String): Int
    @Query("SELECT COUNT(*) FROM media WHERE id=:id AND trashedAt IS NULL") protected abstract suspend fun active(id: String): Int
    @Query("""SELECT c.id,c.name,COUNT(m.id) AS count,c.kind,c.description,0 AS warning FROM collections c
        LEFT JOIN media_collections l ON l.collectionId=c.id LEFT JOIN media m ON m.id=l.mediaId AND m.trashedAt IS NULL
        WHERE :term='' OR instr(c.normalizedName,:term)>0 GROUP BY c.id
        ORDER BY c.sortOrder,c.name COLLATE NOCASE,c.id LIMIT :limit OFFSET :offset""")
    abstract fun collections(term: String, limit: Int = 200, offset: Int = 0): Flow<List<DirectoryRow>>
    @Query("""SELECT c.id,c.name,COUNT(m.id) AS count,c.kind,c.description,0 AS warning FROM collections c
        LEFT JOIN media_collections l ON l.collectionId=c.id LEFT JOIN media m ON m.id=l.mediaId AND m.trashedAt IS NULL
        WHERE c.kind='SERIES' AND (:term='' OR instr(c.normalizedName,:term)>0) GROUP BY c.id
        ORDER BY c.sortOrder,c.normalizedName,c.id LIMIT :limit OFFSET :offset""")
    abstract fun seriesDirectory(term: String,limit: Int=50,offset: Int=0): Flow<List<DirectoryRow>>
    @Query("""SELECT p.id,p.name,COUNT(DISTINCT m.id) AS count,'' AS kind,p.description,0 AS warning FROM people p
        LEFT JOIN (SELECT personId,mediaId FROM media_people UNION SELECT l.personId,v.mediaId FROM marker_people l JOIN video_markers v ON v.id=l.markerId UNION SELECT p.personId,c.mediaId FROM collection_people p JOIN media_collections c ON c.collectionId=p.collectionId) l ON l.personId=p.id
        LEFT JOIN media m ON m.id=l.mediaId AND m.trashedAt IS NULL
        WHERE (:term='' OR instr(p.normalizedName,:term)>0 OR EXISTS(SELECT 1 FROM person_aliases a WHERE a.personId=p.id AND instr(a.normalizedName,:term)>0))
        AND (:unused=0 OR (NOT EXISTS(SELECT 1 FROM media_people WHERE personId=p.id) AND NOT EXISTS(SELECT 1 FROM marker_people WHERE personId=p.id) AND NOT EXISTS(SELECT 1 FROM collection_people WHERE personId=p.id)))
        GROUP BY p.id ORDER BY
        CASE WHEN :sort='DATE' THEN p.createdAt IS NULL ELSE 0 END,
        CASE WHEN :sort='DATE' AND :reverse=0 THEN p.createdAt END DESC,
        CASE WHEN :sort='DATE' AND :reverse=1 THEN p.createdAt END ASC,
        CASE WHEN :sort='COUNT' AND :reverse=0 THEN COUNT(DISTINCT m.id) END DESC,
        CASE WHEN :sort='COUNT' AND :reverse=1 THEN COUNT(DISTINCT m.id) END ASC,
        CASE WHEN :sort='NAME' AND :reverse=1 THEN p.normalizedName END DESC,
        p.normalizedName,p.id LIMIT :limit OFFSET :offset""")
    abstract fun people(term: String, limit: Int = 200, offset: Int = 0, unused: Boolean=false,sort:String="NAME",reverse:Boolean=false): Flow<List<DirectoryRow>>
    @Insert protected abstract suspend fun insertPerson(row: PersonEntity)
    @Update protected abstract suspend fun updatePerson(row: PersonEntity): Int
    @Insert(onConflict = OnConflictStrategy.IGNORE) protected abstract suspend fun insertPersonAlias(row: PersonAliasEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) protected abstract suspend fun insertTagAlias(row: TagAliasEntity)
    @Query("DELETE FROM person_aliases WHERE personId=:id AND normalizedName=:key") protected abstract suspend fun removePersonAlias(id: String, key: String)
    @Query("DELETE FROM tag_aliases WHERE tagId=:id AND normalizedName=:key") protected abstract suspend fun removeTagAlias(id: String, key: String)
    @Query("DELETE FROM collections WHERE id=:id") protected abstract suspend fun deleteCollectionRow(id: String): Int
    @Query("DELETE FROM people WHERE id=:id") protected abstract suspend fun deletePersonRow(id: String): Int
    @Query("DELETE FROM tags WHERE id=:id") protected abstract suspend fun deleteTagRow(id: String): Int
    @Query("SELECT * FROM tags WHERE id=:id") abstract suspend fun tag(id: String): TagEntity?
    @Query("""SELECT t.* FROM tags t JOIN media_tags link ON link.tagId=t.id
        WHERE link.mediaId=:mediaId ORDER BY t.normalizedName,t.id""")
    abstract suspend fun materialTags(mediaId: String): List<TagEntity>

    @Query("SELECT name FROM tags WHERE warning=1 AND normalizedName IN (:normalizedNames)")
    abstract fun observeWarningTagNames(normalizedNames: Set<String>): Flow<List<String>>

    @Update protected abstract suspend fun updateTag(row: TagEntity): Int
    @Insert protected abstract suspend fun insertTag(row: TagEntity)

    @Query("SELECT * FROM categories WHERE id=:id") abstract suspend fun category(id: String): CategoryEntity?
    @Query("SELECT * FROM categories ORDER BY sortOrder,name,id LIMIT :limit OFFSET :offset")
    abstract suspend fun categoryPage(limit: Int=200,offset: Int=0): List<CategoryEntity>
    @Insert protected abstract suspend fun insertCategory(row: CategoryEntity)
    @Update protected abstract suspend fun updateCategory(row: CategoryEntity): Int
    @Query("DELETE FROM categories WHERE id=:id") protected abstract suspend fun deleteCategoryRow(id: String): Int
    @Transaction
    open suspend fun saveCategory(row: CategoryEntity,authorized: () -> Boolean) {
        requireCatalogAccess(authorized);require(catalogName(row.name).length in 1..120)
        val clean=row.copy(name=catalogName(row.name),normalizedName=catalogKey(row.name))
        if(category(row.id)==null) insertCategory(clean) else check(updateCategory(clean)==1)
        requireCatalogAccess(authorized)
    }
    @Query("SELECT COUNT(*) FROM collections WHERE parentId=:id") protected abstract suspend fun childCount(id: String): Int
    @Query("""SELECT c.id,c.name,COUNT(m.id) AS count,c.icon AS kind,'' AS description,0 AS warning FROM categories c
        LEFT JOIN media m ON m.categoryId=c.id AND m.trashedAt IS NULL
        WHERE :term='' OR instr(c.normalizedName,:term)>0 GROUP BY c.id
        ORDER BY c.sortOrder,c.normalizedName,c.id LIMIT :limit OFFSET :offset""")
    abstract fun categoryDirectory(term: String,limit: Int=200,offset: Int=0): Flow<List<DirectoryRow>>
    @Query("""SELECT t.id,t.name,COUNT(DISTINCT m.id) AS count,'' AS kind,'' AS description,t.warning FROM tags t
        LEFT JOIN (SELECT tagId,mediaId FROM media_tags UNION SELECT l.tagId,v.mediaId FROM marker_tags l JOIN video_markers v ON v.id=l.markerId UNION SELECT l.tagId,b.mediaId FROM bookmark_tags l JOIN pdf_bookmarks b ON b.id=l.bookmarkId) l ON l.tagId=t.id LEFT JOIN media m ON m.id=l.mediaId AND m.trashedAt IS NULL
        WHERE (:term='' OR instr(replace(t.normalizedName,'ё','е'),:term)>0 OR EXISTS(SELECT 1 FROM tag_aliases a WHERE a.tagId=t.id AND instr(a.normalizedName,:term)>0))
        AND (:unused=0 OR (NOT EXISTS(SELECT 1 FROM media_tags WHERE tagId=t.id) AND NOT EXISTS(SELECT 1 FROM marker_tags WHERE tagId=t.id) AND NOT EXISTS(SELECT 1 FROM bookmark_tags WHERE tagId=t.id) AND NOT EXISTS(SELECT 1 FROM person_auto_tags WHERE tagId=t.id)))
        GROUP BY t.id ORDER BY
        CASE WHEN :sort='DATE' THEN t.createdAt IS NULL ELSE 0 END,
        CASE WHEN :sort='DATE' AND :reverse=0 THEN t.createdAt END DESC,
        CASE WHEN :sort='DATE' AND :reverse=1 THEN t.createdAt END ASC,
        CASE WHEN :sort='COUNT' AND :reverse=0 THEN COUNT(DISTINCT m.id) END DESC,
        CASE WHEN :sort='COUNT' AND :reverse=1 THEN COUNT(DISTINCT m.id) END ASC,
        CASE WHEN :sort='NAME' AND :reverse=1 THEN t.normalizedName END DESC,
        t.normalizedName,t.id LIMIT :limit OFFSET :offset""")
    abstract fun tagDirectory(term: String,limit: Int=200,offset: Int=0,unused:Boolean=false,sort:String="NAME",reverse:Boolean=false): Flow<List<DirectoryRow>>
    @Query("SELECT MIN(sortOrder) FROM categories") protected abstract suspend fun categoryFirst(): Long?
    @Query("SELECT MIN(sortOrder) FROM collections") protected abstract suspend fun collectionFirst(): Long?
    @Transaction
    open suspend fun moveToFirst(kind: String,id: String,authorized: () -> Boolean) {
        requireCatalogAccess(authorized)
        when(kind) {
            "CATEGORY" -> updateCategory(requireNotNull(category(id)).copy(sortOrder=Math.subtractExact(categoryFirst() ?: 0,1)))
            "COLLECTION" -> updateCollection(requireNotNull(collection(id)).copy(sortOrder=Math.subtractExact(collectionFirst() ?: 0,1)))
            else -> error("Ordering unsupported")
        }
        requireCatalogAccess(authorized)
    }
    @Query("SELECT (SELECT COUNT(*) FROM media_tags WHERE tagId=:id)+(SELECT COUNT(*) FROM marker_tags WHERE tagId=:id)+(SELECT COUNT(*) FROM bookmark_tags WHERE tagId=:id)+(SELECT COUNT(*) FROM person_auto_tags WHERE tagId=:id)")
    abstract suspend fun tagUsage(id: String): Int
    @Query("SELECT (SELECT COUNT(*) FROM media_people WHERE personId=:id)+(SELECT COUNT(*) FROM marker_people WHERE personId=:id)+(SELECT COUNT(*) FROM collection_people WHERE personId=:id)")
    abstract suspend fun personUsage(id: String): Int
    @Transaction
    open suspend fun saveCollection(row: CollectionEntity, authorized: () -> Boolean) {
        requireCatalogAccess(authorized)
        require(catalogName(row.name).length in 1..120 && row.description.length <= 8000 && row.kind in setOf("PLAIN","SERIES"))
        require(row.parentId != row.id)
        require(row.cycleLayout in setOf("SEASONS","SEQUENCE"))
        require(row.kind=="SERIES" || row.cycleLayout=="SEASONS")
        val previous=collection(row.id)
        if(previous!=null && (previous.cycleLayout!=row.cycleLayout || previous.kind!=row.kind)) {
            require(memberCount(row.id)==0) {"NONEMPTY_COLLECTION_STRUCTURE_CHANGE"}
        }
        if(row.kind=="SERIES") require(childCount(row.id)==0) { "SERIES_CANNOT_CONTAIN_COLLECTIONS" }
        var parent = row.parentId
        val seen = mutableSetOf(row.id)
        while (parent != null) {
            check(seen.add(parent)) { "COLLECTION_CYCLE" }
            val value = requireNotNull(collection(parent))
            require(value.kind == "PLAIN" && row.kind == "PLAIN") { "SERIES_NESTING_UNSUPPORTED" }
            parent = value.parentId
        }
        val clean = row.copy(name = catalogName(row.name),normalizedName=catalogKey(row.name))
        if (collection(row.id) == null) insertCollection(clean) else check(updateCollection(clean) == 1)
        requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun savePerson(row: PersonEntity, addAliases: List<String>, removeAliases: List<String>, authorized: () -> Boolean) {
        requireCatalogAccess(authorized)
        val name = catalogName(row.name)
        require(name.length in 1..120 && row.description.length <= 16000)
        require(addAliases.size <= 300 && addAliases.all { catalogName(it).length in 1..120 })
        val clean = row.copy(name=name, normalizedName=catalogKey(name))
        val existing=person(row.id)
        if(existing==null)insertPerson(clean) else check(updatePerson(clean.copy(createdAt=existing.createdAt))==1)
        addAliases.forEach { insertPersonAlias(PersonAliasEntity(row.id,catalogKey(it),catalogName(it))) }
        removeAliases.forEach { removePersonAlias(row.id,catalogKey(it)) }
        requireCatalogAccess(authorized)
    }
    open suspend fun saveTag(id: String, name: String, addAliases: List<String>, removeAliases: List<String>, authorized: () -> Boolean) =
        saveTag(id, name, addAliases, removeAliases, warning = null, authorized = authorized)

    @Transaction
    open suspend fun saveTag(
        id: String, name: String, addAliases: List<String>, removeAliases: List<String>,
        warning: Boolean?, authorized: () -> Boolean,
    ) {
        requireCatalogAccess(authorized)
        val value = catalogName(name); require(value.length in 1..120)
        require(addAliases.size <= 300 && addAliases.all { catalogName(it).length in 1..120 })
        val previous=tag(id)
        val clean = (previous ?: TagEntity(id, value, catalogKey(value))).let {
            it.copy(name = value, normalizedName = catalogKey(value), warning = warning ?: it.warning)
        }
        if (previous==null) insertTag(clean) else check(updateTag(clean)==1)
        addAliases.forEach { insertTagAlias(TagAliasEntity(id,catalogKey(it),catalogName(it))) }
        removeAliases.forEach { removeTagAlias(id,catalogKey(it)) }
        requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun applyLinks(mediaIds: List<String>, addCollections: Set<String>, removeCollections: Set<String>,
        addPeople: Set<String>, removePeople: Set<String>, authorized: () -> Boolean) {
        require(mediaIds.size in 1..500 && addCollections.intersect(removeCollections).isEmpty() && addPeople.intersect(removePeople).isEmpty())
        for (id in mediaIds.distinct()) {
            requireCatalogAccess(authorized); check(active(id)==1)
            addCollections.forEach { check(collection(it)!=null); addCollection(MediaCollectionEntity(id,it)) }
            removeCollections.forEach { removeCollectionLink(id,it) }
            addPeople.forEach { check(person(it)!=null); addPerson(MediaPersonEntity(id,it)) }
            removePeople.forEach { removePersonLink(id,it) }
        }
        requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun deleteDirectory(kind: String, id: String, authorized: () -> Boolean) {
        requireCatalogAccess(authorized)
        when(kind) { "CATEGORY" -> deleteCategoryRow(id); "COLLECTION" -> deleteCollectionRow(id); "PERSON" -> deletePersonRow(id); "TAG" -> deleteTagRow(id); else -> error("Unknown directory") }
        // Only relations/metadata are removed. No private or external file API here.
        requireCatalogAccess(authorized)
    }
    @Query("INSERT OR IGNORE INTO media_people(mediaId,personId) SELECT mediaId,:target FROM media_people WHERE personId=:source")
    protected abstract suspend fun copyPersonLinks(source: String,target: String)
    @Query("INSERT OR IGNORE INTO marker_people(markerId,personId) SELECT markerId,:target FROM marker_people WHERE personId=:source")
    protected abstract suspend fun copyPersonMarkerLinks(source: String,target: String)
    @Query("INSERT OR IGNORE INTO media_tags(mediaId,tagId) SELECT mediaId,:target FROM media_tags WHERE tagId=:source")
    protected abstract suspend fun copyTagLinks(source: String,target: String)
    @Query("INSERT OR IGNORE INTO marker_tags(markerId,tagId) SELECT markerId,:target FROM marker_tags WHERE tagId=:source")
    protected abstract suspend fun copyTagMarkerLinks(source: String,target: String)
    @Query("INSERT OR IGNORE INTO bookmark_tags(bookmarkId,tagId) SELECT bookmarkId,:target FROM bookmark_tags WHERE tagId=:source")
    protected abstract suspend fun copyTagBookmarkLinks(source: String,target: String)

    @Query("INSERT OR IGNORE INTO person_auto_tags(personId,tagId) SELECT personId,:target FROM person_auto_tags WHERE tagId=:source")
    protected abstract suspend fun copyAutoTagReferences(source:String,target:String)
    @Query("INSERT OR IGNORE INTO person_auto_tags(personId,tagId) SELECT :target,tagId FROM person_auto_tags WHERE personId=:source")
    protected abstract suspend fun copyPersonTemplates(source:String,target:String)
    @Query("INSERT OR IGNORE INTO person_sources(personId,url,title) SELECT :target,url,title FROM person_sources WHERE personId=:source")
    protected abstract suspend fun copyPersonSources(source:String,target:String)

    @Transaction
    open suspend fun mergeTags(source: String,target: String, authorized: () -> Boolean) {
        requireCatalogAccess(authorized); require(source != target)
        val from=requireNotNull(tag(source)); requireNotNull(tag(target))
        copyTagLinks(source,target); copyTagMarkerLinks(source,target); copyTagBookmarkLinks(source,target); copyAutoTagReferences(source,target)
        (tagAliases(source).map { it.name } + from.name).forEach { insertTagAlias(TagAliasEntity(target,catalogKey(it),it)) }
        deleteTagRow(source); requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun mergePeople(source: String,target: String, authorized: () -> Boolean) {
        requireCatalogAccess(authorized); require(source != target)
        val from=requireNotNull(person(source)); val to=requireNotNull(person(target))
        copyPersonLinks(source,target); copyPersonMarkerLinks(source,target);copyCollectionPersonLinks(source,target)
        copyPersonTemplates(source,target);copyPersonSources(source,target)
        (personAliases(source).map { it.name } + from.name).forEach { insertPersonAlias(PersonAliasEntity(target,catalogKey(it),it)) }
        val notes=listOf(to.description,from.description).filter { it.isNotBlank() }.distinct().joinToString("\n\n")
        check(notes.length<=16000) { "MERGE_DESCRIPTION_TOO_LONG" }
        updatePerson(to.copy(description=notes,portraitStorageName=to.portraitStorageName ?: from.portraitStorageName))
        deletePersonRow(source); requireCatalogAccess(authorized)
    }
    @Query("""SELECT l.season,l.episode,COALESCE(v.watched,0) AS watched,COALESCE(v.viewedMillis,0) AS viewedMillis
        FROM media_collections l LEFT JOIN view_states v ON v.mediaId=l.mediaId
        WHERE l.collectionId=:collection AND l.mediaId=:media""")
    abstract fun observeEpisode(collection: String,media: String): Flow<SeriesEpisodeInfo?>
    @Query("SELECT DISTINCT l.season FROM media_collections l JOIN media m ON m.id=l.mediaId WHERE l.collectionId=:collection AND l.season IS NOT NULL AND m.kind='VIDEO' AND m.trashedAt IS NULL ORDER BY l.season")
    abstract fun seriesSeasonNumbers(collection: String): Flow<List<Int>>

    @Query("""SELECT COUNT(*) AS episodes, COALESCE(SUM(CASE WHEN COALESCE(v.watched,0)=1 THEN 1 ELSE 0 END),0) AS watched
        FROM media_collections l JOIN media m ON m.id=l.mediaId LEFT JOIN view_states v ON v.mediaId=m.id
        WHERE l.collectionId=:collection AND m.kind='VIDEO' AND m.trashedAt IS NULL""")
    abstract fun seriesProgress(collection:String):Flow<SeriesProgress>

    @Query("""SELECT m.* FROM media_collections l JOIN media m ON m.id=l.mediaId
        WHERE l.collectionId=:collection AND m.kind='VIDEO' AND m.trashedAt IS NULL
        ORDER BY CASE WHEN l.season IS NULL THEN 1 ELSE 0 END,l.season,l.episode,l.ordinal,m.id LIMIT 1""")
    abstract fun seriesFirstEpisode(collection:String):Flow<MediaEntity?>

    /** Cover references are metadata only. Ignore missing, trashed and unrelated media. */
    @Query("""SELECT m.* FROM collections c JOIN media_collections l ON l.collectionId=c.id
        JOIN media m ON m.id=l.mediaId WHERE c.id=:collection AND m.trashedAt IS NULL
        AND m.kind IN ('IMAGE','VIDEO') AND (c.kind!='SERIES' OR m.kind='VIDEO')
        ORDER BY CASE WHEN m.id=c.coverMediaId THEN 0 ELSE 1 END,
        CASE WHEN l.season IS NULL THEN 1 ELSE 0 END,l.season,l.episode,l.ordinal,m.id LIMIT 1""")
    abstract fun collectionCover(collection:String):Flow<MediaEntity?>

    @Query("""SELECT COUNT(*) FROM media_collections l JOIN media m ON m.id=l.mediaId
        WHERE l.collectionId=:collection AND l.mediaId=:media AND m.trashedAt IS NULL
        AND m.kind IN ('IMAGE','VIDEO') AND (:series=0 OR m.kind='VIDEO')""")
    protected abstract suspend fun validCover(collection:String,media:String,series:Boolean):Int

    @Transaction
    open suspend fun setCollectionCover(collectionId:String,mediaId:String?,authorized:()->Boolean) {
        requireCatalogAccess(authorized)
        val current=requireNotNull(collection(collectionId))
        if(mediaId!=null)check(validCover(collectionId,mediaId,current.kind=="SERIES")==1)
        check(updateCollection(current.copy(coverMediaId=mediaId))==1)
        requireCatalogAccess(authorized)
    }
    @Query("""SELECT m.* FROM selection_entries s JOIN media m ON m.id=s.mediaId
        WHERE s.sessionId=:session AND m.trashedAt IS NULL AND m.kind='VIDEO'
        ORDER BY m.originalName COLLATE NOCASE,m.id LIMIT 501""")
    abstract suspend fun selectedEpisodes(session: String): List<MediaEntity>
    @Query("""SELECT l.mediaId FROM media_collections l JOIN media m ON m.id=l.mediaId
        WHERE l.collectionId=:collection AND l.season=:season AND l.episode BETWEEN :start AND :end
        AND m.trashedAt IS NULL""")
    protected abstract suspend fun occupiedEpisodes(collection: String,season: Int,start: Int,end: Int): List<String>
    @Query("UPDATE media SET title=:title WHERE id=:id AND trashedAt IS NULL AND kind='VIDEO'")
    protected abstract suspend fun renameEpisode(id: String,title: String): Int
    @Query("SELECT COUNT(*) FROM media WHERE id=:id AND trashedAt IS NULL AND kind='VIDEO'")
    protected abstract suspend fun activeVideo(id: String): Int
    @Transaction
    open suspend fun applyEpisodeNumbering(collection: String,ids: List<String>,season: Int,start: Int,
        prefix: String,digits: Int,rename: Boolean,authorized: ()->Boolean) {
        requireCatalogAccess(authorized)
        require(ids.size in 1..500 && ids.distinct().size==ids.size && season>=0 && start>=0 &&
            start.toLong()+ids.size-1<=Int.MAX_VALUE && digits in 1..6)
        require(prefix.length<=110 && (!rename || prefix.isNotBlank()))
        val cycle=requireNotNull(collection(collection))
        require(cycle.kind=="SERIES" && (cycle.cycleLayout!="SEQUENCE" || season==0))
        check(occupiedEpisodes(collection,season,start,start+ids.size-1).all {it in ids}) {"EPISODE_NUMBER_OCCUPIED"}
        ids.forEachIndexed {index,id->
            requireCatalogAccess(authorized);check(activeVideo(id)==1)
            addCollection(MediaCollectionEntity(id,collection))
            val episode=start+index
            check(episodeRow(collection,id,season,episode,index.toLong())==1)
            if(rename)check(renameEpisode(id,prefix+episode.toString().padStart(digits,'0'))==1)
        }
        requireCatalogAccess(authorized)
    }
    @Query("UPDATE media_collections SET season=:season,episode=:episode,ordinal=:ordinal WHERE collectionId=:collection AND mediaId=:media")
    protected abstract suspend fun episodeRow(collection: String,media: String,season: Int,episode: Int,ordinal: Long): Int
    @Transaction
    open suspend fun numberEpisodes(collection: String, ids: List<String>, season: Int, start: Int, authorized: () -> Boolean) {
        require(ids.size in 1..500 && season>=0 && start>=0 && start.toLong()+ids.size<=Int.MAX_VALUE)
        val cycle=requireNotNull(collection(collection))
        require(cycle.kind=="SERIES" && (cycle.cycleLayout!="SEQUENCE" || season==0))
        ids.distinct().forEachIndexed { index,id ->
            requireCatalogAccess(authorized); check(active(id)==1)
            addCollection(MediaCollectionEntity(id,collection))
            check(episodeRow(collection,id,season,start+index,index.toLong())==1)
        }
        requireCatalogAccess(authorized)
    }
    @RawQuery protected abstract suspend fun counts(query: androidx.sqlite.db.SupportSQLiteQuery): MergeCounts
    suspend fun mergeCounts(kind: String,source: String,target: String): MergeCounts {
        require(kind in setOf("PERSON","TAG"))
        val column=if(kind=="PERSON")"personId" else "tagId"
        val direct=if(kind=="PERSON")"media_people" else "media_tags"
        val markers=if(kind=="PERSON")"marker_people" else "marker_tags"
        val linked="SELECT mediaId FROM $direct WHERE $column IN (?1,?2) UNION SELECT v.mediaId FROM $markers l JOIN video_markers v ON v.id=l.markerId WHERE l.$column IN (?1,?2)"+
            if(kind=="TAG")" UNION SELECT b.mediaId FROM bookmark_tags l JOIN pdf_bookmarks b ON b.id=l.bookmarkId WHERE l.tagId IN (?1,?2)" else ""
        val bookmarks=if(kind=="TAG")"(SELECT COUNT(DISTINCT bookmarkId) FROM bookmark_tags WHERE tagId IN (?1,?2))" else "0"
        val sql="SELECT (SELECT COUNT(*) FROM media WHERE id IN ($linked)) AS mediaCount,(SELECT COUNT(DISTINCT markerId) FROM $markers WHERE $column IN (?1,?2)) AS markerCount,$bookmarks AS bookmarkCount"
        return counts(androidx.sqlite.db.SimpleSQLiteQuery(sql,arrayOf(source,target)))
    }

    @Query("INSERT OR IGNORE INTO collection_people(collectionId,personId) SELECT collectionId,:target FROM collection_people WHERE personId=:source")
    protected abstract suspend fun copyCollectionPersonLinks(source: String,target: String)
    @Query("SELECT personId FROM collection_people WHERE collectionId=:id") abstract suspend fun collectionPeople(id: String): List<String>
    @Insert(onConflict=OnConflictStrategy.IGNORE) protected abstract suspend fun addCollectionPerson(row: CollectionPersonEntity)
    @Query("DELETE FROM collection_people WHERE collectionId=:collection AND personId=:person") protected abstract suspend fun removeCollectionPerson(collection: String,person: String)
    @Transaction open suspend fun changeCollectionPeople(id: String,add: Set<String>,remove: Set<String>,authorized: ()->Boolean) {
        requireCatalogAccess(authorized);require(collection(id)?.kind=="SERIES" && add.intersect(remove).isEmpty())
        add.forEach {requireNotNull(person(it));addCollectionPerson(CollectionPersonEntity(id,it))}
        remove.forEach {removeCollectionPerson(id,it)};requireCatalogAccess(authorized)
    }
    @Query("""SELECT c.id,c.name,c.kind,c.description,COUNT(DISTINCT m.id) AS count,0 AS warning FROM collections c
        LEFT JOIN media_collections l ON l.collectionId=c.id LEFT JOIN media m ON m.id=l.mediaId AND m.trashedAt IS NULL
        WHERE EXISTS(SELECT 1 FROM collection_people p WHERE p.collectionId=c.id AND p.personId=:id)
        OR EXISTS(SELECT 1 FROM media_collections x WHERE x.collectionId=c.id AND (EXISTS(SELECT 1 FROM media_people p WHERE p.mediaId=x.mediaId AND p.personId=:id)
        OR EXISTS(SELECT 1 FROM marker_people p JOIN video_markers v ON v.id=p.markerId WHERE v.mediaId=x.mediaId AND p.personId=:id)))
        GROUP BY c.id ORDER BY c.sortOrder,c.normalizedName,c.id LIMIT :limit OFFSET :offset""")
    abstract fun personCollections(id: String,limit: Int=200,offset: Int=0): Flow<List<DirectoryRow>>

}

data class MergeCounts(val mediaCount: Long,val markerCount: Long,val bookmarkCount: Long)

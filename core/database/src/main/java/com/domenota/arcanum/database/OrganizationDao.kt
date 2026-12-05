package com.domenota.arcanum.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

data class OrganizationGroup(val id: String, val name: String, val count: Int)
data class MaterialMetadata(val category: String, val tags: List<String>)

private fun normalizeName(name: String): String =
    Normalizer.normalize(name.trim(), Normalizer.Form.NFKC).lowercase(Locale.ROOT)

@Dao
abstract class OrganizationDao {
    @Insert abstract suspend fun insertCategory(category: CategoryEntity)
    @Query("DELETE FROM categories WHERE id = :id") abstract suspend fun deleteCategory(id: String)
    @Insert abstract suspend fun insertTag(tag: TagEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addTag(link: MediaTagEntity)
    @Query("SELECT tagId FROM media_tags WHERE mediaId = :mediaId ORDER BY tagId")
    abstract suspend fun tagIds(mediaId: String): List<String>

    @Query("SELECT COUNT(*) FROM categories WHERE id=:id")
    protected abstract suspend fun categoryExists(id:String):Int
    @Query("SELECT name FROM categories WHERE id = :id")
    protected abstract suspend fun categoryName(id: String?): String?
    @Query("SELECT t.name FROM tags t JOIN media_tags mt ON mt.tagId=t.id WHERE mt.mediaId=:id ORDER BY t.normalizedName")
    protected abstract suspend fun tagNames(id: String): List<String>
    @Query("SELECT id FROM categories WHERE name = :name COLLATE NOCASE ORDER BY id LIMIT 1")
    protected abstract suspend fun categoryId(name: String): String?
    @Query("SELECT id FROM tags WHERE name=:name ORDER BY id LIMIT 2")
    protected abstract suspend fun exactTags(name: String): List<String>
    @Query("SELECT id FROM tags WHERE replace(normalizedName,'ё','е')=:normalized UNION SELECT tagId FROM tag_aliases WHERE normalizedName=:normalized LIMIT 2")
    protected abstract suspend fun matchingTags(normalized: String): List<String>
    @Query("UPDATE media SET title=:title, description=:description, categoryId=:category WHERE id=:id AND trashedAt IS NULL")
    protected abstract suspend fun updateMetadata(id: String, title: String, description: String, category: String?): Int
    @Query("DELETE FROM media_tags WHERE mediaId=:id")
    protected abstract suspend fun clearTags(id: String)

    @Transaction
    open suspend fun materialMetadata(item: MediaEntity): MaterialMetadata =
        MaterialMetadata(categoryName(item.categoryId).orEmpty(), tagNames(item.id))

    @Query("""SELECT c.id, c.name, COUNT(m.id) AS count FROM categories c
        LEFT JOIN media m ON m.categoryId=c.id AND m.trashedAt IS NULL
        WHERE instr(c.normalizedName, :term) > 0 OR instr(lower(c.name),:term)>0 OR :term = ''
        GROUP BY c.id, c.name ORDER BY c.sortOrder,c.normalizedName,c.id LIMIT 200""")
    abstract fun categories(term: String): Flow<List<OrganizationGroup>>
    @Query("""SELECT t.id, t.name, COUNT(m.id) AS count FROM tags t
        LEFT JOIN media_tags mt ON mt.tagId=t.id
        LEFT JOIN media m ON m.id=mt.mediaId AND m.trashedAt IS NULL
        WHERE instr(replace(t.normalizedName,'ё','е'), :term) > 0 OR EXISTS(SELECT 1 FROM tag_aliases a WHERE a.tagId=t.id AND instr(a.normalizedName,:term)>0) OR :term = ''
        GROUP BY t.id,t.name ORDER BY t.normalizedName,t.id LIMIT 200""")
    abstract fun tags(term: String): Flow<List<OrganizationGroup>>

    @Transaction
    open suspend fun saveMetadata(id: String, title: String, description: String,
        category: String, tags: List<String>, authorized: () -> Boolean, knownTagIds: Set<String>? = null,
        categorySelection: MetadataCategorySelection? = null) {
        fun gate() { if (!authorized()) throw CancellationException("Metadata access revoked") }
        gate()
        require(title.trim().length <= 250 && description.length <= 8000)
        val cleanTitle=title.trim().ifBlank { requireNotNull(originalName(id)) }
        require(category.trim().length <= 120 && tags.size <= 100 && tags.all { it.trim().length in 1..120 })
        val resolvedCategory = if(categorySelection!=null)categorySelection.id?.also {
            check(categoryExists(it)==1) { "CATEGORY_UNAVAILABLE" }
        } else category.trim().takeIf { it.isNotEmpty() }?.let { name ->
            categoryId(name) ?: UUID.randomUUID().toString().also { insertCategory(CategoryEntity(it, name, catalogKey(name))) }
        }
        gate()
        check(updateMetadata(id, cleanTitle, description, resolvedCategory) == 1) { "Material unavailable" }
        if(knownTagIds==null) clearTags(id)
        val resolvedTags=mutableSetOf<String>()
        for (name in tags.map(::catalogName).distinct()) {
            gate()
            val normalized = catalogKey(name)
            val exact=exactTags(name)
            val matches=if(exact.isNotEmpty()) exact else matchingTags(normalized)
            check(matches.size<=1) { "TAG_NAME_AMBIGUOUS" }
            val tag = matches.singleOrNull() ?: UUID.randomUUID().toString().also {
                insertTag(TagEntity(it, name, normalized))
            }
            resolvedTags+=tag
            addTag(MediaTagEntity(id, tag))
        }
        knownTagIds?.minus(resolvedTags)?.forEach { removeTag(id,it) }
        gate()
    }
    @Transaction
    open suspend fun resolveTags(names: List<String>,authorized: () -> Boolean): Set<String> {
        require(names.size<=100)
        val result=mutableSetOf<String>()
        for(raw in names) {
            requireCatalogAccess(authorized);val name=catalogName(raw);require(name.length in 1..120)
            val exact=exactTags(name);val matches=if(exact.isNotEmpty())exact else matchingTags(catalogKey(name))
            check(matches.size<=1) { "TAG_NAME_AMBIGUOUS" }
            val id=matches.singleOrNull() ?: UUID.randomUUID().toString().also {insertTag(TagEntity(it,name,catalogKey(name)))}
            result+=id
        }
        requireCatalogAccess(authorized);return result
    }
    @Query("SELECT originalName FROM media WHERE id=:id AND trashedAt IS NULL")
    protected abstract suspend fun originalName(id: String): String?
    @Query("DELETE FROM media_tags WHERE mediaId=:media AND tagId=:tag")
    abstract suspend fun removeTag(media: String,tag: String): Int
}

/** Explicit category identity; null id means clear, null selection means legacy name route. */
data class MetadataCategorySelection(val id:String?)

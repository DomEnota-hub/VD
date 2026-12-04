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

    @Query("SELECT name FROM categories WHERE id = :id")
    protected abstract suspend fun categoryName(id: String?): String?
    @Query("SELECT t.name FROM tags t JOIN media_tags mt ON mt.tagId=t.id WHERE mt.mediaId=:id ORDER BY t.normalizedName")
    protected abstract suspend fun tagNames(id: String): List<String>
    @Query("SELECT id FROM categories WHERE name = :name COLLATE NOCASE ORDER BY id LIMIT 1")
    protected abstract suspend fun categoryId(name: String): String?
    @Query("SELECT id FROM tags WHERE normalizedName = :normalized LIMIT 1")
    protected abstract suspend fun tagId(normalized: String): String?
    @Query("UPDATE media SET title=:title, description=:description, categoryId=:category WHERE id=:id AND trashedAt IS NULL")
    protected abstract suspend fun updateMetadata(id: String, title: String, description: String, category: String?): Int
    @Query("DELETE FROM media_tags WHERE mediaId=:id")
    protected abstract suspend fun clearTags(id: String)

    @Transaction
    open suspend fun materialMetadata(item: MediaEntity): MaterialMetadata =
        MaterialMetadata(categoryName(item.categoryId).orEmpty(), tagNames(item.id))

    @Query("""SELECT c.id, c.name, COUNT(m.id) AS count FROM categories c
        LEFT JOIN media m ON m.categoryId=c.id AND m.trashedAt IS NULL
        WHERE instr(lower(c.name), lower(:term)) > 0 OR :term = ''
        GROUP BY c.id, c.name ORDER BY c.name COLLATE NOCASE, c.id LIMIT 200""")
    abstract fun categories(term: String): Flow<List<OrganizationGroup>>
    @Query("""SELECT t.id, t.name, COUNT(m.id) AS count FROM tags t
        LEFT JOIN media_tags mt ON mt.tagId=t.id
        LEFT JOIN media m ON m.id=mt.mediaId AND m.trashedAt IS NULL
        WHERE instr(t.normalizedName, :term) > 0 OR :term = ''
        GROUP BY t.id,t.name ORDER BY t.normalizedName,t.id LIMIT 200""")
    abstract fun tags(term: String): Flow<List<OrganizationGroup>>

    @Transaction
    open suspend fun saveMetadata(id: String, title: String, description: String,
        category: String, tags: List<String>, authorized: () -> Boolean) {
        fun gate() { if (!authorized()) throw CancellationException("Metadata access revoked") }
        gate()
        require(title.trim().length in 1..250 && description.length <= 8000)
        require(category.trim().length <= 120 && tags.size <= 100 && tags.all { it.trim().length in 1..120 })
        val resolvedCategory = category.trim().takeIf { it.isNotEmpty() }?.let { name ->
            categoryId(name) ?: UUID.randomUUID().toString().also { insertCategory(CategoryEntity(it, name)) }
        }
        gate()
        check(updateMetadata(id, title.trim(), description, resolvedCategory) == 1) { "Material unavailable" }
        clearTags(id)
        for (name in tags.map { it.trim() }.distinctBy(::normalizeName)) {
            gate()
            val normalized = normalizeName(name)
            val tag = tagId(normalized) ?: UUID.randomUUID().toString().also {
                insertTag(TagEntity(it, name, normalized))
            }
            addTag(MediaTagEntity(id, tag))
        }
        gate()
    }
}

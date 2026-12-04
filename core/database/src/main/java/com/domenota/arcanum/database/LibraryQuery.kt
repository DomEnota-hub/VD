package com.domenota.arcanum.database

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery

enum class LibraryScope { ALL, FAVORITES, CONTINUE, TRASH }
enum class LibraryKind { ALL, IMAGE, VIDEO, PDF }
enum class LibrarySort { NEWEST, OLDEST, TITLE, SIZE }

/**
 * Fixed SQL clauses, all user values bound. First catalog browser, not the
 * final Unicode/alias/AND-OR-NOT search index. SQLite LIKE has limited Unicode
 * case folding; full Russian normalization is explicitly deferred.
 */
data class LibraryQuery(
    val scope: LibraryScope = LibraryScope.ALL,
    val kind: LibraryKind = LibraryKind.ALL,
    val text: String = "",
    val sort: LibrarySort = LibrarySort.NEWEST,
    val categoryId: String? = null,
    val tagId: String? = null
) {
    fun build(count: Boolean = false): SupportSQLiteQuery {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<Any>()
        clauses += if (scope == LibraryScope.TRASH) "m.trashedAt IS NOT NULL" else "m.trashedAt IS NULL"
        if (scope == LibraryScope.FAVORITES) clauses += "m.favorite = 1"
        if (scope == LibraryScope.CONTINUE) clauses += "m.positionMs > 0 AND m.kind IN ('VIDEO','PDF')"
        if (kind != LibraryKind.ALL) { clauses += "m.kind = ?"; args += kind.name }
        categoryId?.let { clauses += "m.categoryId = ?"; args += it }
        tagId?.let {
            clauses += "EXISTS (SELECT 1 FROM media_tags mt WHERE mt.mediaId=m.id AND mt.tagId=?)"
            args += it
        }
        val term = text.trim().take(200)
        if (term.isNotEmpty()) {
            val escaped = term.replace("!", "!!").replace("%", "!%").replace("_", "!_")
            val pattern = "%$escaped%"
            val fields = listOf("m.title", "m.originalName", "m.description")
            val parts = fields.map { "$it LIKE ? ESCAPE '!'" }.toMutableList()
            repeat(fields.size) { args += pattern }
            parts += "EXISTS (SELECT 1 FROM categories c WHERE c.id=m.categoryId AND c.name LIKE ? ESCAPE '!')"
            args += pattern
            parts += """EXISTS (SELECT 1 FROM media_tags mt JOIN tags t ON t.id=mt.tagId
                WHERE mt.mediaId=m.id AND t.name LIKE ? ESCAPE '!')"""
            args += pattern
            clauses += parts.joinToString(" OR ", "(", ")")
        }
        val select = if (count) "COUNT(*)" else "m.*"
        val order = when {
            scope == LibraryScope.TRASH && sort == LibrarySort.NEWEST -> "m.trashedAt DESC, m.id DESC"
            sort == LibrarySort.NEWEST -> "m.addedAt DESC, m.id DESC"
            sort == LibrarySort.OLDEST -> "m.addedAt ASC, m.id ASC"
            sort == LibrarySort.TITLE -> "m.title COLLATE NOCASE ASC, m.id ASC"
            else -> "m.sizeBytes DESC, m.id DESC"
        }
        val sql = "SELECT $select FROM media m WHERE " + clauses.joinToString(" AND ") +
            if (count) "" else " ORDER BY $order"
        return SimpleSQLiteQuery(sql, args.toTypedArray())
    }
}

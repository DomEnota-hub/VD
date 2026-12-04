package com.domenota.arcanum.database

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery

enum class LibraryScope { ALL, FAVORITES, CONTINUE, TRASH }
enum class LibraryKind { ALL, IMAGE, VIDEO, PDF }
enum class LibrarySort { NEWEST, OLDEST, TITLE, SIZE, CREATED, DURATION, LAST_VIEWED, MODIFIED, SEASON, EPISODE }
enum class MatchMode { ALL, ANY }

/** Bound catalog queries. FTS indexes metadata only; punctuation-only queries
 * retain literal matching. No raw SQL, file scan, search history or network. */
data class LibraryQuery(
    val scope: LibraryScope = LibraryScope.ALL,
    val kind: LibraryKind = LibraryKind.ALL,
    val text: String = "",
    val sort: LibrarySort = LibrarySort.NEWEST,
    val categoryId: String? = null,
    val tagId: String? = null,
    val collectionId: String? = null,
    val personId: String? = null,
    val includeTags: Set<String> = emptySet(),
    val excludeTags: Set<String> = emptySet(),
    val tagMatch: MatchMode = MatchMode.ALL,
    val includePeople: Set<String> = emptySet(),
    val excludePeople: Set<String> = emptySet(),
    val peopleMatch: MatchMode = MatchMode.ALL,
    val addedAfter: Long? = null,
    val addedBefore: Long? = null,
    val sizeMin: Long? = null,
    val sizeMax: Long? = null,
    val durationMin: Long? = null,
    val durationMax: Long? = null,
    val onlyFavorite: Boolean = false,
    val hasAnnotations: Boolean = false,
    val unwatched: Boolean = false,
    val withoutCategory: Boolean = false,
    val withoutTags: Boolean = false,
    val ascending: Boolean? = null
) {
    fun build(count: Boolean = false): SupportSQLiteQuery {
        require(includeTags.size<=200 && excludeTags.size<=200 && includePeople.size<=200 && excludePeople.size<=200)
        require(includeTags.intersect(excludeTags).isEmpty() && includePeople.intersect(excludePeople).isEmpty())
        for((min,max) in listOf(addedAfter to addedBefore,sizeMin to sizeMax,durationMin to durationMax)) {
            require((min==null || min>=0) && (max==null || max>=0) && (min==null || max==null || min<=max))
        }
        require(!withoutCategory || categoryId==null)
        val clauses=mutableListOf<String>();val args=mutableListOf<Any>()
        clauses+=if(scope==LibraryScope.TRASH) "m.trashedAt IS NOT NULL" else "m.trashedAt IS NULL"
        if(scope==LibraryScope.FAVORITES || onlyFavorite) clauses+="m.favorite=1"
        if(scope==LibraryScope.CONTINUE) clauses+="""((m.kind='VIDEO' AND m.positionMs>0 AND coalesce(vs.watched,0)=0)
            OR (m.kind='PDF' AND (coalesce(vs.pdfPage,0)>0 OR m.positionMs>0)))"""
        if(kind!=LibraryKind.ALL) {clauses+="m.kind=?";args+=kind.name}
        categoryId?.let {clauses+="m.categoryId=?";args+=it}
        collectionId?.let {clauses+="EXISTS(SELECT 1 FROM media_collections mc WHERE mc.mediaId=m.id AND mc.collectionId=?)";args+=it}
        personId?.let {clauses+="EXISTS(SELECT 1 FROM media_people mp WHERE mp.mediaId=m.id AND mp.personId=?)";args+=it}
        tagId?.let {clauses+="EXISTS(SELECT 1 FROM media_tags mt WHERE mt.mediaId=m.id AND mt.tagId=?)";args+=it}
        fun group(table: String,column: String,include: Set<String>,exclude: Set<String>,match: MatchMode) {
            val each=include.sorted().map { id -> args+=id; "EXISTS(SELECT 1 FROM $table l WHERE l.mediaId=m.id AND l.$column=?)" }
            if(each.isNotEmpty()) clauses+=each.joinToString(if(match==MatchMode.ALL) " AND " else " OR ","(",")")
            exclude.sorted().forEach { id -> clauses+="NOT EXISTS(SELECT 1 FROM $table l WHERE l.mediaId=m.id AND l.$column=?)";args+=id }
        }
        group("media_tags","tagId",includeTags,excludeTags,tagMatch)
        group("media_people","personId",includePeople,excludePeople,peopleMatch)
        fun bound(column: String,value: Long?,operator: String) {value?.let {clauses+="$column $operator ?";args+=it}}
        bound("m.addedAt",addedAfter,">=");bound("m.addedAt",addedBefore,"<=")
        bound("m.sizeBytes",sizeMin,">=");bound("m.sizeBytes",sizeMax,"<=")
        if(durationMin!=null || durationMax!=null) clauses+="m.kind='VIDEO' AND m.durationMs IS NOT NULL"
        bound("m.durationMs",durationMin,">=");bound("m.durationMs",durationMax,"<=")
        if(unwatched) clauses+="m.kind IN ('VIDEO','PDF') AND coalesce(vs.watched,0)=0"
        if(withoutCategory) clauses+="m.categoryId IS NULL"
        if(withoutTags) clauses+="NOT EXISTS(SELECT 1 FROM media_tags mt WHERE mt.mediaId=m.id)"
        if(hasAnnotations) clauses+="(EXISTS(SELECT 1 FROM video_markers vm WHERE vm.mediaId=m.id) OR EXISTS(SELECT 1 FROM pdf_bookmarks pb WHERE pb.mediaId=m.id))"
        val term=text.trim().take(200)
        if(term.isNotEmpty()) {
            val words=catalogKey(term).split(Regex("[^\\p{L}\\p{N}]+" )).filter {it.isNotBlank()}.take(50)
            val literal=term.replace("!","!!").replace("%","!%").replace("_","!_")
            val pattern="%$literal%"
            val fields=listOf("m.title","m.originalName","m.description")
            val fallback=fields.map {"$it LIKE ? ESCAPE '!'"}.toMutableList()
            val fallbackArgs=mutableListOf<Any>();repeat(fields.size) {fallbackArgs+=pattern}
            fallback+="EXISTS(SELECT 1 FROM categories c WHERE c.id=m.categoryId AND c.name LIKE ? ESCAPE '!')";fallbackArgs+=pattern
            fallback+="EXISTS(SELECT 1 FROM media_tags mt JOIN tags t ON t.id=mt.tagId WHERE mt.mediaId=m.id AND t.name LIKE ? ESCAPE '!')";fallbackArgs+=pattern
            val legacy=fallback.joinToString(" OR ","(",")")
            if(words.isNotEmpty()) {
                clauses+="(m.rowid IN (SELECT rowid FROM media_search WHERE media_search MATCH ?) OR (NOT EXISTS(SELECT 1 FROM media_search s WHERE s.rowid=m.rowid) AND $legacy))"
                args+=words.joinToString(" AND ") {"\"$it\"*"};args.addAll(fallbackArgs)
            } else {clauses+=legacy;args.addAll(fallbackArgs)}
        }
        val asc=ascending ?: (sort in setOf(LibrarySort.OLDEST,LibrarySort.TITLE,LibrarySort.SEASON,LibrarySort.EPISODE))
        val direction=if(asc) "ASC" else "DESC"
        val column=when(sort) {
            LibrarySort.NEWEST,LibrarySort.OLDEST -> if(scope==LibraryScope.TRASH) "m.trashedAt" else "m.addedAt"
            LibrarySort.TITLE -> "m.title COLLATE NOCASE";LibrarySort.SIZE -> "m.sizeBytes"
            LibrarySort.CREATED -> "m.createdAt";LibrarySort.DURATION -> "m.durationMs"
            LibrarySort.LAST_VIEWED -> "vs.lastViewedAt";LibrarySort.MODIFIED -> "vs.modifiedAt"
            LibrarySort.SEASON -> "(SELECT season FROM media_collections s WHERE s.mediaId=m.id AND s.collectionId=?)"
            LibrarySort.EPISODE -> "(SELECT episode FROM media_collections s WHERE s.mediaId=m.id AND s.collectionId=?)"
        }
        val order=if(count) "" else {
            if(sort in setOf(LibrarySort.SEASON,LibrarySort.EPISODE)) args+=collectionId.orEmpty()
            val nullColumn=when(sort) {
                LibrarySort.CREATED -> "m.createdAt";LibrarySort.DURATION -> "m.durationMs"
                LibrarySort.LAST_VIEWED -> "vs.lastViewedAt";LibrarySort.MODIFIED -> "vs.modifiedAt";else -> null
            }
            " ORDER BY " + (nullColumn?.let {"($it IS NULL) ASC, "} ?: "") + "$column $direction,m.id $direction"
        }
        return SimpleSQLiteQuery("SELECT ${if(count) "COUNT(*)" else "m.*"} FROM media m LEFT JOIN view_states vs ON vs.mediaId=m.id WHERE "+clauses.joinToString(" AND ")+order,args.toTypedArray())
    }
}

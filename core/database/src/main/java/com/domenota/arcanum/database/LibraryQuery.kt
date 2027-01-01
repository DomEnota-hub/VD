package com.domenota.arcanum.database

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery

enum class LibraryScope { ALL, FAVORITES, CONTINUE, TRASH }
enum class LibraryKind { ALL, IMAGE, VIDEO, PDF }
enum class LibrarySort { NEWEST, OLDEST, TITLE, SIZE, CREATED, DURATION, LAST_VIEWED, MODIFIED, SEASON, EPISODE }
enum class MatchMode { ALL, ANY }
const val MAX_ACTOR_TAGS = 100
data class LibraryCursor(val id: String,val value: Any?)
/** Stable, overflow-safe season+episode ordering. Unnumbered episodes sort after
 * numbered episodes in the same season; unknown seasons remain NULL. */
fun seriesOrderKey(season: Int?,episode: Int?): Long? =
    season?.toLong()?.let { it*2147483649L+(episode?.toLong() ?: 2147483648L) }
data class CatalogStatement(val sql: String,val args: List<Any>) {
    fun query(): SupportSQLiteQuery=SimpleSQLiteQuery(sql,args.toTypedArray())
}

/** FTS4 prefix marker belongs inside the quotes. Whitespace is an implicit AND
 * in both the standard and enhanced FTS4 query grammars. Callers tokenize
 * user input into letters/numbers before constructing this bound expression. */
internal fun ftsPrefixMatch(words: List<String>): String =
    words.joinToString(" ") { "\"$it*\"" }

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
    val personLinks: String="ALL",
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
    val ascending: Boolean? = null,
    val visualOnly: Boolean = false,
    val seasonNumber: Int? = null,
    val includeHiddenContinue:Boolean=false,
    val smartRule: SmartCollectionRule? = null,
    val organizationIssue: OrganizationIssue? = null,
    val actorTags: Set<String> = emptySet(),
    val actorTagMatch: MatchMode = MatchMode.ALL
) {
    fun statementForRead(): CatalogStatement=statement()
    private fun dateBase()=copy(sort=LibrarySort.NEWEST).statement()
    private fun dateColumn()=if(sort==LibrarySort.CREATED)"COALESCE(createdAt,addedAt)" else if(scope==LibraryScope.TRASH)"trashedAt" else "addedAt"
    fun dateBoundary(first:Boolean):SupportSQLiteQuery {
        val plan=dateBase();val date=dateColumn()
        return SimpleSQLiteQuery("SELECT * FROM (${plan.sql}) WHERE $date>0 ORDER BY $date ${if(first)"ASC" else "DESC"},id LIMIT 1",plan.args.toTypedArray())
    }
    fun nearestDate(start:Long,end:Long):SupportSQLiteQuery {
        require(start>=0 && end>start);val plan=dateBase();val date=dateColumn()
        return SimpleSQLiteQuery("SELECT * FROM (${plan.sql}) WHERE $date>0 ORDER BY CASE WHEN $date>=? AND $date<? THEN 0 WHEN $date<? THEN ?-$date ELSE $date-? END,$date DESC,id LIMIT 1",(plan.args+listOf(start,end,start,start,end)).toTypedArray())
    }
    fun build(count: Boolean=false): SupportSQLiteQuery=statement(count).query()
    fun page(limit: Int,offset: Int): SupportSQLiteQuery {
        require(limit in 1..500 && offset>=0)
        val plan=statement();return SimpleSQLiteQuery(plan.sql+" LIMIT ? OFFSET ?",(plan.args+limit+offset).toTypedArray())
    }
    fun neighbor(cursor: LibraryCursor,delta: Int): SupportSQLiteQuery {
        require(delta==1 || delta== -1)
        val plan=statement(cursor=cursor,relative=delta)
        return SimpleSQLiteQuery(plan.sql+" LIMIT 1",plan.args.toTypedArray())
    }
    fun preceding(cursor: LibraryCursor): SupportSQLiteQuery=statement(count=true,cursor=cursor,relative= -1).query()
    fun contains(id: String): SupportSQLiteQuery {
        val plan=statement(count=true)
        return SimpleSQLiteQuery(plan.sql+" AND m.id=?",(plan.args+id).toTypedArray())
    }
    /** Seek from a random point in the row-id index without sorting the result set. */
    fun videoFromRowId(rows: LongRange, rejected: Set<String> = emptySet()): SupportSQLiteQuery {
        require(scope != LibraryScope.TRASH && kind in setOf(LibraryKind.ALL, LibraryKind.VIDEO))
        require(!rows.isEmpty() && rejected.size <= 8)
        return copy(kind=LibraryKind.VIDEO).statement(videoRows=rows,rejectedVideos=rejected).query()
    }

    private fun statement(count: Boolean=false,cursor: LibraryCursor?=null,relative: Int=1,
                          videoRows: LongRange?=null,rejectedVideos: Set<String> = emptySet()): CatalogStatement {
        require(includeTags.size<=200 && excludeTags.size<=200 && includePeople.size<=200 && excludePeople.size<=200)
        require(includeTags.intersect(excludeTags).isEmpty() && includePeople.intersect(excludePeople).isEmpty())
        for((min,max) in listOf(addedAfter to addedBefore,sizeMin to sizeMax,durationMin to durationMax)) {
            require((min==null || min>=0) && (max==null || max>=0) && (min==null || max==null || min<=max))
        }
        require(!withoutCategory || categoryId==null)
        val clauses=mutableListOf<String>();val args=mutableListOf<Any>()
        clauses+=if(scope==LibraryScope.TRASH) "m.trashedAt IS NOT NULL" else "m.trashedAt IS NULL"
        if(scope==LibraryScope.FAVORITES || onlyFavorite) clauses+="m.favorite=1"
        if(scope==LibraryScope.CONTINUE){
            if(!includeHiddenContinue)clauses+="m.continueHidden=0"
            clauses+="""((m.kind='VIDEO' AND m.positionMs>0 AND coalesce(vs.watched,0)=0)
                OR (m.kind='PDF' AND (coalesce(vs.pdfPage,0)>0 OR m.positionMs>0)))"""
        }
        if(kind!=LibraryKind.ALL) {clauses+="m.kind=?";args+=kind.name}
        if(visualOnly)clauses+="m.kind IN ('IMAGE','VIDEO')"
        smartRule?.predicate()?.let { clauses+=it.sql;args.addAll(it.args) }
        organizationIssue?.let { clauses+="("+it.predicate+")" }
        seasonNumber?.let {number ->
            require(number>=0 && collectionId!=null)
            clauses+="EXISTS(SELECT 1 FROM media_collections season_link WHERE season_link.mediaId=m.id AND season_link.collectionId=? AND season_link.season=?)"
            args+=requireNotNull(collectionId);args+=number
        }
        categoryId?.let {clauses+="m.categoryId=?";args+=it}
        collectionId?.let {clauses+="EXISTS(SELECT 1 FROM media_collections mc WHERE mc.mediaId=m.id AND mc.collectionId=?)";args+=it}
        personId?.let { id ->
            clauses += "m.id IN (${personMediaIds(personLinks)})"
            clauses += actorMediaAvailable
            args += id
            require(actorTags.size <= MAX_ACTOR_TAGS)
            val tags = actorTags.sorted().mapIndexed { index, tag ->
                args += tag
                materialTagPredicate(":actor_tag_$index")
            }
            if (tags.isNotEmpty()) {
                clauses += tags.joinToString(if (actorTagMatch == MatchMode.ALL) " AND " else " OR ", "(", ")")
            }
        }
        tagId?.let {id->
            clauses += materialTagPredicate(":context_tag")
            args += id
        }
        fun group(table: String,column: String,include: Set<String>,exclude: Set<String>,match: MatchMode) {
            fun link(id: String,index: Int,excluded: Boolean): String {
                val token=":filter_"+column+"_"+(if(excluded)"not_" else "in_")+index
                args+=id
                if (column == "tagId") return materialTagPredicate(token)
                val direct="EXISTS(SELECT 1 FROM $table l WHERE l.mediaId=m.id AND l.$column=$token)"
                val markers="EXISTS(SELECT 1 FROM marker_people l JOIN video_markers v ON v.id=l.markerId WHERE v.mediaId=m.id AND l.$column=$token)"
                val inherited=if(column=="personId")" OR EXISTS(SELECT 1 FROM collection_people l JOIN media_collections c ON c.collectionId=l.collectionId WHERE c.mediaId=m.id AND l.personId=$token)" else ""
                return "($direct OR $markers$inherited)"
            }
            val each=include.sorted().mapIndexed {i,id->link(id,i,false)}
            if(each.isNotEmpty())clauses+=each.joinToString(if(match==MatchMode.ALL)" AND " else " OR ","(",")")
            exclude.sorted().forEachIndexed {i,id->clauses+="NOT "+link(id,i,true)}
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
                args+=ftsPrefixMatch(words);args.addAll(fallbackArgs)
            } else {clauses+=legacy;args.addAll(fallbackArgs)}
        }
        val asc=ascending ?: (sort in setOf(LibrarySort.OLDEST,LibrarySort.TITLE,LibrarySort.SEASON,LibrarySort.EPISODE))
        val direction=if(asc) "ASC" else "DESC"
        val column=when(sort) {
            LibrarySort.NEWEST,LibrarySort.OLDEST -> if(scope==LibraryScope.TRASH) "m.trashedAt" else "m.addedAt"
            LibrarySort.TITLE -> "m.title COLLATE NOCASE";LibrarySort.SIZE -> "m.sizeBytes"
            LibrarySort.CREATED -> "m.createdAt";LibrarySort.DURATION -> "m.durationMs"
            LibrarySort.LAST_VIEWED -> "NULLIF(vs.lastViewedAt,0)";LibrarySort.MODIFIED -> "NULLIF(vs.modifiedAt,0)"
            LibrarySort.SEASON -> "(SELECT season*2147483649+COALESCE(episode,2147483648) FROM media_collections s WHERE s.mediaId=m.id AND s.collectionId=?)"
            LibrarySort.EPISODE -> "(SELECT episode FROM media_collections s WHERE s.mediaId=m.id AND s.collectionId=?)"
        }
        val serial=sort in setOf(LibrarySort.SEASON,LibrarySort.EPISODE)
        fun key(): String {if(serial)args+=collectionId.orEmpty();return column}
        if(cursor!=null) {
            val comparison=if(asc==(relative>0)) ">" else "<"
            fun nullKey()=key()+" IS NULL"
            fun notNullKey()=key()+" IS NOT NULL"
            fun tie(): String {val k=key();args+=requireNotNull(cursor.value);args+=cursor.id;return "($k = ? AND m.id $comparison ?)"}
            fun compare(): String {val k=key();args+=requireNotNull(cursor.value);return "$k $comparison ?"}
            val condition=if(cursor.value==null) {
                if(relative>0) {val k=nullKey();args+=cursor.id;"($k AND m.id $comparison ?)"}
                else {val a=notNullKey();val b=nullKey();args+=cursor.id;"($a OR ($b AND m.id $comparison ?))"}
            } else if(relative>0) {val n=nullKey();val c=compare();val t=tie();"($n OR $c OR $t)"}
            else {val n=notNullKey();val c=compare();val t=tie();"($n AND ($c OR $t))"}
            clauses+=condition
        }
        val effectiveDirection=if(cursor!=null && relative<0) (if(asc) "DESC" else "ASC") else direction
        if (videoRows != null) {
            clauses += "m.rowid BETWEEN ? AND ?"
            args += videoRows.first
            args += videoRows.last
            if (rejectedVideos.isNotEmpty()) {
                clauses += "m.id NOT IN (${rejectedVideos.joinToString { "?" }})"
                args.addAll(rejectedVideos)
            }
        }
        val order=if (videoRows != null) " ORDER BY m.rowid LIMIT 1" else if(count) "" else {
            val nullColumn=when(sort) {
                LibrarySort.CREATED -> "m.createdAt";LibrarySort.DURATION -> "m.durationMs"
                LibrarySort.LAST_VIEWED -> "NULLIF(vs.lastViewedAt,0)";LibrarySort.MODIFIED -> "NULLIF(vs.modifiedAt,0)"
                LibrarySort.SEASON,LibrarySort.EPISODE -> {args+=collectionId.orEmpty();column};else -> null
            }
            if(serial)args+=collectionId.orEmpty()
            val nullDirection=if(cursor!=null && relative<0) "DESC" else "ASC"
            " ORDER BY " + (nullColumn?.let {"($it IS NULL) $nullDirection, "} ?: "") + "$column $effectiveDirection,m.id $effectiveDirection"
        }
        // A shuffle must use the row-id seek, not sort all active rows through
        // the trash/date index. Other catalog queries keep their normal planner.
        val mediaTable = if (videoRows == null) "media m" else "media m NOT INDEXED"
        return CatalogStatement("SELECT ${if(count) "COUNT(*)" else "m.*"} FROM $mediaTable LEFT JOIN view_states vs ON vs.mediaId=m.id WHERE "+clauses.joinToString(" AND ")+order,args.toList())
    }
}


private const val actorMediaAvailable =
    "NOT EXISTS(SELECT 1 FROM private_removals r WHERE r.mediaId=m.id AND r.state='PENDING')"

private fun personMediaIds(links: String): String {
    val direct = "SELECT p.mediaId AS id FROM media_people p WHERE p.personId=:context_person"
    val derived = """SELECT v.mediaId AS id FROM marker_people p JOIN video_markers v ON v.id=p.markerId WHERE p.personId=:context_person
        UNION SELECT c.mediaId AS id FROM collection_people p JOIN media_collections c ON c.collectionId=p.collectionId WHERE p.personId=:context_person"""
    return when (links) {
        "DIRECT" -> direct
        "DERIVED" -> derived
        "ALL" -> "$direct UNION $derived"
        else -> error("Unknown person relation scope")
    }
}

private fun materialTagPredicate(token: String): String = """(
    EXISTS(SELECT 1 FROM media_tags l WHERE l.mediaId=m.id AND l.tagId=$token)
    OR EXISTS(SELECT 1 FROM video_markers v JOIN marker_tags l ON l.markerId=v.id WHERE v.mediaId=m.id AND l.tagId=$token)
    OR EXISTS(SELECT 1 FROM pdf_bookmarks b JOIN bookmark_tags l ON l.bookmarkId=b.id WHERE b.mediaId=m.id AND l.tagId=$token)
)"""

data class ActorTagCount(val id: String, val name: String, val count: Int)

/** Start with the actor's indexed relations. Count each material once per tag,
 * even when multiple markers or relation paths connect the same material. */
fun actorTagCounts(personId: String, links: String, kind: LibraryKind): SupportSQLiteQuery {
    val args = mutableListOf<Any>(personId)
    val kindClause = if (kind == LibraryKind.ALL) "" else "AND m.kind=?".also { args += kind.name }
    return CatalogStatement(
        """WITH actor_media AS (${personMediaIds(links)}),
        visible AS (
            SELECT a.id FROM actor_media a CROSS JOIN media m ON m.id=a.id
            WHERE m.trashedAt IS NULL AND m.kind IN ('VIDEO','IMAGE') $kindClause AND $actorMediaAvailable
        ),
        tag_links AS (
            SELECT a.id AS mediaId, l.tagId FROM visible a CROSS JOIN media_tags l ON l.mediaId=a.id
            UNION ALL
            SELECT a.id, l.tagId FROM visible a CROSS JOIN video_markers v ON v.mediaId=a.id JOIN marker_tags l ON l.markerId=v.id
            UNION ALL
            SELECT a.id, l.tagId FROM visible a CROSS JOIN pdf_bookmarks b ON b.mediaId=a.id JOIN bookmark_tags l ON l.bookmarkId=b.id
        )
        SELECT t.id, t.name, COUNT(DISTINCT l.mediaId) AS count
        FROM tag_links l JOIN tags t ON t.id=l.tagId
        GROUP BY t.id,t.name ORDER BY count DESC,t.normalizedName,t.id""", args
    ).query()
}

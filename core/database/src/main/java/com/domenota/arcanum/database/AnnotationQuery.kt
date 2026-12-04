package com.domenota.arcanum.database

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery

data class AnnotationRow(val id: String,val mediaId: String,val materialTitle: String,val kind: String,
    val name: String,val position: Long,val endMs: Long?,val description: String,val favorite: Boolean,
    val searchText: String,val createdAt: Long)

data class AnnotationQuery(val kind: String="ALL",val text: String="",val favorite: Boolean=false,
    val personId: String?=null,val tagId: String?=null,val fragmentsOnly: Boolean=false,
    val sort: String="NEWEST",val context: LibraryQuery?=null) {
    fun page(limit: Int=100,offset: Int=0): SupportSQLiteQuery {
        require(kind in setOf("ALL","VIDEO","PDF") && sort in setOf("NEWEST","NAME","MATERIAL","POSITION"))
        require(limit in 1..200 && offset>=0)
        val clauses=mutableListOf<String>();val args=mutableListOf<Any>()
        if(kind!="ALL"){clauses+="a.kind=?";args+=kind}
        val words=catalogKey(text).take(200).split(Regex("[^\\p{L}\\p{N}]+" )).filter {it.isNotBlank()}.take(20)
        if(words.isNotEmpty()) {
            val quote=34.toChar().toString()
            clauses+="EXISTS(SELECT 1 FROM annotation_search f WHERE f.annotationId=a.id AND f.kind=a.kind AND annotation_search MATCH ?)"
            args+=words.joinToString(" AND "){quote+it+quote+"*"}
        } else if(text.isNotBlank()) {clauses+="instr(a.searchText,?)>0";args+=catalogKey(text).take(200)}
        if(favorite)clauses+="a.favorite=1"
        if(fragmentsOnly)clauses+="a.kind='VIDEO' AND a.endMs IS NOT NULL"
        personId?.let {clauses+="a.kind='VIDEO' AND EXISTS(SELECT 1 FROM marker_people p WHERE p.markerId=a.id AND p.personId=?)";args+=it}
        tagId?.let {
            clauses+="((a.kind='VIDEO' AND EXISTS(SELECT 1 FROM marker_tags t WHERE t.markerId=a.id AND t.tagId=?)) OR (a.kind='PDF' AND EXISTS(SELECT 1 FROM bookmark_tags t WHERE t.bookmarkId=a.id AND t.tagId=?)))"
            args+=it;args+=it
        }
        context?.let {query->val plan=query.statementForRead();clauses+="a.mediaId IN (SELECT id FROM (${plan.sql}) context)";args.addAll(plan.args)}
        val union="""SELECT v.id,v.mediaId,m.title AS materialTitle,'VIDEO' AS kind,v.name,v.startMs AS position,v.endMs,v.description,v.favorite,v.searchText,v.createdAt
            FROM video_markers v JOIN media m ON m.id=v.mediaId WHERE m.trashedAt IS NULL
            UNION ALL SELECT b.id,b.mediaId,m.title,'PDF',b.name,b.page,NULL,b.description,b.favorite,b.searchText,b.createdAt
            FROM pdf_bookmarks b JOIN media m ON m.id=b.mediaId WHERE m.trashedAt IS NULL"""
        val order=when(sort){"NAME"->"a.searchText,a.kind,a.id";"MATERIAL"->"a.materialTitle COLLATE NOCASE,a.kind,a.position,a.id";"POSITION"->"a.kind,a.position,a.id";else->"a.createdAt DESC,a.kind,a.id DESC"}
        args+=limit;args+=offset
        return SimpleSQLiteQuery("SELECT a.* FROM ($union) a"+(if(clauses.isEmpty())"" else " WHERE "+clauses.joinToString(" AND "))+" ORDER BY $order LIMIT ? OFFSET ?",args.toTypedArray())
    }
}

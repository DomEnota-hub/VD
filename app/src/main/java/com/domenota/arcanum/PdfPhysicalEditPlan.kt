package com.domenota.arcanum

/**
 * Immutable source snapshots and zero-based original page references.
 * No disk access, rendering or catalog writes: execution must independently
 * verify the source fingerprint and actual page count before staging a PDF.
 */
internal data class PdfEditSource(val mediaId:String,val pageCount:Int,val sha256:String) {
    init { require(mediaId.isNotBlank() && pageCount>0 && sha256.matches(Regex("[a-f0-9]{64}"))) }
}

internal data class PdfEditPage(val mediaId:String,val originalIndex:Int) {
    init { require(mediaId.isNotBlank() && originalIndex>=0) }
}

/**
 * Ordered page-object plan for deletion, reordering, extraction and merging.
 * A page may occur only once: duplicating pages needs a separate annotation policy.
 * The plan never replaces a source file by itself.
 */
internal class PdfPhysicalEditPlan private constructor(
    private val sourceSnapshots:Map<String,PdfEditSource>,
    private val orderedPages:List<PdfEditPage>
) {
    val pageCount:Int get()=orderedPages.size
    fun pages():List<PdfEditPage> = orderedPages.toList()
    fun sources():List<PdfEditSource> = sourceSnapshots.values.toList()
    private val destinationIndices = orderedPages.withIndex().associate { it.value to it.index }

    fun newIndex(mediaId:String,originalIndex:Int):Int? {
        checkSourcePage(mediaId,originalIndex)
        return destinationIndices[PdfEditPage(mediaId,originalIndex)]
    }

    /** Removed pages have no exact destination; never attach their bookmarks to unrelated pages. */
    fun removedReferencedPages(mediaId:String,referenced:Set<Int>):Set<Int> =
        referenced.filterTo(linkedSetOf()) { newIndex(mediaId,it)==null }

    /** Exact remapping for crops and other retained page annotations. Removed entries
     * must be separately reviewed by the caller before replacing a document. */
    fun <T> remapRetained(mediaId:String,values:Map<Int,T>):Map<Int,T> = buildMap {
        for((old,value) in values) newIndex(mediaId,old)?.let { put(it,value) }
    }

    fun remapHidden(mediaId:String,hidden:Set<Int>):Set<Int> {
        val mapped=hidden.mapNotNullTo(linkedSetOf()) { newIndex(mediaId,it) }
        // Keep a readable result even when every retained page was hidden.
        return if(mapped.size==pageCount) emptySet() else mapped
    }

    /** Reading position only: prefer the exact page, otherwise the next original
     * surviving page, then the previous one. If no pages remain from this source,
     * use the first output page. Caller resets the offset if the exact page was removed. */
    fun readingAnchor(mediaId:String,oldPage:Int):Int {
        newIndex(mediaId,oldPage)?.let { return it }
        val candidates=orderedPages.filter { it.mediaId==mediaId }
        val next=candidates.filter { it.originalIndex>oldPage }.minByOrNull { it.originalIndex }
        val previous=candidates.filter { it.originalIndex<oldPage }.maxByOrNull { it.originalIndex }
        return (next ?: previous)?.let { destinationIndices.getValue(it) } ?: 0
    }

    private fun checkSourcePage(mediaId:String,index:Int) {
        val source=requireNotNull(sourceSnapshots[mediaId]) { "PDF_EDIT_UNKNOWN_SOURCE" }
        require(index in 0 until source.pageCount) { "PDF_EDIT_PAGE_OUT_OF_RANGE" }
    }

    companion object {
        fun create(sources:List<PdfEditSource>,pages:List<PdfEditPage>):PdfPhysicalEditPlan {
            require(sources.isNotEmpty() && sources.map { it.mediaId }.distinct().size==sources.size)
            require(pages.isNotEmpty()) { "PDF_EDIT_EMPTY_DOCUMENT" }
            require(pages.distinct().size==pages.size) { "PDF_EDIT_DUPLICATE_PAGE" }
            val plan=PdfPhysicalEditPlan(sources.associateBy { it.mediaId },pages.toList())
            for(page in pages)plan.checkSourcePage(page.mediaId,page.originalIndex)
            return plan
        }
    }
}

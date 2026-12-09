package com.domenota.arcanum

/** Compare page objects through an independently opened reader. Text equality
 * is chunked to avoid materializing a whole document. Pixel comparison is a
 * bounded regression guard, not a proof of every PDF feature. */
internal interface PdfVerificationReader {
    val pageCount: Int
    fun pageSize(page: Int): Pair<Int, Int>
    fun textLength(page: Int): Int
    fun textRange(page: Int, start: Int, length: Int): String
    fun visualDigest(page: Int): String
}

internal fun verifyPdfPageOutput(
    plan: PdfPhysicalEditPlan,
    sources: Map<String, PdfVerificationReader>,
    output: PdfVerificationReader,
    checkAccess: () -> Unit
) {
    checkAccess()
    check(output.pageCount == plan.pageCount) { "PDF_EDIT_OUTPUT_COUNT" }
    for (source in plan.sources()) {
        checkAccess()
        check(sources.getValue(source.mediaId).pageCount == source.pageCount) { "PDF_EDIT_SOURCE_COUNT" }
    }
    for ((index, page) in plan.pages().withIndex()) {
        checkAccess()
        val before = sources.getValue(page.mediaId)
        val old = page.originalIndex
        check(before.pageSize(old) == output.pageSize(index)) { "PDF_EDIT_OUTPUT_GEOMETRY" }
        val count = before.textLength(old)
        check(count >= 0 && count <= 1_000_000 && output.textLength(index) == count) { "PDF_EDIT_OUTPUT_TEXT_LENGTH" }
        var start = 0
        while (start < count) {
            checkAccess()
            val length = minOf(4096, count - start)
            val a = before.textRange(old, start, length)
            val b = output.textRange(index, start, length)
            check(a.isNotEmpty() && a == b) { "PDF_EDIT_OUTPUT_TEXT" }
            start += length
        }
        checkAccess()
        check(before.visualDigest(old) == output.visualDigest(index)) { "PDF_EDIT_OUTPUT_APPEARANCE" }
    }
    checkAccess()
}

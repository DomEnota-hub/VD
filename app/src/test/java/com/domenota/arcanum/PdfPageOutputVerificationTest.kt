package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Test

class PdfPageOutputVerificationTest {
    private data class Page(val text: String, val visual: String, val size: Pair<Int, Int> = 100 to 200)
    private class Reader(private val pages: List<Page>) : PdfVerificationReader {
        override val pageCount get() = pages.size
        override fun pageSize(page: Int) = pages[page].size
        override fun textLength(page: Int) = pages[page].text.length
        override fun textRange(page: Int, start: Int, length: Int) =
            pages[page].text.substring(start, start + length)
        override fun visualDigest(page: Int) = pages[page].visual
    }
    private val a = Page("A".repeat(9000), "page-a")
    private val b = Page("second", "page-b")
    private val c = Page("", "page-c")
    private val source = PdfEditSource("doc", 3, "a".repeat(64))
    private val plan = PdfPhysicalEditPlan.create(listOf(source),
        listOf(PdfEditPage("doc", 2), PdfEditPage("doc", 0)))
    private val inputs = mapOf("doc" to Reader(listOf(a,b,c)))

    @Test fun reorderAndDeletePreserveRetainedPageTextAndAppearance() {
        verifyPdfPageOutput(plan, inputs, Reader(listOf(c,a))) {}
    }
    @Test fun refuseRasterizedOrWrongPages() {
        assertTrue(runCatching { verifyPdfPageOutput(plan, inputs, Reader(listOf(c,a.copy(text="")))) {} }.isFailure)
        assertTrue(runCatching { verifyPdfPageOutput(plan, inputs, Reader(listOf(a,c))) {} }.isFailure)
        assertTrue(runCatching { verifyPdfPageOutput(plan, inputs, Reader(listOf(c,a.copy(visual="changed")))) {} }.isFailure)
        assertTrue(runCatching { verifyPdfPageOutput(plan, inputs, Reader(listOf(c,a.copy(size=200 to 100)))) {} }.isFailure)
        assertTrue(runCatching { verifyPdfPageOutput(plan, inputs, Reader(listOf(c))) {} }.isFailure)
        assertTrue(runCatching { verifyPdfPageOutput(plan, inputs, Reader(listOf(c,a.copy(text="A".repeat(8999)+"B")))) {} }.isFailure)
    }
    @Test fun authorizationFailureStopsVerification() {
        var calls = 0
        assertTrue(runCatching { verifyPdfPageOutput(plan, inputs, Reader(listOf(c,a))) {
            if (++calls == 5) throw IllegalStateException("revoked")
        }}.isFailure)
        assertEquals(5,calls)
    }
}

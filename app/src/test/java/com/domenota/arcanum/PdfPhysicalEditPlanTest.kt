package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Test

class PdfPhysicalEditPlanTest {
    private val a=PdfEditSource("a",5,"a".repeat(64))
    private val b=PdfEditSource("b",2,"b".repeat(64))
    private fun page(index:Int)=PdfEditPage("a",index)

    @Test fun reorderAndDeletePreserveExactPageReferences() {
        val plan=PdfPhysicalEditPlan.create(listOf(a),listOf(page(4),page(0),page(2)))
        assertEquals(3,plan.pageCount)
        assertEquals(0,plan.newIndex("a",4))
        assertEquals(1,plan.newIndex("a",0))
        assertNull(plan.newIndex("a",1))
        assertEquals(setOf(1,3),plan.removedReferencedPages("a",setOf(0,1,3,4)))
        assertEquals(mapOf(0 to "crop4",2 to "crop2"),plan.remapRetained("a",mapOf(1 to "removed",2 to "crop2",4 to "crop4")))
        assertEquals(2,plan.readingAnchor("a",1))
        assertEquals(0,plan.readingAnchor("a",3))
    }

    @Test fun mergeAndExtractionKeepSourceIdentity() {
        val plan=PdfPhysicalEditPlan.create(listOf(a,b),listOf(PdfEditPage("b",1),page(3),PdfEditPage("b",0)))
        assertEquals(0,plan.newIndex("b",1))
        assertEquals(1,plan.newIndex("a",3))
        assertEquals(2,plan.newIndex("b",0))
        assertNull(plan.newIndex("a",0))
        assertEquals(setOf(1),plan.remapHidden("a",setOf(3,4)))
        assertEquals(emptySet<Int>(),PdfPhysicalEditPlan.create(listOf(a),listOf(page(0))).remapHidden("a",setOf(0)))
    }

    @Test fun rejectsEmptyDuplicateUnknownAndOutOfRangePages() {
        assertTrue(runCatching { PdfPhysicalEditPlan.create(listOf(a),emptyList()) }.isFailure)
        assertTrue(runCatching { PdfPhysicalEditPlan.create(listOf(a),listOf(page(0),page(0))) }.isFailure)
        assertTrue(runCatching { PdfPhysicalEditPlan.create(listOf(a),listOf(page(5))) }.isFailure)
        assertTrue(runCatching { PdfPhysicalEditPlan.create(listOf(a),listOf(PdfEditPage("b",0))) }.isFailure)
        assertTrue(runCatching { PdfPhysicalEditPlan.create(listOf(a,a),listOf(page(0))) }.isFailure)
    }

    @Test fun snapshotsAreIsolatedFromMutableDrafts() {
        val draft=mutableListOf(page(0),page(3))
        val sources=mutableListOf(a)
        val plan=PdfPhysicalEditPlan.create(sources,draft)
        draft.clear();sources.clear()
        assertEquals(listOf(page(0),page(3)),plan.pages())
        assertEquals(listOf(a),plan.sources())
    }
}

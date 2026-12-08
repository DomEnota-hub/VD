package com.domenota.arcanum
import org.junit.Assert.*
import org.junit.Test
import com.domenota.arcanum.database.PersonTemplateLabel

class ImportResultDetailsTest {
    @Test fun skippedReasonsNeverInventLocation(){
        assertEquals("Дубликат",importIssue("SKIPPED","DUPLICATE_SKIPPED_ACTIVE").first)
        assertEquals("Дубликат в корзине",importIssue("SKIPPED","DUPLICATE_SKIPPED_IN_TRASH").first)
        assertTrue(importIssue("SKIPPED","DUPLICATE_SKIPPED").second.contains("не сохранил"))
        assertEquals("Отменено",importIssue("SKIPPED","BATCH_CANCELLED").first)
        assertEquals("Недостаточно места",importIssue("FAILED","LOW_SPACE").first)
        assertEquals("Причина не сохранена.",importIssue("SKIPPED",null).second)
    }
    @Test fun effectiveTagsAreUnionAndManualSelectionIsIndependent(){
        val p=PersonTemplateLabel("p","P","t","Tag")
        val q=PersonTemplateLabel("q","Q","t","Tag")
        assertEquals(setOf("t","m"),effectiveImportTags(setOf("m"),listOf(p,q)))
        assertEquals(setOf("t","m"),effectiveImportTags(setOf("m"),listOf(q)))
        assertEquals(setOf("m"),effectiveImportTags(setOf("m"),emptyList()))
        assertEquals(setOf("t"),effectiveImportTags(setOf("t"),emptyList()))
    }
}

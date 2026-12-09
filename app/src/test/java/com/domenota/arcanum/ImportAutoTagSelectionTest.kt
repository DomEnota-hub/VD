package com.domenota.arcanum

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportAutoTagSelectionTest {
    @Test fun autoOnlyNeverBecomesManualAndOverlapRemainsManual(){
        assertEquals(setOf("manual","both"),manualImportTagSelection(setOf("both"),setOf("manual","both","auto"),setOf("both","auto")))
        assertEquals(setOf("both"),manualImportTagSelection(setOf("manual","both"),setOf("auto"),setOf("both","auto")))
        assertEquals(setOf("new"),manualImportTagSelection(emptySet(),setOf("auto","new"),setOf("auto")))
    }
}

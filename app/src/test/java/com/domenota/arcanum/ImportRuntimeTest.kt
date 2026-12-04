package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Test

class ImportRuntimeTest {
    @Test fun lateOldServiceEventsCannotReviveOrEraseReplacementRunForSameBatch() {
        val runtime = ImportRuntime()
        assertTrue(runtime.register("old-owner", "batch"))
        runtime.finish("old-owner")
        assertTrue(runtime.register("new-owner", "batch"))
        runtime.progress("old-owner", ImportProgress("batch", "item", 1, 2, "COPYING"))
        runtime.finish("old-owner")
        assertFalse(runtime.isActive("old-owner"))
        assertTrue(runtime.isActive("new-owner"))
        assertEquals(listOf("new-owner"), runtime.runs.value.map { it.runId })
        assertNull(runtime.runs.value.single().progress)
    }

    @Test fun duplicateAndOverflowDeliveriesCannotReplaceActiveOperations() {
        val runtime = ImportRuntime()
        assertTrue(runtime.register("one", "batch"))
        assertFalse(runtime.register("another", "batch"))
        assertFalse(runtime.register("one", "different"))
        repeat(31) { assertTrue(runtime.register("run-$it", "batch-$it")) }
        assertFalse(runtime.register("overflow", "extra"))
        assertEquals(32, runtime.runs.value.size)
        runtime.finish("one")
        assertTrue(runtime.register("after-completion", "extra"))
    }
}

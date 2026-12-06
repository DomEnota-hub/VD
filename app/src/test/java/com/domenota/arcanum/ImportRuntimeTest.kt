package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Test

class ImportRuntimeTest {
    @Test fun startAdmissionAndWorkerExitHaveDistinctGenerations(){
        var now=100L
        val runtime=ImportRuntime(clock={now})
        val initial=runtime.execution.value
        assertTrue(initial.idle("b"))
        assertTrue(runtime.beginStart("b"));assertFalse(runtime.beginStart("b"))
        val starting=runtime.execution.value
        assertFalse(starting.idle("b"));assertTrue(starting.generation>initial.generation)
        assertTrue(runtime.register("run","b"))
        val running=runtime.execution.value
        assertTrue(running.starting.isEmpty());assertFalse(running.idle("b"));assertTrue(running.generation>starting.generation)
        runtime.finish("run")
        assertTrue(runtime.execution.value.idle("b"));assertTrue(runtime.execution.value.generation>running.generation)
        assertTrue(runtime.beginStart("b"));now+=60_000L;runtime.expireStarts()
        assertTrue(runtime.execution.value.idle("b"));assertEquals("IMPORT_START_TIMEOUT",runtime.error.value?.code)
        assertTrue(runtime.beginStart("b"));runtime.report("b","IMPORT_START_REJECTED")
        assertTrue(runtime.execution.value.idle("b"))
    }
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

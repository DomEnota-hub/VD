package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Test

class ExportRuntimeTest {
    @Test fun stoppingRevokesExecutionButDoesNotReleaseOwnershipEarly() {
        val runtime=ImportRuntime()
        assertTrue(runtime.register("run","batch"))
        assertTrue(runtime.isActive("run"))
        runtime.requestStop("batch")
        assertFalse(runtime.isActive("run"))
        assertFalse(runtime.register("replacement","batch"))
        assertEquals("batch",runtime.runs.value.single().batchId)
        runtime.finish("run")
        assertTrue(runtime.register("replacement","batch"))
        assertTrue(runtime.isActive("replacement"))
    }
    @Test fun permitsAreOneUseAndSeparateByRegistry() {
        val imports=ImportRunPermits({true},{10L})
        val exports=ImportRunPermits({true},{10L})
        val token=requireNotNull(imports.issue("batch"))
        assertFalse(exports.take("batch",token))
        assertTrue(imports.take("batch",token))
        assertFalse(imports.take("batch",token))
    }
}

package com.domenota.arcanum

import org.junit.Assert.assertEquals
import org.junit.Test

class MlResumePolicyTest {
    @Test fun resumeAutomaticallyAtSavedPosition() {
        assertEquals(42000L, mlResumePosition(42000, 120000, false))
    }
    @Test fun startAtZeroForNewCompletedOrTrashedVideo() {
        assertEquals(0L, mlResumePosition(0, 120000, false))
        assertEquals(0L, mlResumePosition(1000, 120000, false))
        assertEquals(0L, mlResumePosition(118500, 120000, false))
        assertEquals(0L, mlResumePosition(42000, 120000, true))
        assertEquals(0L, mlResumePosition(-5, 120000, false))
    }
}

package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Test

class TransferAcceptanceTest {
    @Test fun approvedBuildCapabilityEnablesExistingConfirmedOperations() {
        assertTrue(BuildConfig.CONFIRMED_FILE_OPERATIONS_ENABLED)
        assertEquals(BuildConfig.CONFIRMED_FILE_OPERATIONS_ENABLED, TransferAcceptance.EXTERNAL_SOURCE_REMOVAL)
        assertEquals(BuildConfig.CONFIRMED_FILE_OPERATIONS_ENABLED, TransferAcceptance.PRIVATE_SOURCE_REMOVAL)
        assertEquals(BuildConfig.CONFIRMED_FILE_OPERATIONS_ENABLED, TransferAcceptance.PERMANENT_TRASH_PURGE)
    }
}

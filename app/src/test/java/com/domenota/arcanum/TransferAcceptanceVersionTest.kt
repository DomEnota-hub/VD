package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Test

class TransferAcceptanceVersionTest {
    @Test fun exactPrivateCandidatesRetainPreviouslyApprovedCapabilities() {
        assertTrue(isApprovedPrivatePreview(5,"0.1.0-preview.4"))
        assertTrue(isApprovedPrivatePreview(6,"0.1.0-preview.5"))
        assertTrue(isApprovedPrivatePreview(6,"0.1.0-preview.5-test"))
        assertTrue(TransferAcceptance.EXTERNAL_SOURCE_REMOVAL)
        assertTrue(TransferAcceptance.PRIVATE_SOURCE_REMOVAL)
        assertTrue(TransferAcceptance.PERMANENT_TRASH_PURGE)
    }
    @Test fun unknownAndMismatchedVersionsFailClosed() {
        assertFalse(isApprovedPrivatePreview(7,"0.1.0-preview.6"))
        assertFalse(isApprovedPrivatePreview(6,"0.1.0-preview.4"))
        assertFalse(isApprovedPrivatePreview(6,"1.0.0"))
        assertFalse(isApprovedPrivatePreview(6,"0.1.0-preview.5-test-test"))
        assertFalse(isApprovedPrivatePreview(4,"0.1.0-preview.3"))
    }
}

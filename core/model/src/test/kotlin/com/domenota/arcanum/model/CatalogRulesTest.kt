package com.domenota.arcanum.model

import org.junit.Assert.*
import org.junit.Test

class CatalogRulesTest {
    @Test fun searchTreatsYoCaseAndWhitespaceEqually() {
        assertEquals("елка новый", normalizeSearch("  ЁЛКА   Новый  "))
    }
    @Test fun unknownOrLargeSizesNeverNarrowToInt() {
        assertEquals(5_000_000_000L, MediaSize(5_000_000_000L).bytes)
        assertNull(MediaSize(null).bytes)
        assertThrows(IllegalArgumentException::class.java) { MediaSize(-1L) }
    }
    @Test fun markersRequireStrictlyOrderedBounds() {
        assertEquals(0L, VideoMarkerBounds(0, null, 100).startMs)
        assertEquals(100L, VideoMarkerBounds(99, 100, 100).endMs)
        assertThrows(IllegalArgumentException::class.java) { VideoMarkerBounds(90, 90, 100) }
        assertThrows(IllegalArgumentException::class.java) { VideoMarkerBounds(-1, null, 100) }
        assertThrows(IllegalArgumentException::class.java) { VideoMarkerBounds(101, null, 100) }
    }
    @Test fun destructiveCleanupRequiresVerifiedCatalogCommit() {
        assertFalse(TransferState.QUEUED.canRemoveSource)
        assertFalse(TransferState.COPYING.canRemoveSource)
        assertFalse(TransferState.VERIFIED.canRemoveSource)
        assertTrue(TransferState.CATALOG_COMMITTED.canRemoveSource)
        assertFalse(TransferState.FAILED.canRemoveSource)
    }
}

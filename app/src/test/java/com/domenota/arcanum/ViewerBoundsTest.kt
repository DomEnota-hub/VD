package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Test

class ViewerBoundsTest {
    @Test fun pdfRenderingPreservesAspectAndBoundsExtremeDimensions() {
        assertEquals(768 to 1536, viewerRenderSize(2000,4000,1536))
        assertEquals(1 to 1536, viewerRenderSize(1,Int.MAX_VALUE,1536))
        assertEquals(100 to 200, viewerRenderSize(100,200,1536))
        assertThrows(IllegalArgumentException::class.java) { viewerRenderSize(0,1,1536) }
    }
    @Test fun resumeNeverExceedsDurationOrMarksViewedByItself() {
        assertEquals(5_000_000_000L, videoResumePosition(5_000_000_000L, 6_000_000_000L))
        assertEquals(100L, videoResumePosition(200,100))
        assertEquals(0L, videoResumePosition(-1,100))
        assertEquals(0L, videoResumePosition(100,-1))
    }
}

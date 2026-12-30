package com.domenota.arcanum

import org.junit.Assert.assertEquals
import org.junit.Test

class CompactLandscapeTest {
    @Test fun measuredGeometryDoesNotRequireArbitraryThresholds(){
        org.junit.Assert.assertTrue(isWideViewport(853,384))
        org.junit.Assert.assertTrue(isWideViewport(460,220))
        org.junit.Assert.assertTrue(isWideViewport(900,500))
        org.junit.Assert.assertFalse(isWideViewport(384,853))
        org.junit.Assert.assertFalse(isWideViewport(0,0))
    }
    @Test fun portraitPreferenceIsUnchanged(){
        assertEquals(2,landscapeGridColumns(2,411,false))
        assertEquals(4,landscapeGridColumns(4,411,false))
    }
    @Test fun landscapeUsesWidthWithoutLosingDensityChoice(){
        assertEquals(4,landscapeGridColumns(2,800,true))
        assertEquals(6,landscapeGridColumns(3,800,true))
        assertEquals(8,landscapeGridColumns(4,800,true))
        assertEquals(8,landscapeGridColumns(4,1200,true))
    }
}

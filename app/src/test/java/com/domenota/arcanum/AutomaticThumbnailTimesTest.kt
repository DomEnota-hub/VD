package com.domenota.arcanum
import org.junit.Assert.*
import org.junit.Test
class AutomaticThumbnailTimesTest {
    @Test fun boundedFallbackTimes() {
        assertEquals(listOf(0L),automaticThumbnailTimes(null))
        assertEquals(listOf(0L),automaticThumbnailTimes(1L))
        assertEquals(listOf(0L,250L,500L),automaticThumbnailTimes(1000L))
        assertEquals(listOf(0L,2000L,10000L),automaticThumbnailTimes(3600000L))
        for(duration in listOf(2L,3L,100L,15000L,Long.MAX_VALUE)) {
            val times=automaticThumbnailTimes(duration)
            assertTrue(times.size<=3)
            assertTrue(times.all{it>=0 && it<duration})
            assertEquals(times.distinct(),times)
        }
    }
}

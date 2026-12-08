package com.domenota.arcanum
import org.junit.Assert.*
import org.junit.Test
class AutomaticThumbnailTimesTest {
    @Test fun stableInteriorSamplesAreBounded() {
        assertEquals(listOf(0L),automaticThumbnailTimes(null))
        assertEquals(listOf(0L),automaticThumbnailTimes(1L))
        for(duration in listOf(2L,3L,100L,15000L,3600000L,Long.MAX_VALUE))
            for(seed in listOf(0,123,Int.MIN_VALUE,Int.MAX_VALUE)) {
                val times=automaticThumbnailTimes(duration,seed)
                assertTrue(times.size in 1..3)
                assertTrue(times.all{it>=0 && it<duration})
                assertEquals(times.distinct(),times)
                assertEquals(times,automaticThumbnailTimes(duration,seed))
                if(duration>=10000)assertTrue(times.all{it>=duration/100*15 && it<=duration/100*80+80})
            }
        assertNotEquals(automaticThumbnailTimes(3600000,1),automaticThumbnailTimes(3600000,2))
    }
}

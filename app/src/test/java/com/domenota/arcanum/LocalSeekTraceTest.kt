package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Test

class LocalSeekTraceTest {
    @Test fun onlyAcknowledgedLatestSeekHasFrameLatency(){
        val trace=LocalSeekTrace()
        val first=trace.begin(10000,100,false)
        assertNull(trace.frame(120))
        val next=trace.begin(20000,130,false)
        assertNotEquals(first.id,next.id)
        assertNull(trace.discontinuity(10000,140))
        assertEquals(20L,trace.discontinuity(19900,150)?.elapsedMs)
        assertEquals(next.id,trace.ready(170)?.id)
        assertNull(trace.ready(175))
        assertEquals(70L,trace.frame(200)?.elapsedMs)
        assertNull(trace.frame(210))
    }
    @Test fun preciseSeekAndMissingCallbacksAreNotReportedAsSuccess(){
        val trace=LocalSeekTrace()
        val request=trace.begin(9000,0,true)
        assertNull(trace.discontinuity(8800,10))
        assertNull(trace.ready(100))
        assertNull(trace.frame(200))
        assertNull(trace.expire(2499))
        assertEquals(request.id,trace.expire(2500)?.id)
        assertNull(trace.frame(2600))
    }
}

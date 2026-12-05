package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Test

class TransferRateTest {
    @Test fun rateUsesMeasuredByteDeltaAndTime() {
        assertNull(transferRate(100,0))
        assertNull(transferRate(100,249))
        assertNull(transferRate(-1,500))
        assertEquals(2000L,transferRate(1000,500))
        assertEquals(0L,transferRate(0,1000))
        assertEquals(Long.MAX_VALUE,transferRate(Long.MAX_VALUE,250))
    }
}

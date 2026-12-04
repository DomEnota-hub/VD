package com.domenota.arcanum.model

import org.junit.Assert.*
import org.junit.Test

class TrashRetentionTest {
    private val day = TrashRetention.DAY_MS

    @Test fun defaultsAndAllApprovedDurations() {
        assertEquals(TrashRetention.DAYS_30, TrashRetention.DEFAULT)
        assertEquals(listOf(7, 14, 30, 60, 90, null), TrashRetention.entries.map { it.days })
        for (policy in TrashRetention.entries.filter { it.days != null }) {
            val duration = policy.days!!.toLong() * day
            assertEquals(duration, policy.remainingMillis(100L, 100L))
            assertEquals(100L, policy.expiredThrough(duration + 100L))
            assertEquals(0L, policy.remainingMillis(100L, duration + 100L))
        }
    }

    @Test fun manualNeverExpiresOrWarns() {
        assertNull(TrashRetention.MANUAL.expiredThrough(Long.MAX_VALUE))
        assertNull(TrashRetention.MANUAL.remainingMillis(0L, Long.MAX_VALUE))
        assertFalse(TrashRetention.MANUAL.warns(0L, Long.MAX_VALUE))
    }

    @Test fun boundaryAndWarningAtThreeDays() {
        val p = TrashRetention.DAYS_7
        assertNull(p.expiredThrough(7 * day - 1))
        assertEquals(0L, p.expiredThrough(7 * day))
        assertFalse(p.warns(day, 5 * day - 1))
        assertTrue(p.warns(day, 5 * day))
        assertTrue(p.warns(day, 8 * day))
    }

    @Test fun clockRewindAndLongLimitsDoNotOverflow() {
        val p = TrashRetention.DAYS_90
        assertEquals(90 * day, p.remainingMillis(Long.MAX_VALUE, 0))
        assertEquals(0L, p.remainingMillis(0, Long.MAX_VALUE))
        assertThrows(IllegalArgumentException::class.java) { p.expiredThrough(-1) }
        assertThrows(IllegalArgumentException::class.java) { p.remainingMillis(-1, 0) }
    }
}

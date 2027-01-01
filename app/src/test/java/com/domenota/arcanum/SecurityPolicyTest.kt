package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Test

class SecurityPolicyTest {
    @Test fun allTimeoutsLockExactlyAtBoundary() {
        for (timeout in SecurityPolicy.timeouts) {
            assertEquals(timeout, SecurityPolicy.normalizeTimeout(timeout))
            assertTrue(SecurityPolicy.shouldLock(timeout, 1000, 1000 + timeout))
            assertTrue(SecurityPolicy.shouldLock(timeout, 1000, 999))
            if (timeout > 0) {
                assertFalse(SecurityPolicy.shouldLock(timeout, 1000, 999 + timeout))
                assertEquals(1L, SecurityPolicy.remaining(timeout, 1000, 999 + timeout))
            }
        }
    }
    @Test fun invalidTimeoutIsImmediate() {
        for (invalid in listOf(-1L, 1L, Long.MAX_VALUE)) {
            assertEquals(0L, SecurityPolicy.normalizeTimeout(invalid))
            assertTrue(SecurityPolicy.shouldLock(invalid, 1000, 1000))
        }
    }
    @Test fun visibleScreensShareTheCaptureSwitchAndBackgroundKeepsPrivacy() {
        for (blocked in listOf(false, true)) for (hideRecents in listOf(false, true)) {
            for (authorized in listOf(false, true)) {
                assertEquals(blocked, SecurityPolicy.secureWindow(blocked, hideRecents, true, authorized))
                assertEquals(blocked || hideRecents || !authorized,
                    SecurityPolicy.secureWindow(blocked, hideRecents, false, authorized))
            }
        }
    }
}

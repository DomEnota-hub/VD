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
    @Test fun lockedWindowsAlwaysSecureAndLegacyRecentsSafe() {
        for (api in listOf(26, 32, 33, 35)) {
            for (screenshots in listOf(false, true)) for (recents in listOf(false, true)) {
                for (foreground in listOf(false, true)) {
                    assertTrue(SecurityPolicy.secureWindow(api, screenshots, recents, foreground, false))
                    assertEquals(screenshots || (recents && (api < 33 || !foreground)),
                        SecurityPolicy.secureWindow(api, screenshots, recents, foreground, true))
                }
            }
        }
    }
}

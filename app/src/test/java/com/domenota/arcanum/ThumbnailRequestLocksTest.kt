package com.domenota.arcanum

import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailRequestLocksTest {
    @Test fun sameCacheKeySharesGateAndGateCountIsBounded() {
        val locks = ThumbnailRequestLocks()
        assertSame(locks.forKey("document-cover"), locks.forKey("document-cover"))
        val gates = (0 until 2000).map { locks.forKey("thumbnail-$it") }.toSet()
        assertTrue(gates.size in 2..64)
    }
}

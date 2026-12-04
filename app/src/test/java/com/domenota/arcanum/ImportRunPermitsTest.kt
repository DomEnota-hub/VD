package com.domenota.arcanum

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Process-local operation permission, not a replacement for the UI access gate. */
class ImportRunPermitsTest {
    private var allowed = true
    private var now = 1_000L
    private lateinit var permits: ImportRunPermits
    @Before fun prepare() { permits = ImportRunPermits({ allowed }, { now }) }

    @Test fun lockedUiCannotIssueNewRunButConfirmedRunCanStartInBackground() {
        val token = requireNotNull(permits.issue("confirmed"))
        allowed = false
        assertNull(permits.issue("new-batch"))
        assertTrue(permits.take("confirmed", token))
        assertFalse(permits.take("confirmed", token))
    }

    @Test fun wrongBatchConsumesTokenWithoutAuthorizingEitherBatch() {
        val token = requireNotNull(permits.issue("one"))
        assertFalse(permits.take("two", token))
        assertFalse(permits.take("one", token))
        assertFalse(permits.take("one", "unknown"))
    }

    @Test fun expiredOrRewoundElapsedTimeNeverRevivesToken() {
        val expired = requireNotNull(permits.issue("one"))
        now += 60_000
        assertFalse(permits.take("one", expired))
        now = 1_000
        assertFalse(permits.take("one", expired))
        val rewound = requireNotNull(permits.issue("two"))
        now--
        assertFalse(permits.take("two", rewound))
        now++
        assertFalse(permits.take("two", rewound))
    }

    @Test fun processRecreationRequiresFreshAuthorization() {
        val old = requireNotNull(permits.issue("one"))
        val restarted = ImportRunPermits({ false }, { now })
        assertFalse(restarted.take("one", old))
        assertNull(restarted.issue("one"))
    }

    @Test fun cancelOneBatchLeavesOtherConfirmedBatchUsable() {
        val first = requireNotNull(permits.issue("one"))
        val another = requireNotNull(permits.issue("one"))
        val second = requireNotNull(permits.issue("two"))
        permits.revokeBatch("one")
        assertFalse(permits.take("one", first))
        assertFalse(permits.take("one", another))
        assertTrue(permits.take("two", second))
    }

    @Test fun boundedPendingRunsExpireWithoutUnboundedMemoryGrowth() {
        val tokens = (0 until 32).map { requireNotNull(permits.issue("batch-$it")) }
        assertEquals(32, tokens.distinct().size)
        assertNull(permits.issue("overflow"))
        now += 60_000
        assertNotNull(permits.issue("after-expiry"))
        assertFalse(permits.take("batch-0", tokens.first()))
    }

    @Test fun invalidIdsAndFailedAuthorizationDoNotProduceTokens() {
        for (id in listOf("", " ", "../one", "file://private", "x".repeat(101))) {
            assertTrue(runCatching { permits.issue(id) }.exceptionOrNull() is IllegalArgumentException)
        }
        assertNull(ImportRunPermits({ error("authorization unavailable") }, { now }).issue("one"))
        now = -1
        assertNull(permits.issue("one"))
    }

    @Test fun concurrentDeliveryAcceptsExactlyOneConsumer() {
        val token = requireNotNull(permits.issue("one"))
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(8)
        try {
            val attempts = (1..8).map { executor.submit<Boolean> {
                check(start.await(2, TimeUnit.SECONDS))
                permits.take("one", token)
            } }
            start.countDown()
            assertEquals(1, attempts.count { it.get(3, TimeUnit.SECONDS) })
        } finally { executor.shutdownNow() }
    }
}

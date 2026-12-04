package com.domenota.arcanum

import android.os.SystemClock
import java.util.UUID

/**
 * Permission to start one already confirmed batch. Memory only, never a UI unlock.
 * Issuance requires the actual gate; delivery may follow ordinary backgrounding.
 * The consumer removes the nonce before checking scope/time, so no replay is possible.
 */
internal class ImportRunPermits(
    private val isAuthorized: () -> Boolean,
    private val elapsedNow: () -> Long = SystemClock::elapsedRealtime
) {
    private data class Pending(val batchId: String, val issuedAt: Long)
    private val pending = mutableMapOf<String, Pending>()

    @Synchronized fun issue(batchId: String): String? {
        require(BATCH_ID.matches(batchId))
        val authorized = try { isAuthorized() } catch (_: Exception) { false }
        if (!authorized) return null
        val now = elapsedNow()
        if (now < 0) return null
        pending.entries.removeAll { !validAt(it.value, now) }
        if (pending.size >= MAX_PENDING) return null
        val token = UUID.randomUUID().toString()
        pending[token] = Pending(batchId, now)
        return token
    }

    @Synchronized fun take(batchId: String, token: String): Boolean {
        val entry = pending.remove(token) ?: return false
        return entry.batchId == batchId && validAt(entry, elapsedNow())
    }

    @Synchronized fun revokeBatch(batchId: String) {
        pending.entries.removeAll { it.value.batchId == batchId }
    }

    @Synchronized fun clear() = pending.clear()

    private fun validAt(entry: Pending, now: Long) =
        now >= entry.issuedAt && now - entry.issuedAt < DELIVERY_WINDOW_MILLIS

    private companion object {
        val BATCH_ID = Regex("[A-Za-z0-9_-]{1,100}")
        const val MAX_PENDING = 32
        const val DELIVERY_WINDOW_MILLIS = 60_000L
    }
}

package com.domenota.arcanum

/** Pure policy. The elapsed clock cannot be moved by changing wall-clock time. */
internal object SecurityPolicy {
    val timeouts = listOf(0L, 15_000L, 30_000L, 60_000L, 300_000L, 900_000L)
    fun normalizeTimeout(value: Long) = value.takeIf { it in timeouts } ?: 0L
    fun shouldLock(timeout: Long, stoppedAt: Long, now: Long): Boolean {
        val safeTimeout = normalizeTimeout(timeout)
        return now < stoppedAt || safeTimeout == 0L || now - stoppedAt >= safeTimeout
    }
    fun remaining(timeout: Long, stoppedAt: Long, now: Long): Long =
        if (shouldLock(timeout, stoppedAt, now)) 0 else normalizeTimeout(timeout) - (now - stoppedAt)

    /** A visible Arcanum screen follows the saved capture preference.
     * Background task snapshots retain their separate privacy boundary. */
    fun secureWindow(blockScreenshots: Boolean, hideRecents: Boolean,
                     foreground: Boolean, authorized: Boolean): Boolean =
        blockScreenshots || (!foreground && (hideRecents || !authorized))
}

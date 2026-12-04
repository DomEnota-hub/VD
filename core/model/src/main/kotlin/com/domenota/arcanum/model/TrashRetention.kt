package com.domenota.arcanum.model

/** Retention is counted from deletion time, not the date of import. No file side effects. */
enum class TrashRetention(val days: Int?) {
    DAYS_7(7), DAYS_14(14), DAYS_30(30), DAYS_60(60), DAYS_90(90), MANUAL(null);

    /** Null means there are no eligible timestamps yet, or manual-only retention. */
    fun expiredThrough(now: Long): Long? {
        require(now >= 0L)
        val interval = days?.toLong()?.times(DAY_MS) ?: return null
        return if (now >= interval) now - interval else null
    }

    /** Clock rewind must not make an item eligible early. */
    fun remainingMillis(trashedAt: Long, now: Long): Long? {
        require(trashedAt >= 0L && now >= 0L)
        val interval = days?.toLong()?.times(DAY_MS) ?: return null
        val age = if (now >= trashedAt) now - trashedAt else 0L
        return (interval - age).coerceAtLeast(0L)
    }

    fun warns(trashedAt: Long, now: Long): Boolean =
        remainingMillis(trashedAt, now)?.let { it <= 3L * DAY_MS } ?: false

    companion object {
        const val DAY_MS = 86_400_000L
        val DEFAULT = DAYS_30
    }
}

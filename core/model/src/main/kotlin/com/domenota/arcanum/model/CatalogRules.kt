package com.domenota.arcanum.model

import java.util.Locale

fun normalizeSearch(value: String): String =
    value.lowercase(Locale.ROOT).replace('ё', 'е').trim().replace(Regex("\\s+"), " ")

data class MediaSize(val bytes: Long?) {
    init { require(bytes == null || bytes >= 0L) }
}

data class VideoMarkerBounds(val startMs: Long, val endMs: Long?, val durationMs: Long) {
    init {
        require(durationMs >= 0L && startMs in 0..durationMs)
        require(endMs == null || (endMs > startMs && endMs <= durationMs))
    }
}

/** VERIFIED alone cannot authorize source cleanup: the catalog must be durably committed. */
enum class TransferState(val canRemoveSource: Boolean = false) {
    QUEUED, COPYING, VERIFIED, CATALOG_COMMITTED(true), COMPLETED, SOURCE_RETAINED, PAUSED, FAILED, CANCELLED
}

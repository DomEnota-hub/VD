package com.domenota.arcanum

internal data class SeekFeedbackState(
    val message: String? = null,
    val revision: Int = 0,
) {
    fun show(deltaMs: Long): SeekFeedbackState = copy(
        message = (if (deltaMs < 0L) "−" else "+") + kotlin.math.abs(deltaMs / 1000L) + " с",
        revision = revision + 1,
    )

    fun clearIfCurrent(expectedRevision: Int): SeekFeedbackState =
        if (revision == expectedRevision) copy(message = null) else this
}

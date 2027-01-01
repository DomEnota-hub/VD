package com.domenota.arcanum

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resumeWithException

internal data class VideoCoverFrame(val position: Long, val bitmap: Bitmap, val fromSavedCover: Boolean = false)

/** A stuck native decoder cannot hold up the caller or cause new workers to pile up. */
internal object VideoCoverDecode {
    private val workers = Dispatchers.IO.asExecutor()
    private val slots = Semaphore(2)

    suspend fun load(
        timeoutMs: Long = 5_000L,
        decode: (stillWanted: () -> Boolean) -> VideoCoverFrame?,
    ): VideoCoverFrame? = withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine { result ->
            if (!slots.tryAcquire()) {
                result.resume(null) { _, _, _ -> }
                return@suspendCancellableCoroutine
            }
            workers.execute {
                try {
                    val frame = if (result.isActive) decode { result.isActive } else null
                    result.resume(frame) { _, unused, _ -> unused?.bitmap?.recycle() }
                } catch (error: Exception) {
                    if (result.isActive) result.resumeWithException(error)
                } catch (error: OutOfMemoryError) {
                    if (result.isActive) result.resumeWithException(error)
                } finally {
                    slots.release()
                }
            }
        }
    }
}

internal fun coverRetryPositions(position: Long, duration: Long): List<Long> {
    val last = duration.coerceAtLeast(1L) - 1L
    return listOf(position.coerceIn(0, last), last / 2, last / 4).distinct()
}

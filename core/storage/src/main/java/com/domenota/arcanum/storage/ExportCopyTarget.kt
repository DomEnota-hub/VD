package com.domenota.arcanum.storage

import java.io.InputStream
import java.io.OutputStream

/**
 * Contract for a future exclusive, freshly created staging destination.
 * Implementations must enforce ownership, distinctness from the private source,
 * non-overwrite and durability appropriate to their provider before returning
 * from writeNewAndSync. Invoke the writer exactly once, close the output, and
 * independently reopen that same staged object for readback. A failure/cancel
 * may leave staged bytes; do not delete ambiguous or pre-existing objects.
 * No Android/SAF implementation is enabled. An arbitrary OutputStream is not
 * evidence of provider durability or atomic publication.
 */
interface ExportCopyTarget {
    suspend fun availableBytes(): Long?
    suspend fun writeNewAndSync(write: suspend (OutputStream) -> Unit)
    suspend fun openReadBack(): InputStream
}

/** Byte verification only; not a durable queue commit, public publication or MOVE permit. */
data class ExportCopyReceipt(val sizeBytes: Long, val sha256: String)

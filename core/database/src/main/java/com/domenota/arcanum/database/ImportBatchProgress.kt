package com.domenota.arcanum.database

/** SQL projection, not an entity. No material names/URIs in progress notifications. */
data class ImportBatchProgress(
    val batchId: String,
    val mode: String,
    val runState: String,
    val totalCount: Int,
    val queuedCount: Int,
    val copyingCount: Int,
    val verifiedCount: Int,
    val committedCount: Int,
    val completedCount: Int,
    val retainedCount: Int,
    val failedCount: Int,
    val duplicateCount: Int,
    val knownSourceBytes: Long,
    val unknownSizeCount: Int,
    val publishedBytes: Long,
    val moveWaitingCount: Int = 0,
    val skippedCount: Int = 0
)

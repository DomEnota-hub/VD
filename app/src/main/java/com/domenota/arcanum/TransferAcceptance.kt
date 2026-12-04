package com.domenota.arcanum

/** Build capability only. Actual file operations still require the existing
 * authorization, explicit confirmation, platform grants, byte verification
 * and durable journal checks at the appropriate operation boundary.
 * Version names and codes are not permissions.
 */
internal object TransferAcceptance {
    val EXTERNAL_SOURCE_REMOVAL: Boolean get() = BuildConfig.CONFIRMED_FILE_OPERATIONS_ENABLED
    val PRIVATE_SOURCE_REMOVAL: Boolean get() = BuildConfig.CONFIRMED_FILE_OPERATIONS_ENABLED
    val PERMANENT_TRASH_PURGE: Boolean get() = BuildConfig.CONFIRMED_FILE_OPERATIONS_ENABLED
}

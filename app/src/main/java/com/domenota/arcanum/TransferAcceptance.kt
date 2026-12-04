package com.domenota.arcanum

/** Explicitly confirmed file operations are limited to the intended private
 * preview candidate. No automatic cleanup or deletion in development. */
internal object TransferAcceptance {
    private val privatePreview: Boolean get() =
        BuildConfig.VERSION_CODE == 5 && BuildConfig.VERSION_NAME.removeSuffix("-test") == "0.1.0-preview.4"
    val EXTERNAL_SOURCE_REMOVAL: Boolean get() = privatePreview
    val PRIVATE_SOURCE_REMOVAL: Boolean get() = privatePreview
    val PERMANENT_TRASH_PURGE: Boolean get() = privatePreview
}

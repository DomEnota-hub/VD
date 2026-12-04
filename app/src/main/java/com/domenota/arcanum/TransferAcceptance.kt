package com.domenota.arcanum

/** Explicitly confirmed file operations are limited to the intended private
 * preview candidate. No automatic cleanup or deletion in development. */
internal object TransferAcceptance {
    private val privatePreview: Boolean get() =
        isApprovedPrivatePreview(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)
    val EXTERNAL_SOURCE_REMOVAL: Boolean get() = privatePreview
    val PRIVATE_SOURCE_REMOVAL: Boolean get() = privatePreview
    val PERMANENT_TRASH_PURGE: Boolean get() = privatePreview
}

/** Exact private candidate allowlist; never infer permission from a higher version. */
internal fun isApprovedPrivatePreview(code: Int,name: String): Boolean =
    when(code) {
        5 -> name == "0.1.0-preview.4" || name == "0.1.0-preview.4-test"
        6 -> name == "0.1.0-preview.5" || name == "0.1.0-preview.5-test"
        else -> false
    }

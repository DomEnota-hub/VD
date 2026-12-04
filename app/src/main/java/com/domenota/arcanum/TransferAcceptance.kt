package com.domenota.arcanum

/** Only a later, documented critical Full + disposable-provider/device acceptance
 * may change these constants. UI defaults never enable physical source removal. */
internal object TransferAcceptance {
    // Real user MOVE is authorized for the next private phone preview only.
    // Never execute deletion in the development environment or enable purge.
    val EXTERNAL_SOURCE_REMOVAL: Boolean get() =
        BuildConfig.VERSION_CODE == 5 && BuildConfig.VERSION_NAME.removeSuffix("-test") == "0.1.0-preview.4"
    const val PRIVATE_SOURCE_REMOVAL = false
    const val PERMANENT_TRASH_PURGE = false
}

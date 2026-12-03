package com.domenota.arcanum

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

internal data class SecurityOptions(
    val lockDelayMillis: Long = 0L,
    val blockScreenshots: Boolean = true,
    val hideRecents: Boolean = true
)

/** Private, non-secret preferences. Unknown/malformed values keep the strict defaults. */
internal class SecurityOptionsStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("arcanum_security_options", Context.MODE_PRIVATE)

    fun read() = SecurityOptions(
        SecurityPolicy.normalizeTimeout(runCatching { preferences.getLong("lock_delay", 0L) }.getOrDefault(0L)),
        runCatching { preferences.getBoolean("block_screenshots", true) }.getOrDefault(true),
        runCatching { preferences.getBoolean("hide_recents", true) }.getOrDefault(true)
    )

    suspend fun write(options: SecurityOptions) = withContext(Dispatchers.IO) {
        require(options.lockDelayMillis in SecurityPolicy.timeouts)
        if (!preferences.edit().putLong("lock_delay", options.lockDelayMillis)
                .putBoolean("block_screenshots", options.blockScreenshots)
                .putBoolean("hide_recents", options.hideRecents).commit()) {
            throw IOException("Security preferences could not be saved")
        }
    }
}

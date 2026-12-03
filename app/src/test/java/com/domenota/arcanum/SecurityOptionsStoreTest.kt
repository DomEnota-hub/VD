package com.domenota.arcanum

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class SecurityOptionsStoreTest {
    private lateinit var context: Context
    @Before fun reset() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("arcanum_security_options", Context.MODE_PRIVATE).edit().clear().commit()
    }
    @Test fun strictDefaultsAndIndependentOptionsSurviveRecreation() = runBlocking<Unit> {
        val store = SecurityOptionsStore(context)
        assertEquals(SecurityOptions(), store.read())
        val next = SecurityOptions(300_000L, blockScreenshots = false, hideRecents = true)
        store.write(next)
        assertEquals(next, SecurityOptionsStore(context).read())
        val second = next.copy(blockScreenshots = true, hideRecents = false)
        store.write(second)
        assertEquals(second, SecurityOptionsStore(context).read())
    }
    @Test fun malformedOptionsKeepStrictDefaults() {
        context.getSharedPreferences("arcanum_security_options", Context.MODE_PRIVATE).edit()
            .putLong("lock_delay", -1L).putString("block_screenshots", "no")
            .putString("hide_recents", "no").commit()
        assertEquals(SecurityOptions(), SecurityOptionsStore(context).read())
    }
}

package com.domenota.arcanum

import android.view.WindowManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityTest {
    @Test fun russianCountsDoNotDependOnSystemLanguage() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val expected = mapOf(0 to "0 материалов", 1 to "1 материал", 2 to "2 материала",
            5 to "5 материалов", 11 to "11 материалов", 21 to "21 материал",
            22 to "22 материала", 111 to "111 материалов", 121 to "121 материал")
        expected.forEach { (count, text) ->
            assertEquals(text, activity.resources.getQuantityString(R.plurals.material_count, count, count))
        }
    }
    @Test fun launcherCreatesSecureWindowWithoutNetworkPermission() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        val info = activity.packageManager.getPackageInfo(activity.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        assertFalse(info.requestedPermissions.orEmpty().contains("android.permission.INTERNET"))
    }
}

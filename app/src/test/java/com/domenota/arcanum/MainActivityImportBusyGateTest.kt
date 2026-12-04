package com.domenota.arcanum

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], qualifiers = "ru-w411dp-h731dp")
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class MainActivityImportBusyGateTest : ImportGateActivityFixture() {
    @Test fun pendingShareNeverMountsCatalogDuringThePinCompletionBusyWindow() {
        check_pendingShareNeverMountsCatalogDuringThePinCompletionBusyWindow()
    }
}

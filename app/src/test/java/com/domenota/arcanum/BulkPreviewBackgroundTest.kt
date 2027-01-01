package com.domenota.arcanum

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.designsystem.ArcanumTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadows.ShadowSQLiteConnection

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w411dp-h731dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class BulkPreviewBackgroundTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun confirmedRunSurvivesLeavingSettingsAndActivityStop() = runBlocking<Unit> {
        val app = ApplicationProvider.getApplicationContext<ArcanumApplication>()
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE")
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().windowFocusChanged(true)
        val service = Robolectric.buildService(BulkPreviewService::class.java).create()
        val settings = mutableStateOf(true)
        val allowed = mutableStateOf(true)
        try {
            // An intentionally missing source verifies that the actual worker scans
            // and reports one failed item without requiring a hardware encoder.
            app.catalog.mediaDao().insert(MediaEntity("fixture", "VIDEO", "fixture.bin", "Тестовый файл",
                "fixture.mp4", "video/mp4", 123L, 1L, sha256 = "a".repeat(64), durationMs = 1_000L))
            activity.get().setContent {
                ArcanumTheme { if (settings.value) BulkPreviewOptions(app.catalog, { allowed.value }, true) }
            }
            val prepareAll = hasText("Подготовить все видеопревью") and isEnabled()
            compose.waitUntil(15_000) { compose.onAllNodes(prepareAll).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(prepareAll).performClick()
            compose.onNodeWithText("Подготовить").performClick()
            assertTrue(app.bulkPreviewRuntime.state.value.starting)
            val intent = requireNotNull(shadowOf(app).nextStartedService)
            compose.runOnIdle { settings.value = false }
            compose.onNodeWithText("Видеопревью").assertDoesNotExist()
            activity.pause().stop()
            allowed.value = false
            service.get().onStartCommand(intent, 0, 1)
            withTimeout(15_000) {
                while (app.bulkPreviewRuntime.state.value.progress?.errors != 1 || app.bulkPreviewRuntime.state.value.running) {
                    shadowOf(Looper.getMainLooper()).idle()
                    delay(10)
                }
            }
            assertEquals("Не удалось подготовить: 1", app.bulkPreviewRuntime.state.value.message)
            assertNull(app.bulkPreviewRuntime.issue { false })

            activity.start().resume().windowFocusChanged(true)
            compose.runOnIdle { allowed.value = true; settings.value = true }
            compose.onNodeWithText("Не удалось подготовить: 1").assertIsDisplayed()
        } finally {
            service.destroy()
            activity.close()
            app.catalog.close()
        }
    }

    @Test fun repeatSwipeAndTapAwayDismissThePreview() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().windowFocusChanged(true)
        var otherClicks = 0
        try {
            activity.get().setContent {
                ArcanumTheme {
                    var active by remember { mutableStateOf<String?>(null) }
                    Column(Modifier.fillMaxSize().stopVideoPreviewOnTap(active != null) { active = null }) {
                        Box(Modifier.width(200.dp).height(100.dp).testTag("preview_test_card")
                            .videoPreviewGesture(true) { active = toggledVideoPreview(active, "video") }) {
                            Text(if (active == "video") "Предпросмотр" else "Карточка видео")
                        }
                        TextButton(onClick = { otherClicks++ }) { Text("Другое действие") }
                    }
                }
            }
            val card = compose.onNodeWithTag("preview_test_card")
            val active = compose.onNodeWithText("Предпросмотр")
            card.performTouchInput { swipeLeft() }
            active.assertIsDisplayed()
            card.performTouchInput { swipeRight() }
            active.assertDoesNotExist()
            card.performTouchInput { swipeLeft() }
            active.assertIsDisplayed()
            compose.onNodeWithText("Другое действие").performTouchInput { click(center) }
            active.assertDoesNotExist()
            compose.runOnIdle { assertEquals(1, otherClicks) }
        } finally {
            activity.close()
        }
    }
}

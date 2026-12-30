package com.domenota.arcanum

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.WindowManager.LayoutParams.MATCH_PARENT
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.room.Room
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.LibraryScope
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.database.MediaTagEntity
import com.domenota.arcanum.database.TagEntity
import com.domenota.arcanum.designsystem.ArcanumTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w840dp-h378dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WindowGeometryRegressionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    // Reproduce the locale context keeping portrait resource geometry after the
    // Activity's actual window has moved to landscape.
    @Composable
    private fun StalePortraitResources(content: @Composable () -> Unit) {
        val stale = remember {
            Configuration(compose.activity.resources.configuration).apply {
                orientation = Configuration.ORIENTATION_PORTRAIT
                screenWidthDp = 378
                screenHeightDp = 840
            }
        }
        CompositionLocalProvider(LocalConfiguration provides stale) { content() }
    }

    @Test fun realTagEditorKeepsSaveReachableAndRetainsDraftAfterDiscardPrompt() {
        val catalog = Room.inMemoryDatabaseBuilder(compose.activity, CatalogDatabase::class.java).build()
        val item = fixture(catalog)
        var saved = false
        try {
            compose.setContent {
                ArcanumTheme {
                    StalePortraitResources {
                        MetadataEditor(item, catalog, { true }, onClose = {}, onSaved = { saved = true },
                            field = ViewerMetadataField.TAGS)
                    }
                }
            }
            waitForEnabled("Сохранить")
            compose.onNodeWithTag("assignment_search").performTextInput("Синтетический тег 1")
            val foundTag = hasText("Синтетический тег 1") and hasClickAction() and !hasSetTextAction()
            compose.waitUntil(15_000) { compose.onAllNodes(foundTag).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(foundTag).assertIsDisplayed().performTouchInput { click(center) }
            compose.onNodeWithText("Выбрано: 2").assertExists()
            assertNativeWindowFillsParent()
            assertTouchable("Сохранить")
            capture("1.1.16-tags-landscape.png")
            compose.onNodeWithText("Отмена").performTouchInput { click(center) }
            assertNativeWindowFillsParent()
            assertTouchable("Продолжить")
            assertTouchable("Не сохранять")
            capture("1.1.16-discard-landscape.png")
            compose.onNodeWithText("Продолжить").performTouchInput { click(center) }
            compose.onNodeWithText("Выбрано: 2").assertExists()
            waitForEnabled("Сохранить")
            compose.onNodeWithText("Сохранить").performTouchInput { click(center) }
            compose.waitUntil(15_000) { saved }
            assertEquals(setOf("tag0", "tag1"), runBlocking { catalog.organizationDao().tagIds(item.id).toSet() })
        } finally {
            catalog.close()
        }
    }

    @Test fun realFileInfoSeparatesPreviewAndRelationsWithStalePortraitResources() {
        val reads = java.util.concurrent.Executors.newSingleThreadExecutor()
        val writes = java.util.concurrent.Executors.newSingleThreadExecutor()
        val catalog = Room.inMemoryDatabaseBuilder(compose.activity, CatalogDatabase::class.java)
            .setQueryExecutor(reads)
            .setTransactionExecutor(writes)
            .build()
        val item = fixture(catalog)
        try {
            compose.setContent {
                ArcanumTheme {
                    StalePortraitResources {
                        LibraryBrowser(catalog, LibraryScope.ALL, { true }, Modifier.fillMaxSize())
                    }
                }
            }
            val actions = compose.activity.getString(R.string.photo_actions, item.title)
            compose.waitUntil(20_000) {
                compose.onAllNodesWithContentDescription(actions).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription(actions).assertIsDisplayed().performTouchInput { click(center) }
            compose.onNodeWithText("О файле").performScrollTo().assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.OnClick)
            compose.onNodeWithTag("protected_window_viewport", useUnmergedTree = true).assertExists()
            compose.waitUntil(20_000) {
                compose.onAllNodes(hasTestTag("file_info_media") or hasText("Не удалось загрузить сведения"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Не удалось загрузить сведения").assertDoesNotExist()
            val preview = compose.onNodeWithTag("file_info_media").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val details = compose.onNodeWithTag("file_info_landscape_details").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(preview.width > 160f && preview.right <= details.left && preview.height <= 161f)
            assertNativeWindowFillsParent()
            capture("1.1.16-file-info-landscape.png")
            compose.onNodeWithContentDescription("Назад").assertIsDisplayed().performTouchInput { click(center) }
            compose.onNodeWithTag("file_info_media").assertDoesNotExist()
        } finally {
            catalog.close()
            reads.shutdown()
            writes.shutdown()
        }
    }

    @Test fun nestedWindowTracksHostResizeAndUsesSideNavigationAndImeInsets() {
        lateinit var root: View
        lateinit var nested: View
        var after: HostViewport? = null
        var size by mutableStateOf(IntSize(840, 378))
        var confirmed = false
        compose.setContent {
            ArcanumTheme {
                root = LocalView.current.rootView
                // Only window geometry is synthetic. Robolectric does not
                // reliably relayout the Activity decor on display rotation
                // while a Dialog owns focus.
                CompositionLocalProvider(LocalHostViewport provides HostViewport(root, size)) {
                    Box(Modifier.fillMaxSize()) {
                        ProtectedFullscreenWindow(onDismissRequest = {}, immersive = true) {
                            ProtectedFullscreenWindow(onDismissRequest = {}) {
                                val childHost = currentHostViewport()
                                val view = LocalView.current
                                val draft = remember { mutableStateOf("") }
                                SideEffect { after = childHost; nested = view }
                                DialogViewport(
                                    header = { Text("Проверка окна") },
                                    body = {
                                        OutlinedTextField(draft.value, { draft.value = it }, Modifier.testTag("nested_draft"))
                                    },
                                    footer = { PrimaryAction(onClick = { confirmed = draft.value == "Черновик" }) { Text("Подтвердить") } },
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("nested_draft").performTextInput("Черновик")
        compose.runOnIdle {
            assertSame(root, after?.root)
            assertEquals(IntSize(840, 378), after?.size)
            size = IntSize(378, 840)
        }
        compose.runOnIdle { assertEquals(IntSize(378, 840), after?.size) }
        compose.onNodeWithTag("nested_draft").assertTextContains("Черновик")
        compose.runOnIdle { size = IntSize(840, 378) }
        compose.runOnIdle { assertEquals(IntSize(840, 378), after?.size) }
        compose.runOnIdle {
            val nav = WindowInsetsCompat.Type.navigationBars()
            val ime = WindowInsetsCompat.Type.ime()
            val side = Insets.of(0, 0, 86, 0)
            val insets = WindowInsetsCompat.Builder().setInsets(nav, side)
                .setInsetsIgnoringVisibility(nav, side).setVisible(nav, true)
                .setInsets(ime, Insets.of(0, 0, 0, 130)).setVisible(ime, true).build()
            ViewCompat.dispatchApplyWindowInsets(nested, insets)
        }
        val button = assertTouchable("Подтвердить")
        compose.runOnIdle {
            assertTrue(button.right <= nested.rootView.width - 86f)
            assertTrue(button.bottom <= nested.rootView.height - 130f)
        }
        compose.onNodeWithText("Подтвердить").performTouchInput { click(center) }
        compose.runOnIdle { assertTrue(confirmed) }
    }

    private fun fixture(catalog: CatalogDatabase): MediaEntity = runBlocking {
        val item = MediaEntity("sample", "VIDEO", "sample.bin", "Тестовое видео", "sample.mp4", "video/mp4", 10, 1)
        catalog.mediaDao().insert(item)
        repeat(4) { catalog.organizationDao().insertTag(TagEntity("tag$it", "Синтетический тег $it", "синтетический тег $it")) }
        catalog.organizationDao().addTag(MediaTagEntity(item.id, "tag0"))
        item
    }

    private fun waitForEnabled(label: String) {
        compose.waitUntil(20_000) { compose.onAllNodes(hasText(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun assertNativeWindowFillsParent() {
        compose.runOnIdle {
            val window = requireNotNull(ShadowDialog.getLatestDialog().window)
            assertEquals(MATCH_PARENT, window.attributes.width)
            assertEquals(MATCH_PARENT, window.attributes.height)
            assertTrue(window.decorView.width > window.decorView.height)
        }
    }

    private fun assertTouchable(label: String): Rect {
        val action = compose.onNodeWithText(label).assertIsDisplayed().assertIsEnabled().fetchSemanticsNode().boundsInRoot
        assertTrue(action.width >= 40f && action.height >= 40f)
        compose.runOnIdle {
            val decor = requireNotNull(ShadowDialog.getLatestDialog().window).decorView
            assertTrue(action.left >= 0 && action.top >= 0 && action.right <= decor.width && action.bottom <= decor.height)
        }
        return action
    }

    private fun capture(name: String) {
        val dir = System.getenv("ARCANUM_QA_SCREENSHOTS")?.let(::File) ?: return
        compose.runOnIdle {
            val view = requireNotNull(ShadowDialog.getLatestDialog().window).decorView
            check(dir.isDirectory || dir.mkdirs())
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                File(dir, name).outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
        }
    }
}

package com.domenota.arcanum

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.room.Room
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.database.MediaPersonEntity
import com.domenota.arcanum.database.PersonEntity
import com.domenota.arcanum.designsystem.ArcanumTheme
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w840dp-h378dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RelatedLandscapeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun fileInfoPortraitOpensPersonAndLeavesAReachableScrollableGrid() {
        val reads = Executors.newSingleThreadExecutor()
        val writes = Executors.newSingleThreadExecutor()
        val catalog = Room.inMemoryDatabaseBuilder(compose.activity, CatalogDatabase::class.java)
            .setQueryExecutor(reads).setTransactionExecutor(writes).build()
        try {
            val items = fixture(catalog)
            val first = items.last()
            val size = mutableStateOf(IntSize(840, 378))
            lateinit var host: View
            compose.setContent {
                ArcanumTheme {
                    host = LocalView.current
                    CompositionLocalProvider(LocalHostViewport provides HostViewport(host.rootView, size.value)) {
                        ArcanumRoot(catalog, libraryAuthorized = { true })
                    }
                }
            }
            val photoCard = hasTestTag("library_item_${first.id}")
            waitFor(photoCard)
            compose.onNode(photoCard).assertIsDisplayed().performTouchInput { click(center) }
            val more = hasContentDescription("Ещё")
            waitFor(more)
            compose.onNode(more).assertIsDisplayed().performTouchInput { click(center) }
            compose.onNodeWithText("Сведения").performScrollTo().assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.OnClick)
            val person = hasTestTag("file_relation_PERSON_person")
            val portrait = hasTestTag("person_portrait_person")
            waitFor(person)
            val personRow = compose.onNode(person)
            personRow.performScrollTo()
            waitFor(portrait, unmerged = true)
            val iconBounds = bounds(compose.onNode(portrait, useUnmergedTree = true))
            val rowBounds = bounds(personRow)
            assertTrue(iconBounds.width in 26f..30f && iconBounds.height in 26f..30f)
            assertTrue(iconBounds.left >= rowBounds.left && iconBounds.right <= rowBounds.right)
            compose.onNodeWithTag("file_relation_PERSON_no-avatar").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("person_portrait_fallback_no-avatar", useUnmergedTree = true).assertIsDisplayed()
            personRow.performScrollTo()
            capture("arcanum-file-people-landscape.png", dialog = true)
            personRow.performTouchInput { click(center) }

            waitFor(hasText("15 материалов", substring = true))
            compose.runOnIdle {
                val systemBars = WindowInsetsCompat.Type.systemBars()
                val insets = Insets.of(0, 24, 48, 0)
                ViewCompat.dispatchApplyWindowInsets(host, WindowInsetsCompat.Builder()
                    .setInsets(systemBars, insets).setInsetsIgnoringVisibility(systemBars, insets)
                    .setVisible(systemBars, true).build())
            }
            val grid = compose.onNodeWithTag("library_grid")
            waitFor(hasTestTag("library_grid"))
            val gridBounds = bounds(grid)
            assertTrue("Landscape grid: $gridBounds", gridBounds.height >= 175f)
            assertTrue("Grid must stop before the side navigation bar: $gridBounds", gridBounds.right <= 792f)
            assertTrue("Grid must fit inside the viewport: $gridBounds", gridBounds.top >= 24f && gridBounds.bottom <= 378f)
            val firstCard = bounds(compose.onNodeWithTag("library_item_${first.id}"))
            assertTrue("First card: $firstCard", firstCard.height >= 120f)
            listOf("Изменить", "Поиск", "Выбрать материалы", "Источники · 0", "Автотеги · 0").forEach { action ->
                val control = hasContentDescription(action) and isEnabled()
                waitFor(control)
                val actionBounds = bounds(compose.onNode(control))
                assertTrue("$action: $actionBounds", actionBounds.width >= 40f && actionBounds.height >= 40f &&
                    actionBounds.left >= 0f && actionBounds.right <= 792f && actionBounds.bottom <= gridBounds.top)
            }
            capture("arcanum-person-landscape.png")
            grid.performScrollToIndex(14)
            compose.onNodeWithTag("library_item_${items.first().id}").assertIsDisplayed()

            compose.onNodeWithText("Все связи").performTouchInput { click(center) }
            compose.onNodeWithText("Прямые связи").performTouchInput { click(center) }
            compose.onNodeWithContentDescription("Источники · 0").performTouchInput { click(center) }
            compose.onNodeWithText("Добавить").assertIsDisplayed().performTouchInput { click(center) }
            compose.onNodeWithText("Название").performTextInput("Черновик")
            compose.runOnIdle { size.value = IntSize(378, 840) }
            compose.onNodeWithText("Добавить источник").assertIsDisplayed()
            compose.onNodeWithText("Название").assertTextContains("Черновик")
            compose.runOnIdle { size.value = IntSize(840, 378) }
            compose.onNodeWithText("Название").assertTextContains("Черновик")
            compose.onNodeWithText("Отмена").performTouchInput { click(center) }
            compose.onNodeWithText("Закрыть").performTouchInput { click(center) }
            compose.onNodeWithText("Прямые связи").assertIsDisplayed()
            compose.onNodeWithText("Коллекции").performTouchInput { click(center) }
            waitFor(hasText("Нет связанных коллекций"))
            compose.onNodeWithText("Материалы").performTouchInput { click(center) }
            compose.onNodeWithText("Прямые связи").assertIsDisplayed()
        } finally {
            catalog.close()
            reads.shutdown()
            writes.shutdown()
        }
    }

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.assertIsDisplayed().fetchSemanticsNode().boundsInRoot

    private fun waitFor(matcher: SemanticsMatcher, unmerged: Boolean = false) {
        compose.waitUntil(20_000) {
            compose.onAllNodes(matcher, useUnmergedTree = unmerged).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun capture(name: String, dialog: Boolean = false) {
        val dir = System.getenv("ARCANUM_QA_SCREENSHOTS")?.let(::File) ?: return
        compose.runOnIdle {
            val view = if (dialog) requireNotNull(ShadowDialog.getLatestDialog().window).decorView
                else compose.activity.window.decorView
            check(dir.isDirectory || dir.mkdirs())
            val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(image))
                File(dir, name).outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                image.recycle()
            }
        }
    }

    private fun fixture(catalog: CatalogDatabase): List<MediaEntity> = runBlocking {
        val activity = compose.activity
        val portrait = fixtureImage(9)
        val portraitName = try { PersonPortraitStore(activity) { true }.create(portrait) }
            finally { portrait.recycle() }
        val dao = catalog.relationsDao()
        dao.savePerson(PersonEntity("person", "Тестовый персонаж", "тестовый персонаж", portraitStorageName = portraitName),
            listOf("Псевдоним"), emptyList()) { true }
        dao.savePerson(PersonEntity("no-avatar", "Актёр без аватара", "актёр без аватара"), emptyList(), emptyList()) { true }
        val store = PrivateFileStore(activity)
        List(15) { index ->
            val id = UUID.randomUUID().toString()
            val name = "$id.bin"
            val file = store.fileByStorageName(name)
            val image = fixtureImage(index)
            try {
                file.parentFile?.mkdirs()
                file.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally {
                image.recycle()
            }
            MediaEntity(id, "IMAGE", name, "Тестовое фото ${index + 1}", "fixture.jpg", "image/jpeg", file.length(), index.toLong())
                .also { item ->
                    catalog.mediaDao().insert(item)
                    dao.addPerson(MediaPersonEntity(item.id, "person"))
                    if (index == 14) dao.addPerson(MediaPersonEntity(item.id, "no-avatar"))
                }
        }
    }

    private fun fixtureImage(index: Int): Bitmap {
        val image = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.drawColor(Color.HSVToColor(floatArrayOf(index * 23f, .55f, .65f)))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(249, 218, 183) }
        canvas.drawCircle(80f, 80f, 48f, paint)
        paint.color = Color.rgb(43, 43, 43)
        paint.textSize = 42f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText((index + 1).toString(), 80f, 95f, paint)
        return image
    }
}

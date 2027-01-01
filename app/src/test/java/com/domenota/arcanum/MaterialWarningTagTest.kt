package com.domenota.arcanum

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import com.domenota.arcanum.database.*
import com.domenota.arcanum.designsystem.ArcanumTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w840dp-h378dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MaterialWarningTagTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun landscapeBadgeOpensBothActualWarningsWithoutOpeningTheVideo() = withCatalog { catalog ->
        runBlocking {
            val organization = catalog.organizationDao()
            organization.insertTag(TagEntity("first", "Первое предупреждение", "первое предупреждение", warning = true))
            organization.insertTag(TagEntity("second", "Второе предупреждение", "второе предупреждение", warning = true))
            organization.insertTag(TagEntity("normal", "Обычный тег", "обычный тег"))
            catalog.mediaDao().insert(MediaEntity("entry", "VIDEO", "entry.bin", "Тестовая серия", "entry.mp4", "video/mp4", 1, 1))
            listOf("first", "second", "normal").forEach { organization.addTag(MediaTagEntity("entry", it)) }
        }
        compose.setContent {
            ArcanumTheme { LibraryBrowser(catalog, LibraryScope.ALL, { true }, Modifier.fillMaxSize()) }
        }
        val badge = hasContentDescription("Красные теги материала")
        await(badge)
        compose.onNode(badge).assertIsDisplayed().performClick()
        assertTrue(compose.onNodeWithTag("material_warning_panel").fetchSemanticsNode().boundsInRoot.width < 325)
        compose.onNodeWithText("Первое предупреждение").assertIsDisplayed()
        compose.onNodeWithText("Второе предупреждение").assertIsDisplayed()
        compose.onNodeWithText("Обычный тег").assertDoesNotExist()
        compose.onNodeWithTag("viewer_viewport").assertDoesNotExist()
        compose.onNodeWithContentDescription("Закрыть").performClick()
        runBlocking {
            catalog.organizationDao().removeTag("entry", "first")
        }
        compose.onNode(badge).assertIsDisplayed().performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Первое предупреждение").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Второе предупреждение").assertIsDisplayed()
        compose.onNodeWithContentDescription("Закрыть").performClick()
        runBlocking {
            catalog.relationsDao().saveTag("second", "Второе предупреждение", emptyList(), emptyList(), warning = false) { true }
        }
        compose.waitUntil(15_000) { compose.onAllNodes(badge).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("library_item_entry").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w411dp-h731dp-port-mdpi")
    fun portraitCatalogCreatesAndEditsTheWarningFlag() = withCatalog { catalog ->
        compose.setContent {
            ArcanumTheme { CatalogDirectoryScreen(catalog, "TAG", { true }, Modifier.fillMaxSize()) }
        }
        compose.onNodeWithContentDescription("Создать").performClick()
        compose.onNodeWithText("Название").performTextInput("Тестовый красный тег")
        setKind("Красный")
        compose.onNodeWithText("Сохранить").assertIsDisplayed().performClick()
        val tag = "Тестовый красный тег"
        await(hasText(tag))
        val id = runBlocking { catalog.relationsDao().tagDirectory(catalogKey(tag), 1, 0).first().single().id }
        assertTrue(runBlocking { requireNotNull(catalog.relationsDao().tag(id)).warning })

        compose.onNodeWithText(tag).performClick()
        compose.onNodeWithContentDescription("Изменить").performClick()
        setKind("Обычный")
        compose.onNodeWithText("Сохранить").performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Изменить тег").fetchSemanticsNodes().isEmpty() }
        assertFalse(runBlocking { requireNotNull(catalog.relationsDao().tag(id)).warning })
    }

    @Test
    @Config(qualifiers = "ru-w411dp-h731dp-port-mdpi")
    fun compactSingleWarningAndOutlinedTagsThroughVideoAndDrawer() = withCatalog { catalog ->
        val title = "Тестовая серия"
        val red = "К"
        val normal = "Обычный тег"
        runBlocking {
            val dao = catalog.organizationDao()
            dao.insertTag(TagEntity("red", red, catalogKey(red), warning = true))
            dao.insertTag(TagEntity("normal", normal, catalogKey(normal)))
            dao.insertTag(TagEntity("extra", "Красный кандидат", "красный кандидат", warning = true))
            catalog.mediaDao().insert(MediaEntity("entry", "VIDEO", "entry.bin", title, "entry.mp4", "video/mp4", 1, 1))
            dao.addTag(MediaTagEntity("entry", "red"))
            dao.addTag(MediaTagEntity("entry", "normal"))
        }
        compose.setContent { ArcanumTheme { ArcanumRoot(catalog, libraryAuthorized = { true }) } }
        val badge = hasContentDescription("Красные теги материала")
        await(badge)
        compose.onNode(badge).performClick()
        val panel = compose.onNodeWithTag("material_warning_panel").fetchSemanticsNode().boundsInRoot
        assertTrue("A single warning should wrap its content", panel.width < 250 && panel.height < 120)
        compose.onNodeWithText(red).assertIsDisplayed()
        compose.onNodeWithContentDescription("Закрыть").assertIsDisplayed().performClick()

        val actions = hasContentDescription(compose.activity.getString(R.string.photo_actions, title))
        compose.onNode(actions).performClick()
        compose.onNode(hasText("Теги") and hasAnyAncestor(hasTestTag("material_actions")))
            .performScrollTo().performClick()
        await(hasTestTag("warning_tag_" + red))
        compose.onNodeWithTag("warning_tag_" + red).assertIsDisplayed()
        compose.onNode(hasText(red) and isSelected()).assertIsDisplayed()
        compose.onNodeWithText(normal).assertIsDisplayed()
        compose.onNodeWithTag("warning_tag_" + normal).assertDoesNotExist()
        await(hasTestTag("warning_tag_extra"))
        compose.onNodeWithTag("warning_tag_extra").assertIsDisplayed()
        compose.onNodeWithText("Отмена").performClick()

        compose.onNode(actions).performClick()
        compose.onNodeWithText("О файле").performScrollTo().performClick()
        await(hasTestTag("warning_tag_red"))
        compose.onNodeWithTag("warning_tag_red").assertIsDisplayed()
        compose.onNodeWithTag("file_relation_TAG_normal").assertIsDisplayed()
        compose.onNodeWithTag("warning_tag_normal").assertDoesNotExist()
        compose.onNodeWithContentDescription("Назад").performClick()

        compose.onNodeWithContentDescription("Открыть меню").performClick()
        compose.onNode(hasText("Теги") and hasClickAction() and hasAnyAncestor(hasScrollAction())).performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        await(hasTestTag("warning_tag_red"))
        compose.onNodeWithTag("warning_tag_red").assertIsDisplayed()
        compose.onNodeWithText(normal).assertIsDisplayed()
        compose.onNodeWithTag("warning_tag_normal").assertDoesNotExist()
        assertEquals(setOf("red", "normal"), runBlocking { catalog.organizationDao().tagIds("entry").toSet() })
    }

    @Test fun longWarningListScrollsWithoutHidingClose() {
        val labels = (1..30).map { index -> "Предупреждение $index: " + "длинное описание ".repeat(4) }
        compose.setContent {
            ArcanumTheme {
                MaterialWarningDialog(labels.mapIndexed { index, label ->
                    MaterialWarningTag("entry", "warning-$index", label)
                }, onDismiss = {})
            }
        }
        val close = compose.onNodeWithContentDescription("Закрыть")
        close.assertIsDisplayed()
        val names = compose.onNodeWithTag("material_warning_names")
        names.performTouchInput { repeat(8) { swipeUp() } }
        compose.onNodeWithText(labels.last()).performScrollTo().assertIsDisplayed()
        close.assertIsDisplayed()
    }

    private fun setKind(value: String) {
        val choice = hasText("Тип тега") and isEnabled() and hasClickAction()
        await(choice)
        compose.onNode(choice).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.onNode(hasText(value) and hasClickAction()).performClick()
    }

    private fun await(matcher: SemanticsMatcher) = compose.waitUntil(15_000) {
        compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }

    private fun withCatalog(block: (CatalogDatabase) -> Unit) {
        val reads = Executors.newSingleThreadExecutor()
        val writes = Executors.newSingleThreadExecutor()
        val catalog = Room.inMemoryDatabaseBuilder(compose.activity, CatalogDatabase::class.java)
            .setQueryExecutor(reads).setTransactionExecutor(writes).build()
        try {
            block(catalog)
        } finally {
            catalog.close()
            reads.shutdown()
            writes.shutdown()
        }
    }
}

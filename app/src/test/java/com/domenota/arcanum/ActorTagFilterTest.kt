package com.domenota.arcanum

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import com.domenota.arcanum.database.*
import com.domenota.arcanum.designsystem.ArcanumTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
class ActorTagFilterTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun actorCountsExcludeTrashOtherPeopleAndWrongTypeAndRefreshAfterChanges() = withCatalog { catalog ->
        runBlocking {
            val dao = catalog.mediaDao()
            val facets = dao.observeActorTagCounts(actorTagCounts("actor", "ALL", LibraryKind.VIDEO))
            assertEquals(mapOf("red" to 2, "blue" to 2), facets.first().associate { it.id to it.count })
            assertEquals(mapOf("red" to 1, "blue" to 2), dao.observeActorTagCounts(actorTagCounts("actor", "DERIVED", LibraryKind.VIDEO))
                .first().associate { it.id to it.count })
            assertEquals(mapOf("image" to 1), dao.observeActorTagCounts(actorTagCounts("actor", "ALL", LibraryKind.IMAGE))
                .first().associate { it.id to it.count })

            val query = LibraryQuery(personId = "actor", kind = LibraryKind.VIDEO, actorTags = setOf("red", "blue"),
                includeTags = setOf("blue"), tagMatch = MatchMode.ANY)
            assertEquals(listOf("both"), dao.libraryRows(query.build()).map { it.id })
            assertEquals(setOf("both", "derived"), dao.libraryRows(query.copy(actorTagMatch = MatchMode.ANY).build()).map { it.id }.toSet())
            catalog.organizationDao().removeTag("second", "red")
            assertEquals(mapOf("blue" to 2, "red" to 1), facets.first().associate { it.id to it.count })
            assertEquals(listOf("both"), dao.libraryRows(query.build()).map { it.id })
        }
    }

    @Test fun realLandscapePathChoosesTwoTagsResetsAndIsolatesTheOtherActor() = withCatalog { catalog ->
        openActor(catalog, "Первый актёр")
        compose.onNodeWithContentDescription("Тип материалов").performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.import_videos)).performClick()
        openTags()
        compose.onNodeWithTag("actor_tag_red").assertIsDisplayed().assertTextContains("2 материала").performClick()
        compose.onNodeWithTag("actor_tag_blue").assertIsDisplayed().assertTextContains("2 материала").performClick()
        compose.onNodeWithTag("actor_tag_image").assertDoesNotExist()
        compose.onNodeWithText("Применить").assertIsDisplayed().performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("library_item_both").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodes(hasTestTag("library_item_second") or hasTestTag("library_item_derived"))
                    .fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithContentDescription("Теги актёра, выбрано: 2").assertIsDisplayed()
        compose.onNodeWithTag("library_item_second").assertDoesNotExist()
        compose.onNodeWithTag("library_item_derived").assertDoesNotExist()
        compose.onNodeWithTag("library_item_other").assertDoesNotExist()
        compose.onNodeWithTag("library_item_both").performClick()
        await(hasTestTag("viewer_viewport"))
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        await(hasContentDescription("Теги актёра, выбрано: 2"))
        compose.onNodeWithContentDescription("Теги актёра, выбрано: 2").performClick()
        compose.onNodeWithText("Сбросить").performClick()
        compose.onNodeWithText("Применить").performClick()
        await(hasTestTag("library_item_second"))
        compose.onNodeWithTag("library_item_derived").assertIsDisplayed()

        compose.onNodeWithContentDescription("Назад").performClick()
        await(hasText("Второй актёр"))
        compose.onNodeWithText("Второй актёр").performClick()
        openTags()
        compose.onNodeWithTag("actor_tag_red").assertIsDisplayed().assertTextContains("1 материал")
        compose.onNodeWithTag("actor_tag_blue").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ru-w411dp-h731dp-port-mdpi")
    fun portraitOpensTheFilterAndCancelsWithoutChangingResults() = withCatalog { catalog ->
        openActor(catalog, "Первый актёр")
        openTags()
        compose.onNodeWithTag("actor_tag_red").assertIsDisplayed().performClick()
        compose.onNodeWithText("Отмена").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Теги актёра").assertIsDisplayed()
        await(hasTestTag("library_item_derived"))
    }

    private fun openActor(catalog: CatalogDatabase, actor: String) {
        compose.setContent { ArcanumTheme { ArcanumRoot(catalog, libraryAuthorized = { true }) } }
        compose.onNodeWithContentDescription("Открыть меню").performClick()
        compose.onNode(hasText("Люди") and hasClickAction()).performScrollTo().assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        await(hasText(actor))
        compose.onNodeWithText(actor).performClick()
        await(hasContentDescription("Теги актёра"))
    }

    private fun openTags() {
        compose.onNodeWithContentDescription("Теги актёра").assertIsDisplayed().performClick()
        await(hasTestTag("actor_tag_red"))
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
            fixture(catalog)
            block(catalog)
        } finally {
            catalog.close()
            reads.shutdown()
            writes.shutdown()
        }
    }

    private fun fixture(catalog: CatalogDatabase) = runBlocking {
        val relations = catalog.relationsDao()
        relations.savePerson(PersonEntity("actor", "Первый актёр", "первый актёр"), emptyList(), emptyList()) { true }
        relations.savePerson(PersonEntity("other-actor", "Второй актёр", "второй актёр"), emptyList(), emptyList()) { true }
        val tags = catalog.organizationDao()
        for ((id, title) in listOf("red" to "Первый тег", "blue" to "Второй тег", "image" to "Тег фото", "trash" to "Тег корзины")) {
            tags.insertTag(TagEntity(id, title, catalogKey(title)))
        }
        suspend fun media(id: String, actor: String?, tagIds: List<String>, kind: String = "VIDEO", trash: Long? = null) {
            val mime = if (kind == "IMAGE") "image/jpeg" else "video/mp4"
            catalog.mediaDao().insert(MediaEntity(id, kind, "$id.bin", "Материал $id", id, mime, 1L, 10L,
                durationMs = 10_000L.takeIf { kind == "VIDEO" }, trashedAt = trash))
            if (actor != null) relations.addPerson(MediaPersonEntity(id, actor))
            tagIds.forEach { tags.addTag(MediaTagEntity(id, it)) }
        }
        media("both", "actor", listOf("red", "blue"))
        media("second", "actor", listOf("red"))
        media("derived", null, emptyList())
        media("other", "other-actor", listOf("red"))
        media("image", "actor", listOf("image"), kind = "IMAGE")
        media("trash", "actor", listOf("red", "trash"), trash = 20L)
        val annotations = catalog.annotationDao()
        for ((marker, media) in listOf("marker-a" to "both", "marker-b" to "derived")) {
            annotations.saveMarker(VideoMarkerEntity(marker, media, "Метка $marker", 100L)) { true }
            annotations.addMarkerPerson(MarkerPersonEntity(marker, "actor"))
        }
        annotations.addMarkerTag(MarkerTagEntity("marker-a", "red"))
        annotations.addMarkerTag(MarkerTagEntity("marker-b", "blue"))
    }
}

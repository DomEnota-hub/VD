package com.domenota.arcanum

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import com.domenota.arcanum.database.*
import com.domenota.arcanum.designsystem.ArcanumTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w840dp-h378dp-land-mdpi")
class VideoPointMarkersTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun addRenameSeekAndRemovePointsWithoutChangingLegacyLinksOrTheOtherVideo() {
        val context = compose.activity
        val name = "markers-" + UUID.randomUUID()
        val catalog = Room.databaseBuilder(context, CatalogDatabase::class.java, name).build()
        val video = MediaEntity("video", "VIDEO", "video.bin", "Видео", "video.mp4", "video/mp4", 1, 1,
            durationMs = 4_000_000L)
        val other = video.copy(id = "other", storageName = "other.bin")
        var active by mutableStateOf(video)
        var opened by mutableStateOf(false)
        var playbackTime by mutableLongStateOf(15_275)
        var sought = -1L
        try {
            runBlocking {
                catalog.mediaDao().insert(video)
                catalog.mediaDao().insert(other)
                catalog.organizationDao().insertTag(TagEntity("legacy-tag", "Красный", "красный", warning = true))
                catalog.annotationDao().saveMarker(VideoMarkerEntity("legacy", video.id, "Старый фрагмент", 9_000, 10_000)) { true }
                catalog.annotationDao().addMarkerTag(MarkerTagEntity("legacy", "legacy-tag"))
            }
            compose.setContent {
                ArcanumTheme {
                    val markers by key(active.id) {
                        remember(active.id) { catalog.annotationDao().markers(active.id) }.collectAsState(emptyList())
                    }
                    Box(Modifier.fillMaxSize()) {
                        if (opened) VideoMarkerPanel(active, markers, catalog, playbackTime, { playbackTime },
                            { true }, onSeek = { sought = it }, onClose = { opened = false })
                        else VideoMarkerButton(markers.size, onClick = { opened = true })
                    }
                }
            }
            compose.onNodeWithContentDescription("Временные метки").assertIsDisplayed().performClick()
            fun add() = compose.onNode(hasText("Добавить метку", substring = true)).assertIsDisplayed().performClick()
            add()
            val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
            val save = compose.onNodeWithText("Сохранить").fetchSemanticsNode().boundsInRoot
            assertTrue(save.top - field.bottom >= 8f)
            compose.onNodeWithText("Сохранить").performClick()
            await(hasTestTag("video_marker_seek_15275"))
            compose.runOnIdle { playbackTime = 3_661_234L }
            add()
            compose.onNodeWithText("Название по желанию").performTextInput("Концовка")
            compose.onNodeWithText("Сохранить").performClick()
            await(hasTestTag("video_marker_seek_3661234"))
            compose.onNodeWithText("1:01:01").assertIsDisplayed()
            compose.onNodeWithTag("video_marker_seek_15275").performClick()
            compose.runOnIdle { assertEquals(15_275L, sought) }

            compose.onAllNodesWithContentDescription("Действия метки")[1].performClick()
            compose.onNodeWithText("Изменить метку").performClick()
            compose.onNodeWithText("Название по желанию").performTextInput("Начало")
            compose.onNodeWithText("Сохранить").performClick()
            await(hasText("Начало") and hasTestTag("video_marker_seek_15275"))
            compose.onAllNodesWithContentDescription("Действия метки")[2].performClick()
            compose.onNodeWithText("Удалить метку").performClick()
            compose.onNodeWithText("Удалить").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithTag("video_marker_seek_3661234").fetchSemanticsNodes().isEmpty()
            }
            compose.runOnIdle { active = other }
            await(hasText("Меток пока нет"))
            compose.onNodeWithText("Начало").assertDoesNotExist()
            compose.runOnIdle { active = video }
            await(hasText("Начало") and hasTestTag("video_marker_seek_15275"))
            compose.runOnIdle { opened = false }
        } finally {
            catalog.close()
        }
        try {
            val reopened = Room.databaseBuilder(context, CatalogDatabase::class.java, name).build()
            try {
                runBlocking {
                    val rows = reopened.annotationDao().markers(video.id).first()
                    assertEquals(listOf(9_000L, 15_275L), rows.map { it.startMs })
                    assertEquals(listOf(10_000L, null), rows.map { it.endMs })
                    assertEquals("Начало", rows.last().name)
                    assertEquals(listOf("legacy-tag"), reopened.annotationDao().markerTagIds("legacy"))
                    assertTrue(reopened.annotationDao().markers(other.id).first().isEmpty())
                }
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun await(matcher: SemanticsMatcher) = compose.waitUntil(10_000) {
        compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }
}

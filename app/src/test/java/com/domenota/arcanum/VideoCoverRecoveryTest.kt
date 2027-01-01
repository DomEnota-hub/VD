package com.domenota.arcanum

import androidx.activity.ComponentActivity
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import com.domenota.arcanum.database.*
import com.domenota.arcanum.designsystem.ArcanumTheme
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w411dp-h731dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VideoCoverRecoveryTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun timedOutNativeCallReturnsControlBeforeWorkerCanFinish() = runBlocking<Unit> {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        try {
            val decode = async {
                VideoCoverDecode.load(timeoutMs = 500) {
                    entered.countDown()
                    check(release.await(3, TimeUnit.SECONDS))
                    null
                }
            }
            assertTrue(withContext(Dispatchers.IO) { entered.await(2, TimeUnit.SECONDS) })
            assertNull(withTimeout(1_500) { decode.await() })
            assertEquals(1L, release.count)
            assertEquals(listOf(99L,49L,24L), coverRetryPositions(999L,100L))
            assertEquals(listOf(0L), coverRetryPositions(0L,0L))
        } finally {
            release.countDown()
        }
    }

    @Test fun failedVideoUsesAnOwnedPhotoAndReopensWithTheSavedCover() {
        val context = compose.activity
        val videoId = UUID.randomUUID().toString()
        val photoId = UUID.randomUUID().toString()
        val store = PrivateFileStore(context)
        val video = store.fileByStorageName("$videoId.bin")
        val photo = store.fileByStorageName("$photoId.bin")
        val bytes = "intentionally not decodable".encodeToByteArray()
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val db = Room.inMemoryDatabaseBuilder(context, CatalogDatabase::class.java).build()
        try {
            video.parentFile?.mkdirs()
            video.writeBytes(bytes)
            val image = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
            image.eraseColor(Color.GREEN)
            photo.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            image.recycle()
            val title = "Тестовое видео"
            runBlocking {
                db.mediaDao().insert(MediaEntity(videoId, "VIDEO", video.name, title, "fixture.mp4",
                    "video/mp4", video.length(), 10, sha256 = sha, durationMs = 37_000))
                db.mediaDao().insert(MediaEntity(photoId, "IMAGE", photo.name, "Фото для проверки", "fixture.png",
                    "image/png", photo.length(), 11))
            }
            compose.setContent {
                ArcanumTheme { LibraryBrowser(db, LibraryScope.ALL, { true }, Modifier.fillMaxSize()) }
            }
            val actions = hasContentDescription(context.getString(R.string.photo_actions, title))
            fun openCoverEditor() {
                compose.waitUntil(15_000) { compose.onAllNodes(actions).fetchSemanticsNodes().isNotEmpty() }
                compose.onNode(actions).performClick()
                compose.onNodeWithText("Изменить миниатюру").performScrollTo().performClick()
            }
            fun awaitFailure() {
                compose.waitUntil(15_000) {
                    compose.onAllNodesWithText("Кадр недоступен. Прежняя миниатюра сохранена.").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag("video_cover_loading").assertDoesNotExist()
                compose.onNodeWithText("Сохранить").assertIsNotEnabled()
            }
            openCoverEditor()
            awaitFailure()
            compose.onNodeWithText("Повторить").performClick()
            awaitFailure()
            compose.onNodeWithText("Выбрать фото").performClick()
            val photoChoice = hasText("Фото для проверки") and !hasTestTag("library_item_$photoId")
            compose.waitUntil(15_000) { compose.onAllNodes(photoChoice).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(photoChoice).performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodes(hasText("Сохранить") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Сохранить").performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText("Миниатюра видео").fetchSemanticsNodes().isEmpty()
            }

            val saved = runBlocking { requireNotNull(db.mediaDao().find(videoId)) }
            assertTrue(saved.coverRevision > 0)
            assertNull(saved.coverTimeMs)
            assertArrayEquals(bytes, video.readBytes())
            val newReader = PrivatePhotos(context) { true }
            val persisted = runBlocking { newReader.thumbnail(saved, 320) }
            assertTrue(Color.green(persisted.getPixel(60, 40)) > 200)
            newReader.clearMemory()
            openCoverEditor()
            compose.waitUntil(15_000) {
                compose.onAllNodes(hasText("Сохранить") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Кадр недоступен. Прежняя миниатюра сохранена.").assertDoesNotExist()
        } finally {
            db.close()
            photo.delete()
            video.delete()
        }
    }
}

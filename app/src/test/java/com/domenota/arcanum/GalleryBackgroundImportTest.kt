package com.domenota.arcanum

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.security.AccessManager
import com.domenota.arcanum.security.ProtectionMode
import com.domenota.arcanum.security.SetupStore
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
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowSQLiteConnection
import org.robolectric.shadows.StorageVolumeBuilder
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w411dp-h731dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class GalleryBackgroundImportTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun confirmedGalleryMovePersistsAndCopiesAfterActivityStops() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<ArcanumApplication>()
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE")
        val storage = requireNotNull(app.getSystemService(StorageManager::class.java))
        shadowOf(storage).addStorageVolume(
            StorageVolumeBuilder("emulated:test", app.cacheDir, "Test", Process.myUserHandle(), Environment.MEDIA_MOUNTED)
                .setIsPrimary(true).setIsEmulated(true).build())
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_IMAGES,
            "${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        val access = AccessManager(app)
        access.configure(ProtectionMode.PIN, access.initialConfigurationPermit(), "246810", "246810")
        SetupStore(app).finishPermissions(access.state.value)
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val original = try {
            ByteArrayOutputStream().use { bytes ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes))
                bytes.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
        val first = File(app.cacheDir, "gallery-one.png").apply { writeBytes(original) }
        val second = File(app.cacheDir, "gallery-two.png").apply { writeBytes(original) }
        val deletes = AtomicInteger()
        val provider = GalleryProvider(first, second, deletes)
        provider.attachInfo(app, ProviderInfo().apply { authority = "media" })
        ShadowContentResolver.registerProviderInternal("media", provider)
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().windowFocusChanged(true)
        val service = Robolectric.buildService(ImportService::class.java).create()
        try {
            await(hasTestTag(SecurityTags.PIN))
            compose.onNodeWithTag(SecurityTags.PIN).performTextInput("246810")
            await(hasText("Нет материалов"))
            compose.onNodeWithContentDescription("Из файлов").performSemanticsAction(SemanticsActions.OnClick)
            val gallery = hasTestTag("import_source_gallery")
            await(gallery)
            compose.onNode(gallery).assertHasClickAction().performClick()
            val loaded = hasContentDescription("Загруженные") and isEnabled()
            await(loaded)
            compose.onNode(loaded).performClick()
            compose.onNode(hasText("Продолжить") and isEnabled()).performClick()
            await(hasTestTag("import_mode_MOVE"))
            compose.onNodeWithTag("import_mode_MOVE").performClick()
            val confirm = hasTestTag("import_confirm_batch") and isEnabled()
            await(confirm)
            val policy = compose.onNode(hasText("Дубликаты") and hasClickAction())
            policy.performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            compose.onNode(hasText("Спрашивать") and hasClickAction()).performClick()
            compose.onNode(confirm).performClick()
            compose.waitUntil(15_000) { app.confirmedGallery.get() != null }
            val selection = requireNotNull(app.confirmedGallery.get()).second
            assertEquals(2, selection.sources.size)
            assertEquals(ImportDuplicatePolicy.ASK, selection.policy)
            val command = requireNotNull(shadowOf(app).nextStartedService)
            val batch = requireNotNull(command.getStringExtra(ImportService.EXTRA_BATCH))
            assertEquals(ImportStartMode.GALLERY.name, command.getStringExtra(ImportService.EXTRA_MODE))
            assertNull(app.catalog.importDao().batch(batch))

            activity.userLeaving().pause().stop()
            assertFalse(app.accessManager.state.value.unlocked)
            service.get().onStartCommand(command, 0, 1)
            val dao = app.catalog.importDao()
            withTimeout(15_000) {
                while (app.importRuntime.runs.value.isNotEmpty()) delay(10)
            }

            assertEquals("Foreground service error: ${app.importRuntime.error.value}", "MOVE", dao.batch(batch)?.mode)
            assertEquals(listOf("SOURCE_RETAINED", "DUPLICATE_PENDING"), dao.items(batch).map {
                it.state
            })
            val kept = dao.items(batch).single { it.state == "SOURCE_RETAINED" }
            assertEquals(2, dao.items(batch).size)
            val media = requireNotNull(app.catalog.mediaDao().find(kept.id))
            assertEquals(original.size.toLong(), media.sizeBytes)
            assertEquals(MessageDigest.getInstance("SHA-256").digest(original).joinToString("") { "%02x".format(it) }, media.sha256)
            assertArrayEquals(original, File(app.filesDir, "private-media/${media.storageName}").readBytes())
            val waiting = dao.items(batch).single { it.state == "DUPLICATE_PENDING" }
            // ASK keeps verified private bytes for the explicit duplicate decision.
            // The conflicting source must not publish a duplicate catalog record.
            assertNull(app.catalog.mediaDao().find(waiting.id))
            assertEquals(0, deletes.get())
            assertArrayEquals(original, first.readBytes())
            assertArrayEquals(original, second.readBytes())

            activity.start().resume().windowFocusChanged(true)
            await(hasTestTag(SecurityTags.PIN))
            compose.onNodeWithTag(SecurityTags.PIN).performTextInput("246810")
            await(hasTestTag("import_queue_back"))
        } finally {
            service.destroy()
            activity.close()
            app.catalog.close()
        }
    }

    private fun await(matcher: SemanticsMatcher) {
        try {
            compose.waitUntil(15_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Missing ${matcher.description}\n${compose.onAllNodes(isRoot()).printToString(maxDepth = 8)}", e)
        }
    }

    private class GalleryProvider(private val first: File, private val second: File, private val deletes: AtomicInteger) : ContentProvider() {
        override fun onCreate() = true
        override fun getType(uri: Uri) = "image/png"
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor {
            val columns = requireNotNull(projection)
            val exact = uri.lastPathSegment?.toLongOrNull()
            val ids = when {
                exact != null -> listOf(exact)
                selection?.contains("date_added IS NULL") == true || selection?.contains("_size IS NULL") == true -> emptyList()
                selection?.contains("_id=?") == true -> listOfNotNull(args?.lastOrNull()?.toLongOrNull())
                else -> listOf(2L, 1L)
            }
            val ordered = if (order?.endsWith("ASC") == true) ids.sorted() else ids.sortedDescending()
            return MatrixCursor(columns).apply {
                ordered.forEach { id ->
                    addRow(columns.map { column ->
                        when (column) {
                            "_id" -> id
                            "_display_name" -> "Фото $id.png"
                            "mime_type" -> "image/png"
                            "_size" -> first.length()
                            "date_added" -> 100 + id
                            "bucket_id" -> "test"
                            "bucket_display_name" -> "Тест"
                            else -> null
                        }
                    })
                }
            }
        }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            check(mode == "r")
            return ParcelFileDescriptor.open(if (uri.lastPathSegment == "1") first else second, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int {
            deletes.incrementAndGet()
            error("These fixtures must not be removed")
        }
    }
}

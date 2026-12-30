package com.domenota.arcanum

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.security.AccessManager
import com.domenota.arcanum.security.ProtectionMode
import com.domenota.arcanum.security.SetupStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import org.robolectric.android.controller.ActivityController
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSQLiteConnection
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger

/** Real registered picker callback/UI/Room/service/decode. Synthetic provider, not OS picker acceptance. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w411dp-h731dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class PhotoImportFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var app: ArcanumApplication
    private lateinit var original: File
    private var activity: ActivityController<MainActivity>? = null
    private var service: ServiceController<ImportService>? = null
    private val queries = AtomicInteger()
    private val opens = AtomicInteger()
    private val deletes = AtomicInteger()
    private val uri = Uri.parse("content://photo-flow-fixture/document/photo")
    private val title = "Тестовое фото.png"
    @Before fun prepare() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        for (name in listOf("arcanum_access", "arcanum_setup", "arcanum_security_options"))
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        File(app.filesDir,"arcanum-access.configured").delete()
        app.deleteDatabase("arcanum-catalog.db")
        File(app.filesDir,"private-media").deleteRecursively()
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE")
        val access=AccessManager(app)
        access.configure(ProtectionMode.PIN,access.initialConfigurationPermit(),"246810","246810")
        SetupStore(app).finishPermissions(access.state.value)
        shadowOf(app).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        original=File(app.cacheDir,"photo-flow.png")
        val bitmap=Bitmap.createBitmap(96,48,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        FileOutputStream(original).use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
        bitmap.recycle()
        val provider=object: ContentProvider() {
            override fun onCreate()=true
            override fun getType(uri: Uri): String { queries.incrementAndGet();return "image/png" }
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor {
                queries.incrementAndGet()
                return MatrixCursor(arrayOf("_display_name","_size")).apply { addRow(arrayOf(title,original.length())) }
            }
            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
                check(mode=="r");opens.incrementAndGet()
                return ParcelFileDescriptor.open(original,ParcelFileDescriptor.MODE_READ_ONLY)
            }
            override fun insert(uri: Uri, values: ContentValues?): Uri?=null
            override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?)=0
            override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int { deletes.incrementAndGet();error("Original must remain") }
        }
        provider.attachInfo(app,ProviderInfo().apply { authority="photo-flow-fixture" })
        ShadowContentResolver.registerProviderInternal("photo-flow-fixture",provider)
        app.grantUriPermission(app.packageName,uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    @After fun close() {
        service?.destroy();activity?.close()
        if (::app.isInitialized && app.getDatabasePath("arcanum-catalog.db").exists()) app.catalog.close()
    }
    private fun waitText(value: String) = compose.waitUntil(15_000) {
        compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty()
    }
    private fun waitPin() = compose.waitUntil(15_000) {
        compose.onAllNodesWithTag(SecurityTags.PIN).fetchSemanticsNodes().isNotEmpty()
    }
    private fun unlock() { compose.onNodeWithTag(SecurityTags.PIN).performTextInput("246810") }

    @Test fun registeredPickerExplicitCopyCreatesRealThumbnailAndViewerThenLockHidesBoth() = runBlocking {
        val before=original.readBytes()
        activity=Robolectric.buildActivity(MainActivity::class.java).setup().windowFocusChanged(true)
        waitPin();unlock();waitText("Нет материалов")
        compose.onNodeWithContentDescription("Из файлов").performClick()
        compose.onNodeWithTag("import_source_files").assertHasClickAction().performClick()
        val picker=requireNotNull(shadowOf(activity!!.get()).nextStartedActivityForResult)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT,picker.intent.action)
        // A MOVE-capable picker may request a temporary exact grant; COPY never persists write access.
        assertTrue(picker.intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION!=0)
        assertTrue(picker.intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION!=0)
        activity!!.userLeaving().pause().stop()
        val result=Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        shadowOf(activity!!.get()).receiveResult(picker.intent,Activity.RESULT_OK,result)
        compose.waitForIdle()
        // A matching, timely result from our own picker resumes the suspended
        // session. Before foreground resume it remains an opaque URI.
        assertEquals(0, queries.get())
        assertEquals(0, opens.get())
        activity!!.start().resume().windowFocusChanged(true)
        waitText(title)
        compose.onNodeWithTag(SecurityTags.PIN).assertDoesNotExist()
        assertEquals(0,opens.get())
        compose.onNodeWithText("Настроить импорт").performClick()
        waitText("Добавление материалов")
        compose.onNodeWithTag("import_mode_COPY").performClick()
        compose.onNodeWithTag("import_confirm_batch").assertIsEnabled().performClick()
        assertFalse(app.contentResolver.persistedUriPermissions.any{it.uri==uri && it.isWritePermission})
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import_queue_back").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("import_queue_back").assertHasClickAction()
        val command=requireNotNull(shadowOf(app).nextStartedService)
        val batch=requireNotNull(command.getStringExtra(ImportService.EXTRA_BATCH))
        assertEquals("COPY",app.catalog.importDao().batch(batch)!!.mode)
        service=Robolectric.buildService(ImportService::class.java).create()
        service!!.get().onStartCommand(command,0,1)
        withTimeout(15_000) {
            while (app.catalog.importDao().items(batch).single().state!="COMPLETED" || app.importRuntime.runs.value.isNotEmpty()) delay(10)
        }
        repeat(2) { compose.onNodeWithTag("import_queue_back").assertHasClickAction().performClick() }
        assertEquals(1,app.catalog.importDao().items(batch).size)
        assertNotNull(app.catalog.mediaDao().find(app.catalog.importDao().items(batch).single().id))
        compose.waitUntil(15_000) {
            compose.onAllNodesWithContentDescription("Миниатюра: $title").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Миниатюра: $title").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithContentDescription("Фото: $title").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("photo_viewer_image").assertExists()
        compose.onNodeWithTag("viewer_action_bar").assertIsDisplayed()
        compose.onNodeWithTag("viewer_header").assertIsDisplayed()
        val viewport=compose.onNodeWithTag("viewer_viewport").fetchSemanticsNode().boundsInRoot
        val header=compose.onNodeWithTag("viewer_header").fetchSemanticsNode().boundsInRoot
        val bottom=compose.onNodeWithTag("viewer_action_bar").fetchSemanticsNode().boundsInRoot
        assertTrue(header.height>0f && bottom.height>0f)
        assertTrue(header.top>=viewport.top-1f && bottom.bottom<=viewport.bottom+1f)
        assertTrue(header.bottom<bottom.top)
        assertTrue(bottom.center.y>viewport.center.y)
        assertTrue(bottom.width>=viewport.width*.8f)
        compose.onNodeWithContentDescription("Ещё").assertIsDisplayed()
        compose.onNodeWithContentDescription("В избранное").assertIsDisplayed()
        compose.onNodeWithContentDescription("В корзину").assertIsDisplayed()
        val dialog=requireNotNull(ShadowDialog.getLatestDialog())
        assertTrue(dialog.window!!.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE!=0)
        activity!!.userLeaving()
        waitPin()
        compose.onNodeWithContentDescription("Фото: $title").assertDoesNotExist()
        compose.onNodeWithContentDescription("Миниатюра: $title").assertDoesNotExist()
        val row=app.catalog.importDao().items(batch).single()
        assertArrayEquals(before,original.readBytes())
        assertArrayEquals(before,File(app.filesDir,"private-media/${row.id}.bin").readBytes())
        assertEquals(0,deletes.get())
        assertTrue(opens.get()>0)
        assertFalse(app.accessManager.state.value.unlocked)
    }
}

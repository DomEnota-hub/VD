package com.domenota.arcanum

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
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
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowSQLiteConnection
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Shared real Activity/UI/Room/service fixture; each concrete class runs in its own JVM. */
abstract class ImportGateActivityFixture {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var app: ArcanumApplication
    private lateinit var original: File
    // ActivityScenario cannot follow the deliberately scrubbed Share intent in this host harness.
    // Drive actual onCreate/newIntent/lifecycle through the public Robolectric controller.
    private var scenario: ActivityController<MainActivity>? = null
    private var service: ServiceController<ImportService>? = null
    private var reauthScenario: ActivityScenario<MainActivity>? = null
    private val queries = AtomicInteger()
    private val opens = AtomicInteger()
    private val deletes = AtomicInteger()
    private val uri = Uri.parse("content://activity-import-fixture/a")
    private val title = "Синтетический документ a.pdf"
    private val bytes = "%PDF-1.4\nsynthetic import fixture\n%%EOF".toByteArray()


    @Before fun prepare() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        for (name in listOf("arcanum_access", "arcanum_setup", "arcanum_security_options")) {
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        File(app.filesDir, "arcanum-access.configured").delete()
        app.deleteDatabase("arcanum-catalog.db")
        File(app.filesDir, "private-media").deleteRecursively()
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE")
        val access = AccessManager(app)
        access.configure(ProtectionMode.PIN, access.initialConfigurationPermit(), "246810", "246810")
        SetupStore(app).finishPermissions(access.state.value)
        shadowOf(app).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        original = File(app.cacheDir, "synthetic-import.pdf").apply { writeBytes(bytes) }
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri): String { queries.incrementAndGet(); return "application/pdf" }
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
                queries.incrementAndGet()
                return MatrixCursor(arrayOf("_display_name", "_size")).apply {
                    addRow(arrayOf("Синтетический документ ${uri.lastPathSegment}.pdf", bytes.size.toLong()))
                }
            }
            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
                check(mode == "r"); opens.incrementAndGet()
                return ParcelFileDescriptor.open(original, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int {
                deletes.incrementAndGet(); error("Source removal is forbidden")
            }
            override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
        }
        provider.attachInfo(app, ProviderInfo().apply { authority = "activity-import-fixture" })
        ShadowContentResolver.registerProviderInternal("activity-import-fixture", provider)
        app.grantUriPermission(app.packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    @After fun close() {
        service?.destroy()
        scenario?.close()
        reauthScenario?.close()
        if (::app.isInitialized && app.getDatabasePath("arcanum-catalog.db").exists()) app.catalog.close()
    }

    private fun share(id: String = "a") = Intent(app, MainActivity::class.java).apply {
        action = Intent.ACTION_SEND
        type = "application/pdf"
        val source = Uri.parse("content://activity-import-fixture/$id")
        putExtra(Intent.EXTRA_STREAM, source)
        clipData = ClipData.newRawUri("untrusted incoming label", source)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    private fun ActivityController<MainActivity>.onActivity(action: (MainActivity) -> Unit) {
        action(get())
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }
    private fun waitText(text: String) = compose.waitUntil(15_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
    private fun launch(intent: Intent) {
        scenario = Robolectric.buildActivity(MainActivity::class.java, intent).setup().windowFocusChanged(true)
        compose.waitUntil(15_000) { compose.onAllNodesWithTag(SecurityTags.PIN).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun unlock() {
        compose.onNodeWithTag(SecurityTags.PIN).performTextInput("246810")
        waitText(title)
    }
    private fun pendingId(): String? {
        var id: String? = null
        scenario!!.onActivity { id = ViewModelProvider(it)[ImportInbox::class.java].authorizedRequest { true }?.id }
        return id
    }
    private fun assertNoImportSideEffects() {
        assertEquals(0, opens.get())
        assertEquals(0, deletes.get())
        assertTrue(app.importRuntime.runs.value.isEmpty())
        assertNull(shadowOf(app).nextStartedService)
        assertArrayEquals(bytes, original.readBytes())
    }

    protected fun check_moveNoticeOpensOnlyTheAuthorizedQueue() {
        val batch = java.util.UUID.randomUUID().toString()
        runBlocking {
            app.catalog.importDao().insertBatch(com.domenota.arcanum.database.ImportBatchEntity(batch, "MOVE", 1))
        }
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        MoveConsentNotice.show(app, batch)
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        val notice = manager.activeNotifications.single { it.id == MoveConsentNotice.ID }.notification
        assertEquals(android.app.Notification.VISIBILITY_SECRET, notice.visibility)
        assertEquals("Откройте приложение, чтобы подтвердить действие",
            notice.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString())
        val open = shadowOf(notice.contentIntent).savedIntent
        assertEquals(batch, MoveConsentNotice.batchFrom(open))
        assertNull(open.clipData)
        assertEquals(0, open.flags and (Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        launch(open)
        compose.onNodeWithText("Импорт").assertDoesNotExist()
        scenario!!.onActivity { assertFalse(ViewModelProvider(it)[MoveOwner::class.java].queueOpen) }
        compose.onNodeWithTag(SecurityTags.PIN).performTextInput("246810")
        waitText("Импорт")
        scenario!!.onActivity {
            val owner = ViewModelProvider(it)[MoveOwner::class.java]
            assertTrue(owner.queueOpen)
            assertEquals(batch, owner.queueBatch)
        }
        assertNoImportSideEffects()
    }

    protected fun check_coldShareAndRotationStayOpaqueUntilPinAndDoNotEnqueueOnPreview() {
        launch(share())
        val id = requireNotNull(pendingId())
        assertEquals(0, queries.get())
        assertFalse(app.getDatabasePath("arcanum-catalog.db").exists())
        scenario!!.onActivity { assertNull(it.intent.action); assertNull(it.intent.clipData) }
        scenario!!.recreate()
        assertEquals(id, pendingId())
        assertEquals(0, queries.get())
        unlock()
        assertTrue(queries.get() > 0)
        runBlocking { assertNull(app.catalog.importDao().batch(id)) }
        assertNoImportSideEffects()
        scenario!!.recreate()
        waitText(title)
        assertEquals(id, pendingId())
        assertNoImportSideEffects()
    }

    protected fun check_warmShareBusyInboxAndOrdinaryDepartureNeverRevealOrReplacePendingSource() {
        launch(Intent(app, MainActivity::class.java))
        scenario!!.newIntent(share())
        val id = requireNotNull(pendingId())
        scenario!!.newIntent(share("b"))
        assertEquals(id, pendingId())
        assertEquals(0, queries.get())
        unlock()
        compose.onNodeWithText("Синтетический документ b.pdf").assertDoesNotExist()
        scenario!!.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnUserLeaving(it) }
        scenario!!.pause()
        scenario!!.resume()
        compose.onNodeWithText(title).assertDoesNotExist()
        compose.onNodeWithTag(SecurityTags.PIN).assertExists()
        val reads = queries.get()
        compose.waitForIdle()
        assertEquals(reads, queries.get())
        assertEquals(id, pendingId())
        assertNoImportSideEffects()
        unlock()
        assertEquals(id, pendingId())
    }

    protected fun check_confirmedShareCarriesReadGrantToServiceAndKeepsOriginalWhileLocked() = runBlocking {
        launch(share())
        unlock()
        compose.onNodeWithText("Продолжить").performClick()
        waitText("Добавление материалов")
        compose.onNodeWithTag("import_mode_MOVE").assertExists()
        compose.onNodeWithTag("import_confirm_batch").assertIsEnabled().performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import_queue_back").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("import_queue_back").assertHasClickAction()
        val command = requireNotNull(shadowOf(app).nextStartedService)
        assertEquals(ImportService::class.java.name, command.component?.className)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION,
            command.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertEquals(0, command.flags and (Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION))
        assertEquals(listOf(uri), documentResultUris(command))
        assertEquals("", command.clipData?.description?.label.toString())
        val batch = requireNotNull(command.getStringExtra(ImportService.EXTRA_BATCH))
        assertEquals(1, app.catalog.importDao().items(batch).size)
        assertEquals("MOVE", app.catalog.importDao().batch(batch)!!.mode)
        assertNull(pendingId())
        assertEquals(0, opens.get())
        app.accessManager.lock()
        service = Robolectric.buildService(ImportService::class.java).create()
        service!!.get().onStartCommand(command, 0, 1)
        withTimeout(15_000) {
            while (app.catalog.importDao().items(batch).single().state != "SOURCE_RETAINED" ||
                app.importRuntime.runs.value.isNotEmpty()) delay(10)
        }
        val row = app.catalog.importDao().items(batch).single()
        val media = requireNotNull(app.catalog.mediaDao().find(row.id))
        assertArrayEquals(bytes, File(app.filesDir, "private-media/${media.storageName}").readBytes())
        assertArrayEquals(bytes, original.readBytes())
        assertEquals(0, deletes.get())
        assertFalse(app.accessManager.state.value.unlocked)
    }
    protected fun check_pendingShareNeverMountsCatalogDuringThePinCompletionBusyWindow() {
        launch(share())
        unlock() // Real PIN first; only the UI busy phase below is controlled by the fixture.
        lateinit var model: SecurityViewModel
        scenario!!.onActivity { model = ViewModelProvider(it)[SecurityViewModel::class.java] }
        val setBusy = model.javaClass.getDeclaredMethod("setBusy", java.lang.Boolean.TYPE).apply { isAccessible = true }
        try {
            scenario!!.onActivity { setBusy.invoke(model, true) }
            // Full52 observed DrawerState before its density SideEffect on this
            // fallback path. A pending import must stay neutral, never create the drawer.
            compose.onNodeWithTag("catalog_waiting").assertExists()
            compose.onNodeWithContentDescription("Открыть меню").assertDoesNotExist()
            compose.onNodeWithText(title).assertDoesNotExist()
            assertNoImportSideEffects()
        } finally { scenario!!.onActivity { setBusy.invoke(model, false) } }
        waitText(title)
        // The preview may appear before the separate Room recovery transaction
        // finishes. Do not let @After close the shared database under that job.
        lateinit var owner: MoveOwner
        scenario!!.onActivity { owner = ViewModelProvider(it)[MoveOwner::class.java] }
        compose.waitUntil(15_000) {
            compose.runOnIdle { owner.reconciled }
        }
        assertNoImportSideEffects()
    }

    protected fun check_pendingInboxDoesNotUnmountCurrentPinReauthorizationDialog() {
        reauthScenario = ActivityScenario.launch(Intent(app, MainActivity::class.java))
        compose.waitUntil(15_000) { compose.onAllNodesWithTag(SecurityTags.PIN).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(SecurityTags.PIN).performTextInput("246810")
        waitText("Нет материалов")
        // Host semantics callbacks avoid legacy-graphics pointer bounds for drawer text.
        // Actual OS taps remain covered separately by native QA.
        compose.onNodeWithContentDescription("Открыть меню")
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Настройки").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitText("Безопасность")
        compose.onNodeWithText("Безопасность").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitText("Изменить способ доступа")
        compose.onNodeWithText("Изменить способ доступа").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        waitText("Подтвердите текущий способ доступа")
        // This control checks composition while reauthorizing. The original cold/warm
        // tests above still exercise actual onNewIntent and Intent scrubbing.
        reauthScenario!!.onActivity {
            assertTrue(ViewModelProvider(it)[ImportInbox::class.java].offerShare(share()))
        }
        compose.onNodeWithText("Подтвердите текущий способ доступа").assertExists()
        compose.onNodeWithText(title).assertDoesNotExist()
        assertEquals(0,queries.get())
        compose.onNodeWithText("Отмена").performClick()
        waitText(title)
        assertNoImportSideEffects()
    }

}

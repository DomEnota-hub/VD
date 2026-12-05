package com.domenota.arcanum

import android.app.Notification
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.database.ImportBatchEntity
import com.domenota.arcanum.database.ImportItemEntity
import com.domenota.arcanum.security.ProtectionMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowSQLiteConnection
import org.robolectric.shadows.ShadowPowerManager
import java.io.File
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Actual private bytes/Room with a synthetic provider; not Android FGS/provider acceptance. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ImportServiceTest {
    private lateinit var app: ArcanumApplication
    private var controller: ServiceController<ImportService>? = null
    private val png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a9S8AAAAASUVORK5CYII=")

    @Before fun prepare() {
        app = ApplicationProvider.getApplicationContext()
        for (name in listOf("arcanum_access", "arcanum_setup", "arcanum_security_options", "import_batch_policy")) {
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        File(app.filesDir, "arcanum-access.configured").delete()
        app.deleteDatabase("arcanum-catalog.db")
        File(app.filesDir, "private-media").deleteRecursively()
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE")
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After fun cleanup() {
        controller?.destroy()
        if (app.getDatabasePath("arcanum-catalog.db").exists()) app.catalog.close()
        Dispatchers.resetMain()
    }

    private fun create(): ImportService {
        controller = Robolectric.buildService(ImportService::class.java).create()
        return controller!!.get()
    }

    private fun command(token: String) = Intent(app, ImportService::class.java)
        .setAction(ImportService.ACTION_RUN)
        .putExtra(ImportService.EXTRA_BATCH, "batch")
        .putExtra(ImportService.EXTRA_PERMIT, token)

    private fun installProvider(source: File, beforeOpen: () -> Unit = {}) {
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri) = "image/png"
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
                check(mode == "r")
                beforeOpen()
                return ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
            }
        }
        provider.attachInfo(app, ProviderInfo().apply { authority = "import-service-fixture" })
        ShadowContentResolver.registerProviderInternal("import-service-fixture", provider)
    }

    @Test fun invalidDeliveryDoesNotOpenCatalogOrPrivateMedia() {
        val result = create().onStartCommand(command("not-issued"), 0, 1)
        assertEquals(android.app.Service.START_NOT_STICKY, result)
        assertFalse(app.getDatabasePath("arcanum-catalog.db").exists())
        assertFalse(File(app.filesDir, "private-media").exists())
        assertTrue(app.importRuntime.runs.value.isEmpty())
    }

    @Test fun authorizedServicePublishesOriginalBytesAndRetainsMoveSource() = runBlocking {
        app.accessManager.configure(ProtectionMode.PIN, app.accessManager.initialConfigurationPermit(), "246810", "246810")
        app.setupStore.finishPermissions(app.accessManager.state.value)
        val source = File(app.cacheDir, "original-fixture.png").apply { writeBytes(png) }
        installProvider(source)
        val dao = app.catalog.importDao()
        dao.enqueue(ImportBatchEntity("batch", "MOVE", 1), listOf(ImportItemEntity("item", "batch", 0,
            "content://import-service-fixture/source", "Закрытое фото.png", "image/png", "IMAGE", png.size.toLong())))
        val token = requireNotNull(app.importPermits.issue("batch"))
        app.accessManager.lock() // Confirmed operation is distinct from the locked UI session.
        assertEquals(android.app.Service.START_NOT_STICKY, create().onStartCommand(command(token), 0, 1))
        withTimeout(15_000) {
            while (dao.item("item")?.state != "SOURCE_RETAINED" || app.importRuntime.runs.value.isNotEmpty()) delay(10)
        }
        val media = requireNotNull(app.catalog.mediaDao().find("item"))
        assertArrayEquals(png, File(app.filesDir, "private-media/${media.storageName}").readBytes())
        assertArrayEquals(png, source.readBytes())
        assertEquals("SOURCE_DELETE_NOT_ENABLED", dao.item("item")!!.errorCode)
        assertFalse(app.importPermits.take("batch", token))
        assertFalse(app.accessManager.state.value.unlocked)
    }
    @Test fun persistedAutomaticPolicyResolvesPendingBeforeContinuing()=runBlocking<Unit> {
        app.accessManager.configure(ProtectionMode.PIN,app.accessManager.initialConfigurationPermit(),"246810","246810")
        app.setupStore.finishPermissions(app.accessManager.state.value)
        val source=File(app.cacheDir,"duplicate-fixture.png").apply{writeBytes(png)}
        installProvider(source)
        val dao=app.catalog.importDao()
        dao.enqueue(ImportBatchEntity("batch","COPY",1),(0..2).map{i->
            ImportItemEntity("dup-$i","batch",i,"content://import-service-fixture/$i","file$i.png","image/png","IMAGE",png.size.toLong())
        })
        val files=com.domenota.arcanum.storage.PrivateFileStore(app)
        val coordinator=TransferCoordinator(dao,PrivateImportFiles(files),{true})
        assertEquals(2,coordinator.drain("batch",batchCopy=true,onDuplicate={}))
        assertEquals("DUPLICATE_PENDING",dao.item("dup-1")?.state)
        assertEquals("QUEUED",dao.item("dup-2")?.state)
        ImportPolicyStore(app).record("batch",ImportDuplicatePolicy.ASK)
        ImportPolicyStore(app).applyRemaining("batch",ImportDuplicatePolicy.KEEP_BOTH)
        assertEquals(ImportDuplicatePolicy.KEEP_BOTH,ImportPolicyStore(app).read("batch"))
        installProvider(source) {
            check(runBlocking{dao.item("dup-1")?.state}=="COMPLETED")
        }
        val permit=requireNotNull(app.importPermits.issue("batch"))
        create().onStartCommand(command(permit),0,1)
        withTimeout(15_000){while(dao.item("dup-2")?.state!="COMPLETED" || app.importRuntime.runs.value.isNotEmpty())delay(10)}
        assertEquals("COMPLETED",dao.item("dup-1")?.state)
        assertEquals("COMPLETED",dao.item("dup-2")?.state)
        assertArrayEquals(png,source.readBytes())
    }

    @Test fun failedAutomaticSkipDoesNotClaimAnotherSource()=runBlocking<Unit> {
        app.accessManager.configure(ProtectionMode.PIN,app.accessManager.initialConfigurationPermit(),"246810","246810")
        app.setupStore.finishPermissions(app.accessManager.state.value)
        val source=File(app.cacheDir,"blocked-duplicate.png").apply{writeBytes(png)}
        installProvider(source)
        val dao=app.catalog.importDao()
        dao.enqueue(ImportBatchEntity("batch","COPY",1),(0..2).map{i->
            ImportItemEntity("blocked-$i","batch",i,"content://import-service-fixture/$i","file$i.png","image/png","IMAGE",png.size.toLong())
        })
        val files=com.domenota.arcanum.storage.PrivateFileStore(app)
        val coordinator=TransferCoordinator(dao,PrivateImportFiles(files),{true})
        assertEquals(2,coordinator.drain("batch",batchCopy=true,onDuplicate={}))
        assertEquals("DUPLICATE_PENDING",dao.item("blocked-1")?.state)
        // The previously verified candidate has disappeared. Never skip using
        // a catalog hash alone, and never advance past this failed decision.
        val existing=requireNotNull(app.catalog.mediaDao().find("blocked-0"))
        assertTrue(files.fileByStorageName(existing.storageName).delete())
        ImportPolicyStore(app).record("batch",ImportDuplicatePolicy.SKIP)
        val permit=requireNotNull(app.importPermits.issue("batch"))
        create().onStartCommand(command(permit),0,1)
        withTimeout(15_000){while(app.importRuntime.error.value?.code!="DUPLICATE_DECISION_BLOCKED" || app.importRuntime.runs.value.isNotEmpty())delay(10)}
        assertEquals("DUPLICATE_PENDING",dao.item("blocked-1")?.state)
        assertEquals("QUEUED",dao.item("blocked-2")?.state)
        assertTrue(files.fileByStorageName("blocked-1.bin").isFile)
        assertArrayEquals(png,source.readBytes())
    }

    @Test @Config(sdk = [35])
    fun timeoutRevokesRunBeforeLateProviderResponseCanPublishAndReleasesPower() = runBlocking {
        app.accessManager.configure(ProtectionMode.PIN, app.accessManager.initialConfigurationPermit(), "246810", "246810")
        app.setupStore.finishPermissions(app.accessManager.state.value)
        val source = File(app.cacheDir, "timeout-original.png").apply { writeBytes(png) }
        val opened = CountDownLatch(1)
        val release = CountDownLatch(1)
        installProvider(source) { opened.countDown(); check(release.await(10, TimeUnit.SECONDS)) }
        val dao = app.catalog.importDao()
        dao.enqueue(ImportBatchEntity("batch", "MOVE", 1), listOf(ImportItemEntity("item", "batch", 0,
            "content://import-service-fixture/source", "Закрытое фото.png", "image/png", "IMAGE", png.size.toLong())))
        val token = requireNotNull(app.importPermits.issue("batch"))
        app.accessManager.lock()
        val service = create()
        try {
            service.onStartCommand(command(token), 0, 1)
            assertTrue(opened.await(5, TimeUnit.SECONDS))
            assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)
            val notification = requireNotNull(shadowOf(service).lastForegroundNotification)
            assertEquals(Notification.VISIBILITY_SECRET, notification.visibility)
            val visible = notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString() +
                notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
            assertFalse(visible.contains("Закрытое фото"))
            assertFalse(visible.contains("content://"))
            service.onTimeout(1, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            assertTrue(app.importRuntime.runs.value.isEmpty())
            assertEquals("FOREGROUND_TIMEOUT", app.importRuntime.error.value?.code)
            assertTrue(shadowOf(service).isStoppedBySelf)
            assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
        } finally { release.countDown() }
        withTimeout(10_000) {
            while (File(app.filesDir, "private-media").listFiles()?.any { it.name.startsWith(".import-") } == true) delay(10)
        }
        assertNull(app.catalog.mediaDao().find("item"))
        assertEquals("COPYING", dao.item("item")!!.state) // Next explicit run reconciles this checkpoint.
        assertArrayEquals(png, source.readBytes())
        assertFalse(app.accessManager.state.value.unlocked)
    }

}

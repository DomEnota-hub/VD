package com.domenota.arcanum

import android.app.Application
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.security.AccessManager
import com.domenota.arcanum.security.SetupStore

class ArcanumApplication : Application() {
    // All entry controllers observe one process-local access session. These do
    // not initialize Room or read media before the access gate.
    internal val accessManager: AccessManager by lazy { AccessManager(this) }
    internal val setupStore: SetupStore by lazy { SetupStore(this) }
    internal val diagnostics by lazy { DiagnosticJournal(DiagnosticDisk(java.io.File(noBackupFilesDir, "diagnostics"))) }
    internal val galleryMove = GalleryMoveRuntime()
    // One confirmed gallery selection may await foreground-service delivery.
    internal val confirmedGallery = java.util.concurrent.atomic.AtomicReference<Pair<String, ConfirmedGalleryImport>?>(null)
    internal fun takeGallery(batch: String): ConfirmedGalleryImport? {
        val pending = confirmedGallery.get() ?: return null
        return if (pending.first == batch && confirmedGallery.compareAndSet(pending, null)) pending.second else null
    }
    internal val importRuntime = ImportRuntime(DiagnosticArea.IMPORT) { diagnostics }
    override fun onCreate() {
        super.onCreate()
        diagnostics.startProcess()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous != null) Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            diagnostics.markCrash(error, thread == android.os.Looper.getMainLooper().thread)
            previous.uncaughtException(thread, error)
        }
    }
    internal val importPermits by lazy {
        ImportRunPermits({ com.domenota.arcanum.security.entryScreen(accessManager.state.value, setupStore.step.value) ==
            com.domenota.arcanum.security.EntryScreen.CATALOG })
    }
    internal val exportRuntime = ImportRuntime(DiagnosticArea.EXPORT) { diagnostics }
    // Separate nonce namespace: an import permit never authorizes an export.
    internal val exportPermits by lazy {
        ImportRunPermits({ com.domenota.arcanum.security.entryScreen(accessManager.state.value, setupStore.step.value) ==
            com.domenota.arcanum.security.EntryScreen.CATALOG })
    }
    internal val bulkPreviewRuntime = BulkPreviewRuntime()
    internal val integrityRuntime = IntegrityRuntime()
    val catalog: CatalogDatabase by lazy { CatalogDatabase.open(this) }
}

package com.domenota.arcanum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.ClipData
import android.net.Uri
import android.content.ContentResolver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import com.domenota.arcanum.database.SourceRemovalRoute
import com.domenota.arcanum.database.ImportAssignments
import com.domenota.arcanum.storage.PrivateFileStore
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.domenota.arcanum.designsystem.ArcanumTheme
import com.domenota.arcanum.security.EntryScreen
import com.domenota.arcanum.security.entryScreen
import kotlinx.coroutines.delay
import java.util.Locale

class MainActivity : FragmentActivity() {
    private lateinit var security: SecurityViewModel
    private var moveConsentFocused by mutableStateOf(false)
    private lateinit var importInbox: ImportInbox
    private lateinit var regrantInbox: ImportRegrantInbox
    private lateinit var exportInbox: ExportInbox
    private lateinit var moveOwner: MoveOwner
    private var importNotice by mutableStateOf<Int?>(null)
    private lateinit var galleryDraftOwner:GalleryDraftOwner
    private var gallerySession:String?
        get()=if(::galleryDraftOwner.isInitialized)galleryDraftOwner.session else null
        set(value){if(::galleryDraftOwner.isInitialized)galleryDraftOwner.change(value)}
    private var galleryPermissionRevision by mutableIntStateOf(0)
    private var catalogPermissionStep by mutableIntStateOf(0)
    private var catalogPermissionInFlight by mutableStateOf(false)
    private var catalogPermissionResume by mutableIntStateOf(0)
    private var chooseSource by mutableStateOf(false)
    private var diagnosticDestination by mutableStateOf<Pair<Uri,DiagnosticFormat>?>(null)
    private var diagnosticMessage by mutableStateOf<String?>(null)
    private val diagnosticMarkdown=registerForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if(uri?.scheme=="content")diagnosticDestination=uri to DiagnosticFormat.MARKDOWN
    }
    private val diagnosticJson=registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if(uri?.scheme=="content")diagnosticDestination=uri to DiagnosticFormat.JSON
    }
    private var queueOpen:Boolean
        get()=moveOwner.queueOpen
        set(value){moveOwner.queueOpen=value}
    private var queueBatch:String?
        get()=moveOwner.queueBatch
        set(value){moveOwner.queueBatch=value}
    private val arcanum get() = application as ArcanumApplication
    private lateinit var prompt: BiometricPrompt
    private var receiverRegistered = false
    private var expectedPermissionDeparture = false
    // Only an actual screen-off/locked-display transition opens this recovery path.
    // Power broadcasts must not turn a background or manually locked Activity into a session.
    private var wakeReadinessPending = false
    private var departingForBackground = false
    private var windowForeground by mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        expectedPermissionDeparture = false
        security.permissionsEnded()
    }
    private val galleryPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        security.importDialogResult("gallery_permission")
        expectedPermissionDeparture = false
        galleryPermissionRevision++
        arcanum.diagnostics.record(DiagnosticArea.PERMISSION,DiagnosticEvent.PERMISSION_GRANTED,value=result.values.count{it}.toLong(),total=result.size.toLong())
        if(result.values.any{!it})arcanum.diagnostics.record(DiagnosticArea.PERMISSION,DiagnosticEvent.PERMISSION_DENIED,value=result.values.count{!it}.toLong(),total=result.size.toLong())
    }
    private val catalogPermissionLauncher=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){result->
        security.importDialogResult("catalog_permission")
        expectedPermissionDeparture=false
        galleryPermissionRevision++
        arcanum.diagnostics.record(DiagnosticArea.PERMISSION,DiagnosticEvent.PERMISSION_GRANTED,
            value=result.values.count{it}.toLong(),total=result.size.toLong())
        if(result.values.any{!it})arcanum.diagnostics.record(DiagnosticArea.PERMISSION,DiagnosticEvent.PERMISSION_DENIED,
            value=result.values.count{!it}.toLong(),total=result.size.toLong())
        catalogPermissionInFlight=false
        if(catalogPermissionStep in 1..3)catalogPermissionStep++
    }
    private val catalogSettingsLauncher=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){
        expectedPermissionDeparture=false
        galleryPermissionRevision++
        catalogPermissionInFlight=false
        if(catalogPermissionStep in 4..5)catalogPermissionStep++
    }
    private val regrantLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        security.importDialogResult("regrant")
        regrantInbox.receive(if (result.resultCode == Activity.RESULT_OK) result.data else null)
    }
    private val moveSystemLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        security.importDialogResult("move_system")
        arcanum.galleryMove.deliver(result.resultCode) // Opaque until PIN/foreground reauthorization.
    }
    private val moveWriteLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        security.importDialogResult("move_write")
        if (result.resultCode == Activity.RESULT_OK) moveOwner.writeResult = result.data
    }
    private val exportFolderLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) exportInbox.receive(result.data)
    }
    private val documentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        security.importDialogResult("documents")
        // Only store an opaque result; no source query, file read or enqueue before unlock.
        if (result.resultCode == Activity.RESULT_OK) {
            val payload = result.data
            if (payload == null || !importInbox.offerDocuments(payload)) {
                importNotice = R.string.import_inbox_busy
            }
        }
    }

    private val additionalDocumentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        security.importDialogResult("additional_documents")
        importInbox.finishAdditionalDocuments(if (result.resultCode == Activity.RESULT_OK) result.data else null)
    }

    private val screenPowerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!::security.isInitialized) return
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> lockForScreenOff()
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> restoreWakeReadiness()
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        val configuration = Configuration(newBase.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag("ru"))
        super.attachBaseContext(newBase.createConfigurationContext(configuration))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        security = ViewModelProvider(this)[SecurityViewModel::class.java]
        importInbox = ViewModelProvider(this)[ImportInbox::class.java]
        galleryDraftOwner=ViewModelProvider(this)[GalleryDraftOwner::class.java]
        regrantInbox = ViewModelProvider(this)[ImportRegrantInbox::class.java]
        exportInbox = ViewModelProvider(this)[ExportInbox::class.java]
        moveOwner = ViewModelProvider(this)[MoveOwner::class.java]
        if (savedInstanceState == null && !receiveMoveNotice(intent)) receiveShare(intent)
        // Recreate prompt callback after rotation, preserving the FragmentActivity prompt session.
        prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    security.biometricSucceeded()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    security.biometricEnded(showError = errorCode !in setOf(
                        BiometricPrompt.ERROR_CANCELED, BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON))
                }
                // A failed sensor scan is not a terminal result and never unlocks the session.
            })
        ContextCompat.registerReceiver(this, screenPowerReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
        // Lifecycle ON_RESUME is dispatched after the Activity callback on modern Android.
        // Re-evaluate only a pending wake; normal owned-dialog behavior is unchanged.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                moveConsentFocused = hasWindowFocus()
                restoreWakeReadiness()
            }
        })
        val actions = SecurityActions(
            acceptWelcome = security::acceptWelcome,
            configure = { mode, pin, confirm -> if (security.configure(mode, pin, confirm)) showPrompt() },
            unlockPin = security::unlockPin,
            requestBiometric = { if (security.requestBiometric()) showPrompt() },
            requestPermissions = ::requestSetupPermissions,
            finishPermissions = security::finishPermissions,
            cancelUnlockPrompt = { if (security.cancelUnlockPrompt()) prompt.cancelAuthentication() }
        )
        setContent {
            ProvideHostViewport {
            ArcanumTheme {
                val access by security.access.collectAsState()
                val setup by security.setup.collectAsState()
                val rootState = rememberSaveableStateHolder()
                val route = entryScreen(access, setup)
                val options = security.options
                val foreground = security.foreground
                LaunchedEffect(importNotice) {
                    if (importNotice == R.string.import_queue_saved) {
                        delay(2500)
                        importNotice = null
                    }
                }
                val visibleForCapture = windowForeground && foreground
                val catalogForRecents = visibleForCapture && route == EntryScreen.CATALOG &&
                    security.changeStage == ChangeStage.CLOSED
                val secureWindow = SecurityPolicy.secureWindow(options.blockScreenshots, options.hideRecents,
                    visibleForCapture, catalogForRecents)
                SideEffect { applyPrivacy(options, visibleForCapture, catalogForRecents) }
                val catalogAvailable=canUseImportUi()
                LaunchedEffect(catalogAvailable) {
                    arcanum.diagnostics.record(DiagnosticArea.SECURITY,
                        if(catalogAvailable)DiagnosticEvent.SESSION_AVAILABLE else DiagnosticEvent.SESSION_UNAVAILABLE,verbose=true)
                }
                LaunchedEffect(catalogPermissionStep,catalogPermissionInFlight,catalogPermissionResume,route,foreground,security.busy,security.changeStage) {
                    if(catalogPermissionStep!=0 && !catalogPermissionInFlight && canUseImportUi() &&
                        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) advanceCatalogPermissions()
                }
                LaunchedEffect(route,foreground,security.busy,security.changeStage,diagnosticDestination) {
                    val pending=diagnosticDestination
                    if(pending!=null && canUseImportUi()) {
                        diagnosticDestination=null
                        // A destination chosen while leaving the app is used only
                        // after the normal foreground authorization gate reopens.
                        lifecycleScope.launch {
                            try {
                                if(!canUseImportUi())throw ImportAccessDenied()
                                withContext(Dispatchers.IO) {
                                    if(!canUseImportUi())throw ImportAccessDenied()
                                    val journal=arcanum.diagnostics
                                    val report=diagnosticReport(pending.second,DiagnosticBuild(BuildConfig.VERSION_NAME,
                                        BuildConfig.VERSION_CODE,BuildConfig.SOURCE_COMMIT,Build.VERSION.SDK_INT,Build.MODEL),
                                        journal.snapshot(),journal.droppedCount(),journal.crashDetails()).toByteArray(Charsets.UTF_8)
                                    if(!canUseImportUi())throw ImportAccessDenied()
                                    val stream=contentResolver.openOutputStream(pending.first,"w") ?: error("DESTINATION_UNAVAILABLE")
                                    stream.use { out ->
                                        var offset=0
                                        while(offset<report.size) {
                                            currentCoroutineContext().ensureActive()
                                            if(!canUseImportUi())throw ImportAccessDenied()
                                            val size=minOf(65536,report.size-offset)
                                            out.write(report,offset,size);offset+=size
                                        }
                                        out.flush()
                                    }
                                }
                                diagnosticMessage="Отчёт сохранён"
                            }catch(c:CancellationException){throw c}
                            catch(_:Exception){diagnosticMessage="Не удалось сохранить диагностический отчёт"}
                        }
                    }
                }
                val galleryMove by arcanum.galleryMove.state.collectAsState()
                val execution by arcanum.importRuntime.execution.collectAsState()
                // SAF decisions retain the foreground gate. Gallery verification and
                // removal belong to the service, with Android consent requested here.
                val autoRuns by arcanum.importRuntime.runs.collectAsState()
                val autoBatch=moveOwner.autoBatch
                LaunchedEffect(autoBatch,autoRuns,route,foreground,security.busy,security.changeStage,moveOwner.reconciled) {
                    if(autoBatch==null || !canUseImportUi() || !moveOwner.reconciled ||
                        moveOwner.busy || arcanum.galleryMove.state.value!=null || autoRuns.any{it.batchId==autoBatch})return@LaunchedEffect
                    val dao=arcanum.catalog.importDao()
                    dao.observeProgress(autoBatch).collect { summary ->
                        if(moveOwner.autoBatch!=autoBatch || !canUseImportUi() || moveOwner.busy ||
                            arcanum.galleryMove.state.value!=null || arcanum.importRuntime.runs.value.any{it.batchId==autoBatch})return@collect
                        if(summary==null || summary.mode!="MOVE" || summary.runState!="READY" ||
                            summary.queuedCount+summary.copyingCount+summary.verifiedCount+summary.committedCount+summary.duplicateCount!=0)return@collect
                        val candidate=dao.nextMoveConfirmation(autoBatch) ?: return@collect
                        val eligible=withContext(Dispatchers.IO) {
                            (Uri.parse(candidate.sourceUri).authority=="media" && Build.VERSION.SDK_INT>=30) ||
                                (automaticMoveDocument(Uri.parse(candidate.sourceUri)) && AndroidMoveSources(this@MainActivity,SourceRemovalRoute.DOCUMENT).hasDocumentWrite(candidate.sourceUri))
                        }
                        if(eligible && canUseImportUi() && moveOwner.autoBatch==autoBatch &&
                            !moveOwner.busy && arcanum.galleryMove.state.value==null &&
                            arcanum.importRuntime.runs.value.none{it.batchId==autoBatch}) {
                            moveOwner.autoBatch=null;moveOwner.target=candidate;confirmMove()
                        }
                    }
                }
                LaunchedEffect(route, foreground, security.busy, security.changeStage, galleryMove) {
                    if (!canUseImportUi() && !security.hasImportDialog) {
                        moveOwner.autoBatch = null
                        moveOwner.attemptedGalleryConsent = null
                        moveOwner.job?.cancel()
                    }
                    if (canUseImportUi() && !moveOwner.reconciled && !moveOwner.busy && galleryMove == null) {
                        TransferCoordinator.consumer.withLock {
                            if (arcanum.galleryMove.state.value == null) {
                                arcanum.catalog.sourceRemovalDao().recoverInterrupted(System.currentTimeMillis())
                                moveOwner.reconciled = true
                            }
                        }
                    }
                }
                val noticeBatch = moveOwner.pendingNoticeBatch
                LaunchedEffect(noticeBatch, route, foreground, security.busy, security.changeStage, moveConsentFocused) {
                    if (noticeBatch == null || !canShowMoveConsent()) return@LaunchedEffect
                    val batch = arcanum.catalog.importDao().batch(noticeBatch)
                    if (!canShowMoveConsent() || moveOwner.pendingNoticeBatch != noticeBatch) return@LaunchedEffect
                    moveOwner.pendingNoticeBatch = null
                    if (batch?.mode == "MOVE") {
                        queueBatch = noticeBatch
                        queueOpen = true
                    }
                }
                val galleryIdle = galleryMove?.let { execution.idle(it.batchId) } ?: true
                LaunchedEffect(galleryMove, galleryIdle, route, foreground, security.busy, security.changeStage, moveOwner.busy, moveConsentFocused) {
                    if (!canShowMoveConsent() || !galleryIdle || moveOwner.busy) return@LaunchedEffect
                    when (val move = galleryMove) {
                        is GalleryMove.Ready -> if (arcanum.galleryMove.requestConsent(move)) {
                            MoveConsentNotice.cancel(this@MainActivity)
                            try {
                                launchImportDialog("move_system") {
                                    moveSystemLauncher.launch(IntentSenderRequest.Builder(move.batch.request.intentSender).build())
                                }
                            } catch (_: Exception) {
                                arcanum.galleryMove.deliver(Activity.RESULT_FIRST_USER)
                            }
                        }
                        is GalleryMove.Consent -> if (move.result != null && moveOwner.attemptedGalleryConsent != move) {
                            moveOwner.attemptedGalleryConsent = move
                            startImport(move.batchId, mode = ImportStartMode.FINISH_MOVE, consent = move)
                        }
                        else -> moveOwner.attemptedGalleryConsent = null
                    }
                }
                var remaining by remember { mutableLongStateOf(0L) }
                LaunchedEffect(route, access.mode, security.resetToken, security.busy) {
                    if (route == EntryScreen.UNLOCK && access.mode.hasPin) {
                        while (true) {
                            remaining = security.remainingBlockMillis()
                            if (remaining == 0L) break
                            delay(minOf(1000L, remaining))
                        }
                    } else remaining = 0L
                }
                LaunchedEffect(route, access.mode, security.resetToken, foreground, security.biometricAvailable) {
                    if (route == EntryScreen.UNLOCK && foreground &&
                        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                        security.requestBiometric(automatic = true)) showPrompt()
                }
                val notices=remember{ArcanumNotices()}
                LaunchedEffect(route,foreground){if(route!=EntryScreen.CATALOG || !foreground)notices.clear()}
                CompositionLocalProvider(LocalArcanumNotices provides notices, LocalArcanumWindowSecure provides secureWindow) {
                Box(Modifier.fillMaxSize()) {
                SecuritySurface(access, setup, security.biometricAvailable && !security.promptCancelling, security.busy,
                    remaining, security.resetToken, security.error, actions,
                    unlockPromptWaiting = security.unlockPromptWaiting) {
                    // AccessManager publishes a successful PIN from its crypto worker
                    // before the foreground controller finishes the operation. Do not
                    // transiently mount a drawer/catalog between PIN and pending import.
                    // Keep the provider outside this wait so its saved navigation survives
                    // ordinary busy operations; active reauthorization owns its dialog.
                    if ((!foreground && security.hasImportDialog) || (security.busy && security.changeStage == ChangeStage.CLOSED)) {
                        Box(Modifier.fillMaxSize().safeDrawingPadding().testTag("catalog_waiting"),
                            contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.loading))
                        }
                    } else if (security.changeStage == ChangeStage.SELECT_NEW) {
                        if (foreground) NewAccessModeScreen(security, ::showPrompt) { prompt.cancelAuthentication() }
                    } else rootState.SaveableStateProvider("catalog") {
                        if (canUseImportUi()) {
                            MoveConfirmation(moveOwner, ::confirmMove, ::grantMoveWrite,
                                showMessage=!(queueOpen && moveOwner.target==null && moveOwner.messageBatch!=null))
                            diagnosticMessage?.let { message ->
                                LaunchedEffect(message) {
                                    notices.show(message,message.startsWith("Не удалось") || message.contains("недоступен"))
                                    diagnosticMessage=null
                                }
                            }
                        }
                        val request = importInbox.authorizedRequest(::canUseImportUi)
                        if (request != null) {
                            val documents = remember(request.id) { DocumentSources(this@MainActivity, ::canUseImportUi) }
                            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                                IncomingImportScreen(request, documents, ::canUseImportUi,
                                    onCancel = { importInbox.consume(request.id) },
                                    onAddFiles = { openAdditionalDocuments(request.id) },
                                    onConfirm = { sources, mode, temporaryUris -> confirmDocumentImport(request, sources, mode, temporaryUris) },
                                    catalog=arcanum.catalog,onConfirmSeries={sources,mode,uris,plan->confirmDocumentImport(request,sources,mode,uris,plan)},
                                    onAssignedBatchConfirm={sources,mode,uris,plan,policy,assignments->confirmDocumentImport(request,sources,mode,uris,plan,policy,assignments)})
                            }
                        } else if (canUseImportUi() && regrantInbox.ready != null) {
                            val pending = requireNotNull(regrantInbox.ready)
                            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                                RegrantImportScreen(pending, ::canUseImportUi,
                                    onCancel = { regrantInbox.clear() },
                                    onConfirm = { confirmRegrant(pending) })
                            }
                        } else if (canUseImportUi() && gallerySession != null) {
                            val session = requireNotNull(gallerySession)
                            val data = remember(session) { GallerySources(this@MainActivity, ::canUseImportUi) }
                            val thumbnails = remember(session) { GalleryThumbnailLoader(this@MainActivity, ::canUseImportUi) }
                            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                                GalleryPickerScreen(data, ::canUseImportUi, ::requestGalleryPermissions,
                                    onCancel = { gallerySession = null },
                                    onConfirm = { sources, mode -> confirmGalleryImport(session, sources, mode) },
                                    thumbnailLoader = thumbnails, permissionRevision = galleryPermissionRevision,draft=galleryDraftOwner.draft,
                                    catalog=arcanum.catalog,onConfirmSeries={sources,mode,plan->confirmGalleryImport(session,sources,mode,plan)},
                                    onRequestOriginal=::requestOriginalMedia,
                                    onAssignedBatchConfirm={sources,mode,plan,policy,assignments->confirmGalleryImport(session,sources,mode,plan,policy,assignments)})
                            }
                        } else if (canUseImportUi() && exportInbox.draft != null) {
                            ExportScreen(requireNotNull(exportInbox.draft), arcanum.catalog, ::canUseImportUi,
                                onChooseFolder = {
                                    if (canUseImportUi()) exportFolderLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                                    })
                                }, onClose = { exportInbox.clear() },onStartBatch=::startExport)
                        } else if (canUseImportUi() && queueOpen) {
                            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                                ImportQueueScreen(arcanum.catalog.importDao(), arcanum.importRuntime,
                                    initialBatch = queueBatch, isAuthorized = ::canUseImportUi,
                                    onClose = { queueOpen = false; queueBatch = null },
                                    onResume = ::resumeImport, onPause = ::pauseImport,
                                    onRetry = ::retryImport,
                                    onKeepBoth = ::keepBoth, onRegrant = ::openRegrant,
                                    onFinishMove = { row ->
                                        if (canUseImportUi() && moveOwner.reconciled && !moveOwner.busy && arcanum.galleryMove.state.value == null) {
                                            moveOwner.target = row
                                            if ((Uri.parse(row.sourceUri).authority == "media" && Build.VERSION.SDK_INT >= 30) ||
                                                (automaticMoveDocument(Uri.parse(row.sourceUri)) && AndroidMoveSources(this@MainActivity,SourceRemovalRoute.DOCUMENT).hasDocumentWrite(row.sourceUri))) confirmMove()
                                        }
                                    },
                                    onSkipMove = ::skipMove,onSkipDuplicate=::skipDuplicate,onCancelQueued=::cancelQueued,
                                    onRemainingDuplicates=::applyRemainingDuplicates,
                                    moveBusy=moveOwner.busy || galleryMove!=null,
                                    moveProgress=galleryMove?.progress ?: moveOwner.progress,
                                    onRetryMove={ batch ->
                                        val consent = arcanum.galleryMove.state.value as? GalleryMove.Consent
                                        if (consent?.batchId == batch && consent.result != null)
                                            startImport(batch, mode = ImportStartMode.FINISH_MOVE, consent = consent)
                                    },
                                    onPauseMove={ batch ->
                                        val move = arcanum.galleryMove.state.value
                                        if (canUseImportUi() && move?.batchId == batch &&
                                            (move is GalleryMove.Preparing || move is GalleryMove.Finishing))
                                            arcanum.importRuntime.requestStop(batch)
                                    },
                                    moveNotice=moveOwner.message.takeIf {moveOwner.target==null},
                                    moveNoticeBatch=moveOwner.messageBatch,
                                    onDismissMoveNotice={moveOwner.message=null;moveOwner.messageBatch=null},
                                    onBatchSelected={queueBatch=it},onContinueImport=::continueImport)
                            }
                        } else {
                            ArcanumRoot(arcanum.catalog,
                                securitySettings = {
                                    SecuritySettingsScreen(security, ::showPrompt, { prompt.cancelAuthentication() }, ::lockNow)
                                },
                                onLock = if (access.mode.isProtected) ::lockNow else null,
                                onImportFiles = if (canUseImportUi()) { { chooseSource = true } } else null,
                                onImportGallery = { if(canUseImportUi() && !importInbox.hasPending)gallerySession=java.util.UUID.randomUUID().toString() },
                                onImportDocuments = ::openDocuments,
                                onCatalogPermissions = ::requestCatalogPermissions,
                                onDiagnosticExport = { format ->
                                    if(canUseImportUi()) {
                                        val name=diagnosticFileName(format,BuildConfig.VERSION_NAME)
                                        try {
                                            when(format) {
                                                DiagnosticFormat.MARKDOWN -> diagnosticMarkdown.launch(name)
                                                DiagnosticFormat.JSON -> diagnosticJson.launch(name)
                                            }
                                        }catch(_:Exception){diagnosticMessage="Системный выбор файла недоступен"}
                                    }
                                },
                                importNotice = importNotice,
                                libraryAuthorized = ::canUseImportUi,
                                onExport = { ids -> if (canUseImportUi()) exportInbox.offer(ids) },
                                onShare = { ids -> if (canUseImportUi()) exportInbox.offer(ids,copyOnly=true) },
                                onExportSelection = { session,copy -> if(canUseImportUi())exportInbox.offerSelection(session,copy) },
                                onOpenImportBatch = { id -> if(canUseImportUi()){queueBatch=id;queueOpen=true} },
                                onOpenImportQueue = { if(canUseImportUi()){queueBatch=null;queueOpen=true} },
                                onOpenExportBatch = { id -> if(canUseImportUi())exportInbox.offerHistory(id) },
                                importPanel = if (canUseImportUi()) { {
                                    ImportCompactPanel(arcanum.catalog.importDao(), arcanum.importRuntime) {
                                        queueBatch = it; queueOpen = true
                                    }
                                } } else null)
                            if (chooseSource && canUseImportUi()) {
                                ArcanumAlertDialog(onDismissRequest = { chooseSource = false },
                                    title = { Text(stringResource(R.string.import_choose_source)) },
                                    text = { androidx.compose.foundation.layout.Column {
                                        TextButton(onClick = {
                                            chooseSource = false
                                            if (!importInbox.hasPending) gallerySession = java.util.UUID.randomUUID().toString()
                                        }, modifier = Modifier.fillMaxWidth().testTag("import_source_gallery")) {
                                            androidx.compose.material3.Icon(Icons.Outlined.PhotoLibrary,null)
                                            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                                            Text(stringResource(R.string.import_gallery))
                                        }
                                        TextButton(onClick = {
                                            chooseSource = false
                                            openDocuments()
                                        }, modifier = Modifier.fillMaxWidth().testTag("import_source_files")) {
                                            androidx.compose.material3.Icon(Icons.Outlined.FolderOpen,null)
                                            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                                            Text(stringResource(R.string.import_files))
                                        }
                                    } },
                                    confirmButton = {},
                                    dismissButton = { SecondaryAction(onClick = { chooseSource = false }) {
                                        Text(stringResource(R.string.import_cancel))
                                    } })
                            }
                        }
                    }
                }
                if(route==EntryScreen.CATALOG && canUseImportUi())ArcanumNoticeHost(notices)
                }
                }
            }
            }
        }
    }

    private fun moveCompletion() = MoveCompletion(arcanum.catalog, PrivateFileStore(this), ::canUseImportUi,
        { TransferAcceptance.EXTERNAL_SOURCE_REMOVAL },arcanum.diagnostics)

    private suspend fun skipMove(row: com.domenota.arcanum.database.ImportItemEntity) {
        if (!canUseImportUi() || !TransferAcceptance.EXTERNAL_SOURCE_REMOVAL ||
            moveOwner.busy || arcanum.galleryMove.state.value != null) throw ImportAccessDenied()
        val skipped = TransferCoordinator.consumer.withLock {
            if (!canUseImportUi()) throw ImportAccessDenied()
            check(arcanum.importRuntime.runs.value.none { it.batchId == row.batchId })
            arcanum.catalog.importDao().skipMoveRemoval(row.batchId, row.id) == 1
        }
        check(skipped) { "MOVE decision changed" }
        if (canUseImportUi()) {
            moveOwner.cancelTarget()
            resumeImport(row.batchId)
        }
    }

    private fun grantMoveWrite() {
        if (!canUseImportUi() || moveOwner.busy) return
        val row = moveOwner.target ?: return
        val uri = Uri.parse(row.sourceUri)
        if (!supportedMoveDocument(this,uri)) {
            moveOwner.message = "Этот источник не предоставляет поддерживаемый точный доступ для переноса. Оригинал сохранён."
            return
        }
        try {launchImportDialog("move_write"){moveWriteLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = row.mimeType
            putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        })}}catch(_:Exception){moveOwner.message="Не удалось открыть выбор исходника. Оригинал сохранён."}
    }

    private fun confirmMove() {
        if (!canUseImportUi() || moveOwner.busy || arcanum.galleryMove.state.value != null) return
        val row = moveOwner.target ?: return
        moveOwner.autoBatch=null
        moveOwner.messageBatch=null;moveOwner.message=null
        if (!TransferAcceptance.EXTERNAL_SOURCE_REMOVAL) {
            moveOwner.message = "Удаление исходников недоступно. Файлы сохранены."
            return
        }
        if (Build.VERSION.SDK_INT >= 30 && Uri.parse(row.sourceUri).authority == "media") {
            if (startImport(row.batchId, mode = ImportStartMode.PREPARE_MOVE)) moveOwner.target = null
            else moveOwner.message = "Не удалось запустить проверку переноса"
            return
        }
        moveOwner.busy = true
        moveOwner.progress=MoveProgress(row.batchId,"Проверка исходников",0,0)
        arcanum.diagnostics.record(DiagnosticArea.MOVE,DiagnosticEvent.MOVE_PREPARING,row.batchId)
        moveOwner.job = lifecycleScope.launch {
            try {
                if (!canUseImportUi()) throw ImportAccessDenied()
                val uri = Uri.parse(row.sourceUri)
                when {
                    supportedMoveDocument(this@MainActivity,uri) -> {
                        moveOwner.writeResult?.let { payload ->
                            require(payload.data == uri) { "SOURCE_URI_MISMATCH" }
                            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            require(payload.flags and flags == flags)
                            contentResolver.takePersistableUriPermission(uri, flags)
                            moveOwner.writeResult = null
                        }
                        val source = AndroidMoveSources(this@MainActivity, SourceRemovalRoute.DOCUMENT)
                        val (removed,total)=if(automaticMoveDocument(uri)) {
                            moveCompletion().completeDocumentBatch(row.batchId,source) { done,count ->
                                moveOwner.progress=MoveProgress(row.batchId,"Проверка и удаление",done,count)
                            }
                        } else {
                            // Third-party/remote provider: explicit one-item confirmation only.
                            // The same exact URI, revision, persisted rights, private copy and SHA
                            // are rechecked by MoveCompletion. No automatic batch deletion.
                            moveOwner.progress=MoveProgress(row.batchId,"Проверка исходника",0,1)
                            val ok=moveCompletion().completeDocument(row.id,source)
                            moveOwner.progress=MoveProgress(row.batchId,"Проверка завершена",1,1)
                            (if(ok)1 else 0) to 1
                        }
                        moveOwner.target=null
                        arcanum.diagnostics.record(DiagnosticArea.MOVE,DiagnosticEvent.MOVE_RESULT,row.batchId,removed.toLong(),total.toLong())
                        moveOwner.messageBatch=row.batchId
                        moveOwner.message=if(removed==total)null else "Перемещено: $removed из $total. При неподтверждённом результате проверьте исходник в провайдере. Копии в Аркануме сохранены."
                    }
                    else -> {
                        arcanum.diagnostics.record(DiagnosticArea.MOVE,DiagnosticEvent.MOVE_ROUTE_UNSUPPORTED,row.batchId)
                        moveOwner.messageBatch=row.batchId
                        moveOwner.target=null
                        moveOwner.message = "Источник не поддерживает безопасное удаление. Оригинал сохранён."
                    }
                }
            } catch (cancelled: CancellationException) {
                recoverAbandonedMove(row.batchId)
                throw cancelled
            }
            catch (_: Exception) {
                recoverAbandonedMove(row.batchId)
                moveOwner.message = "Не удалось доказать неизменность и права на исходник. Удаление не подтверждено; проверьте журнал и наличие исходника. Для SAF выберите тот же файл с правом записи. Оригинальные байты MediaStore могут требовать отдельного доступа к метаданным."
            } finally { moveOwner.busy = false; moveOwner.job = null;moveOwner.progress=null }
        }
    }

    /** No live Android request remains; preserve uncertainty, never retry removal automatically. */
    private suspend fun recoverAbandonedMove(batch: String)=withContext(NonCancellable) {
        try {
            TransferCoordinator.consumer.withLock {
                arcanum.catalog.sourceRemovalDao().recoverInterrupted(System.currentTimeMillis(), batch)
            }
            arcanum.diagnostics.record(DiagnosticArea.MOVE,DiagnosticEvent.MOVE_INTERRUPTED)
        }catch(_:Exception){moveOwner.reconciled=false}
        moveOwner.autoBatch=null
    }

    private fun launchImportDialog(kind:String,launch:()->Unit){
        check(canUseImportUi() && security.beginImportDialog(kind)){"IMPORT_DIALOG_UNAVAILABLE"}
        try {launch()}catch(error:Exception){security.cancelImportDialog(kind);throw error}
    }

    private fun canUseImportUi(): Boolean =
        ::security.isInitialized && security.foreground && !security.hasImportDialog && !security.busy &&
            security.changeStage == ChangeStage.CLOSED &&
            entryScreen(security.access.value, security.setup.value) == EntryScreen.CATALOG

    private fun canShowMoveConsent(): Boolean =
        moveConsentFocused && hasWindowFocus() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            !departingForBackground && isInteractive() && !isDeviceLocked() && canUseImportUi()

    private fun receiveMoveNotice(intent: Intent?): Boolean {
        val batch = MoveConsentNotice.batchFrom(intent) ?: return false
        moveOwner.pendingNoticeBatch = batch
        setIntent(Intent(this, MainActivity::class.java))
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (receiveMoveNotice(intent)) return
        if(security.hasImportDialog)security.invalidateSession()
        receiveShare(intent)
    }

    private fun receiveShare(payload: Intent?) {
        if (payload?.action != Intent.ACTION_SEND && payload?.action != Intent.ACTION_SEND_MULTIPLE) return
        if (payload == null) return
        // Never save incoming URI metadata in the Activity's retained intent.
        if (!importInbox.offerShare(payload)) importNotice = R.string.import_inbox_busy
        else {
            chooseSource = false
            gallerySession = null
            queueOpen = false
        }
        setIntent(Intent(this, MainActivity::class.java))
    }

    private fun requestOriginalMedia() {
        if(!canUseImportUi() || Build.VERSION.SDK_INT<29)return
        expectedPermissionDeparture=true
        try {launchImportDialog("gallery_permission"){galleryPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_MEDIA_LOCATION))}}
        catch(_: Exception){expectedPermissionDeparture=false;importNotice=R.string.import_picker_failed}
    }

    private fun requestCatalogPermissions() {
        if(!canUseImportUi() || catalogPermissionInFlight || catalogPermissionStep!=0)return
        catalogPermissionStep=1
    }

    /** Single user-initiated pass; never loops on denial. Each next step needs
     * the live foreground authorization gate and a resumed Activity. */
    private fun advanceCatalogPermissions() {
        if(!canUseImportUi() || catalogPermissionInFlight ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return
        fun granted(permission:String)=ContextCompat.checkSelfPermission(this,permission)==PackageManager.PERMISSION_GRANTED
        fun request(permissions:List<String>) {
            if(permissions.isEmpty()){catalogPermissionStep++;return}
            catalogPermissionInFlight=true;expectedPermissionDeparture=true
            launchImportDialog("catalog_permission"){catalogPermissionLauncher.launch(permissions.toTypedArray())}
        }
        fun settings(intent:Intent) {
            catalogPermissionInFlight=true;expectedPermissionDeparture=true
            catalogSettingsLauncher.launch(intent)
        }
        try {
            when(catalogPermissionStep) {
                1 -> request(if(Build.VERSION.SDK_INT>=33)buildList {
                    if(!granted(Manifest.permission.READ_MEDIA_IMAGES) || !granted(Manifest.permission.READ_MEDIA_VIDEO)) {
                        add(Manifest.permission.READ_MEDIA_IMAGES);add(Manifest.permission.READ_MEDIA_VIDEO)
                        if(Build.VERSION.SDK_INT>=34)add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                    }
                }else listOf(Manifest.permission.READ_EXTERNAL_STORAGE).filterNot(::granted))
                2 -> request(if(Build.VERSION.SDK_INT>=33)listOf(Manifest.permission.POST_NOTIFICATIONS).filterNot(::granted) else emptyList())
                3 -> request(if(Build.VERSION.SDK_INT>=29 && !hasOriginalMediaAccess(this))
                    listOf(Manifest.permission.ACCESS_MEDIA_LOCATION) else emptyList())
                4 -> if(Build.VERSION.SDK_INT>=31 && !android.provider.MediaStore.canManageMedia(this))
                    settings(Intent(android.provider.Settings.ACTION_REQUEST_MANAGE_MEDIA,Uri.parse("package:"+packageName)))
                    else catalogPermissionStep++
                5 -> if(!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName))
                    settings(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    else catalogPermissionStep++
                else -> catalogPermissionStep=0
            }
        }catch(_:Exception){
            expectedPermissionDeparture=false;catalogPermissionInFlight=false
            arcanum.diagnostics.record(DiagnosticArea.PERMISSION,DiagnosticEvent.PERMISSION_DENIED,value=catalogPermissionStep.toLong())
            catalogPermissionStep=0
            importNotice=R.string.import_picker_failed
        }
    }

    private fun requestGalleryPermissions() {
        if (!canUseImportUi()) return
        val permissions = if (Build.VERSION.SDK_INT >= 33) buildList {
            add(Manifest.permission.READ_MEDIA_IMAGES)
            add(Manifest.permission.READ_MEDIA_VIDEO)
            if (Build.VERSION.SDK_INT >= 34) add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        } else listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        expectedPermissionDeparture = true
        try { launchImportDialog("gallery_permission"){galleryPermissionLauncher.launch(permissions.toTypedArray())} }
        catch (_: Exception) {
            expectedPermissionDeparture = false
            importNotice = R.string.import_picker_failed
        }
    }

    private fun continueImport() {
        if (!canUseImportUi() || importInbox.hasPending || moveOwner.busy || arcanum.galleryMove.state.value != null) return
        moveOwner.message = null
        moveOwner.messageBatch = null
        // Keep the completed queue underneath the picker. Cancelling returns to it.
        when (moveOwner.continueImportSource(queueBatch)) {
            ContinueImportSource.FILES -> openDocuments()
            ContinueImportSource.GALLERY -> gallerySession = java.util.UUID.randomUUID().toString()
            null -> { // Older history and external shares have no known picker.
                queueOpen = false
                queueBatch = null
                chooseSource = true
            }
        }
    }

    private fun openDocuments() {
        if (!canUseImportUi() || importInbox.hasPending) return
        importNotice = null
        // Only this matching system result can resume the existing foreground session.
        try { launchImportDialog("documents"){documentLauncher.launch(documentPickerIntent(allowMoveWrite=TransferAcceptance.EXTERNAL_SOURCE_REMOVAL))} }
        catch (_: Exception) { importNotice = R.string.import_picker_failed }
    }

    private fun openAdditionalDocuments(requestId: String): Boolean {
        if (!importInbox.beginAdditionalDocuments(requestId, ::canUseImportUi)) return false
        return try {
            launchImportDialog("additional_documents"){additionalDocumentLauncher.launch(documentPickerIntent(allowMoveWrite=TransferAcceptance.EXTERNAL_SOURCE_REMOVAL))}
            true
        } catch (_: Exception) {
            importInbox.finishAdditionalDocuments(null)
            false
        }
    }

    private suspend fun confirmDocumentImport(request: IncomingImport, sources: List<ImportSource>,
                                               mode: com.domenota.arcanum.database.ImportMode, temporaryUris: Set<String>,
                                               series: com.domenota.arcanum.database.ImportSeriesPlan?=null,
                                               policy:ImportDuplicatePolicy=ImportDuplicatePolicy.ASK,assignments:ImportAssignments=ImportAssignments()) {
        val selectedUris = sources.mapTo(hashSetOf()) { it.uri }
        require(selectedUris.containsAll(temporaryUris))
        if (importInbox.authorizedRequest(::canUseImportUi)?.id != request.id) throw ImportAccessDenied()
        val app = application as ArcanumApplication
        if(mode==com.domenota.arcanum.database.ImportMode.MOVE && TransferAcceptance.EXTERNAL_SOURCE_REMOVAL)
            request.persistConfirmedMoveWrites(this,selectedUris,::canUseImportUi)
        if(!canUseImportUi())throw ImportAccessDenied()
        ImportPolicyStore(app).record(request.id,policy)
        val batch = ImportSelectionQueue(app.catalog.importDao(), ::canUseImportUi)
            .enqueue(sources, mode, requestId = request.id,series=series,assignments=assignments)
        // No suspension between consuming the durable request and issuing the run.
        // On cancellation during the transaction the request can replay idempotently.
        if (!importInbox.consume(request.id)) return
        moveOwner.rememberImportSource(batch, if (request.kind == IncomingImportKind.DOCUMENTS) ContinueImportSource.FILES else null)
        queueBatch = batch
        queueOpen = true
        moveOwner.autoBatch=if(mode==com.domenota.arcanum.database.ImportMode.MOVE)batch else null
        startImport(batch, temporaryUris)
    }

    private suspend fun confirmGalleryImport(session: String, sources: List<ImportSource>,
                                              mode: com.domenota.arcanum.database.ImportMode,series: com.domenota.arcanum.database.ImportSeriesPlan?=null,
                                               policy:ImportDuplicatePolicy=ImportDuplicatePolicy.ASK,assignments:ImportAssignments=ImportAssignments()) {
        if (!canUseImportUi() || gallerySession != session || importInbox.hasPending) throw ImportAccessDenied()
        val selection = ConfirmedGalleryImport(sources, mode, series, policy, assignments)
        if (!startImport(session, mode = ImportStartMode.GALLERY, gallery = selection)) throw ImportAccessDenied()
        moveOwner.autoBatch = null
        moveOwner.rememberImportSource(session, ContinueImportSource.GALLERY)
        gallerySession = null
        queueBatch = session
        queueOpen = true
    }

    private suspend fun pauseImport(batch: String) {
        if (!canUseImportUi()) throw ImportAccessDenied()
        arcanum.importPermits.revokeBatch(batch)
        arcanum.catalog.importDao().pauseBatch(batch)
    }

    private suspend fun resumeImport(batch: String) {
        if (!canUseImportUi()) throw ImportAccessDenied()
        if (arcanum.importRuntime.runs.value.any { it.batchId == batch }) return
        val dao = arcanum.catalog.importDao()
        val existing = requireNotNull(dao.batch(batch))
        if (!canUseImportUi()) throw ImportAccessDenied()
        if (existing.runState == "PAUSED") dao.resumeBatch(batch)
        if (!canUseImportUi()) throw ImportAccessDenied()
        if (moveOwner.continueImportSource(batch) == ContinueImportSource.GALLERY) {
            startImport(batch, mode = ImportStartMode.RESUME_GALLERY)
        } else {
            if (existing.mode == "MOVE" && TransferAcceptance.EXTERNAL_SOURCE_REMOVAL) moveOwner.autoBatch = batch
            startImport(batch)
        }
    }

    private suspend fun retryImport(batch: String, item: String) {
        if (!canUseImportUi() || arcanum.importRuntime.runs.value.any { it.batchId == batch }) return
        if (arcanum.catalog.importDao().retrySelectedFailure(batch, item) && canUseImportUi()) {
            resumeImport(batch)
        }
    }

    private suspend fun cancelQueued(batch: String) {
        if(!canUseImportUi())throw ImportAccessDenied()
        arcanum.importPermits.revokeBatch(batch)
        TransferCoordinator.consumer.withLock {
            if(!canUseImportUi())throw ImportAccessDenied()
            check(arcanum.importRuntime.runs.value.none {it.batchId==batch})
            val dao=arcanum.catalog.importDao()
            dao.pauseBatch(batch)
            dao.cancelQueued(batch)
        }
    }

    private suspend fun applyRemainingDuplicates(expected:com.domenota.arcanum.database.ImportItemEntity,policy:ImportDuplicatePolicy) {
        if(!canUseImportUi())throw ImportAccessDenied()
        check(arcanum.importRuntime.runs.value.none{it.batchId==expected.batchId})
        val dao=arcanum.catalog.importDao()
        TransferCoordinator.consumer.withLock {
            if(!canUseImportUi())throw ImportAccessDenied()
            check(dao.item(expected.id)==expected && expected.state in setOf("DUPLICATE_PENDING","DUPLICATE_SKIPPING"))
            check(dao.batch(expected.batchId)?.runState=="READY")
            if(policy==ImportDuplicatePolicy.SKIP)check(TransferAcceptance.PRIVATE_SOURCE_REMOVAL)
            ImportPolicyStore(arcanum).applyRemaining(expected.batchId,policy)
        }
        if(canUseImportUi())resumeImport(expected.batchId)
    }

    private suspend fun skipDuplicate(expected: com.domenota.arcanum.database.ImportItemEntity) {
        DuplicateSkipCoordinator(arcanum.catalog,PrivateFileStore(this),::canUseImportUi).skip(expected)
        if(canUseImportUi())resumeImport(expected.batchId)
    }

    private suspend fun keepBoth(expected: com.domenota.arcanum.database.ImportItemEntity) {
        if (!canUseImportUi()) throw ImportAccessDenied()
        TransferCoordinator(arcanum.catalog.importDao(),
            PrivateImportFiles(com.domenota.arcanum.storage.PrivateFileStore(arcanum)),
            ::canUseImportUi).keepBothDuplicate(expected)
        if(canUseImportUi())resumeImport(expected.batchId)
    }

    private fun openRegrant(item: com.domenota.arcanum.database.ImportItemEntity) {
        if (!canUseImportUi() || !regrantInbox.begin(item)) return
        queueBatch = item.batchId
        queueOpen = true
        try {
            launchImportDialog("regrant"){regrantLauncher.launch(documentPickerIntent().apply {
                type = item.mimeType
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
            })}
        } catch (_: Exception) {
            regrantInbox.clear()
            importNotice = R.string.import_picker_failed
        }
    }

    private suspend fun confirmRegrant(pending: RegrantResult) {
        if (!canUseImportUi() || regrantInbox.ready !== pending) throw ImportAccessDenied()
        val dao = arcanum.catalog.importDao()
        check(dao.item(pending.item.id) == pending.item) { "Queue item changed" }
        check(regrantMatchesUri(pending.item, pending.payload))
        val resolved = DocumentSources(this, ::canUseImportUi).readResult(pending.payload)
        check(resolved.rejected.isEmpty() && resolved.accepted.size == 1 &&
            regrantMatchesMetadata(pending.item, resolved.accepted.single()))
        if (!canUseImportUi()) throw ImportAccessDenied()
        check(dao.item(pending.item.id) == pending.item)
        // Do not change URI, expected fingerprint, state or issue a new run.
        // User explicitly retries the existing row after checking the new grant.
        regrantInbox.clear()
        queueBatch = pending.item.batchId
        queueOpen = true
    }

    private fun startExport(batch: String) {
        val app=arcanum
        if(!canUseImportUi() || app.exportRuntime.runs.value.isNotEmpty())return
        val permit=security.authorizeImport(batch,app.exportPermits)
        if(permit==null){app.exportRuntime.report(batch,"EXPORT_AUTH_REQUIRED");return}
        try {
            ContextCompat.startForegroundService(this,Intent(this,ExportService::class.java)
                .setAction(ExportService.ACTION_RUN)
                .putExtra(ExportService.EXTRA_BATCH,batch)
                .putExtra(ExportService.EXTRA_PERMIT,permit))
        }catch(_: Exception){
            app.exportPermits.revokeBatch(batch)
            app.exportRuntime.report(batch,"FOREGROUND_START_DENIED")
        }
    }

    private fun startImport(
        batch: String,
        temporaryReadUris: Set<String> = emptySet(),
        mode: ImportStartMode = ImportStartMode.QUEUE,
        gallery: ConfirmedGalleryImport? = null,
        consent: GalleryMove.Consent? = null,
    ): Boolean {
        val app = arcanum
        if(!app.importRuntime.beginStart(batch))return false
        val permit = if (canUseImportUi()) security.authorizeImport(batch, app.importPermits) else null
        if (permit == null) {
            app.importRuntime.report(batch,"IMPORT_AUTH_REQUIRED")
            if (gallery == null) importNotice = R.string.import_queue_saved_not_started
            return false
        }
        val pendingGallery = gallery?.let { batch to it }
        try {
            if (pendingGallery != null) check(app.confirmedGallery.compareAndSet(null, pendingGallery))
            val command = Intent(this, ImportService::class.java)
                .setAction(ImportService.ACTION_RUN)
                .putExtra(ImportService.EXTRA_BATCH, batch)
                .putExtra(ImportService.EXTRA_PERMIT, permit)
                .putExtra(ImportService.EXTRA_MODE, mode.name)
            consent?.grantTo(command)
            // Give the service its own temporary READ lease. Rebuild from the
            // explicitly confirmed sources, never forward untrusted nested clips,
            // source labels or incoming WRITE/PREFIX/PERSISTABLE flags.
            val uris = temporaryReadUris.map { value ->
                Uri.parse(value).also {
                    require(it.scheme == ContentResolver.SCHEME_CONTENT && !it.authority.isNullOrBlank())
                }
            }
            if (uris.isNotEmpty()) {
                command.clipData = ClipData.newRawUri("", uris.first()).apply {
                    uris.drop(1).forEach { addItem(ClipData.Item(it)) }
                }
                command.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ContextCompat.startForegroundService(this, command)
            if (pendingGallery != null) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (app.confirmedGallery.compareAndSet(pendingGallery, null)) app.importRuntime.expireStarts()
            }, 60_001L)
            if (gallery == null) importNotice = R.string.import_queue_saved
            return true
        } catch (_: Exception) {
            if (pendingGallery != null) app.confirmedGallery.compareAndSet(pendingGallery, null)
            app.importPermits.revokeBatch(batch)
            app.importRuntime.report(batch, "FOREGROUND_START_DENIED")
            if (gallery == null) importNotice = R.string.import_queue_saved_not_started
            return false
        }
    }

    private fun isInteractive() = getSystemService(PowerManager::class.java).isInteractive
    private fun isDeviceLocked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun lockForScreenOff() {
        catalogPermissionStep=0
        chooseSource = false
        gallerySession = null
        wakeReadinessPending = true
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (security.screenOff() && ::prompt.isInitialized) prompt.cancelAuthentication()
    }

    /**
     * Restore input readiness only. For protected modes, enterForeground never
     * authenticates a PIN or biometric challenge; screenOff already revoked them.
     * The OS broadcast is a hint, not proof: inspect the actual window and device.
     */
    private fun restoreWakeReadiness() {
        if (!::security.isInitialized || !wakeReadinessPending || departingForBackground ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            !hasWindowFocus() || !isInteractive() || isDeviceLocked()) return
        security.enterForeground(true)
        wakeReadinessPending = false
    }

    private fun refreshForeground() {
        if (!isInteractive() || isDeviceLocked()) {
            if (!wakeReadinessPending) lockForScreenOff()
            return
        }
        if (wakeReadinessPending) restoreWakeReadiness()
        else security.enterForeground(true)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        moveConsentFocused = hasFocus && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (hasFocus) restoreWakeReadiness()
    }

    override fun onStart() {
        super.onStart()
        if(!security.hasImportDialog)refreshForeground()
    }

    override fun onResume() {
        super.onResume()
        departingForBackground = false
        windowForeground = true
        expectedPermissionDeparture = false
        security.finishImportDialogResume()
        refreshForeground()
    }

    override fun onPause(){
        windowForeground = false
        moveConsentFocused = false
        applyPrivacy(security.options, false, authorized = false)
        if(security.suspendForImportDialog(userLeave=false)){
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            departingForBackground=true
        }
        super.onPause()
    }

    override fun onPostResume() {
        super.onPostResume()
        catalogPermissionResume++
        if (security.requestBiometric(automatic = true)) showPrompt()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if(security.suspendForImportDialog(userLeave=true)){
            expectedPermissionDeparture=false
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            departingForBackground=true
            return
        }
        // Android also sets userLeaving for our own permission Activity.
        // Consume only its expected launch; a later HOME still follows the gate.
        if (expectedPermissionDeparture) {
            expectedPermissionDeparture = false
            return
        }
        // HOME can resume before Android delivers onStop.
        departingForBackground = true
        leaveForeground()
    }

    private fun leaveForeground() {
        if (!::security.isInitialized) return
        chooseSource = false
        // Unconfirmed gallery drafts remain only in the Activity ViewModel.
        // The authorized route is removed; all source permissions are revalidated on return.
        if (security.options.hideRecents || security.options.blockScreenshots) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (security.leaveForeground() && ::prompt.isInitialized) prompt.cancelAuthentication()
        applyPrivacy(security.options, false,
            entryScreen(security.access.value, security.setup.value) == EntryScreen.CATALOG)
    }

    override fun onStop() {
        departingForBackground = true
        expectedPermissionDeparture = false
        // Rotation retains the VM. A prior user-leave hint keeps the original
        // deadline: leaveForeground is idempotent until the next resume.
        if (!isChangingConfigurations && !security.suspendForImportDialog(userLeave=false)) leaveForeground()
        else if(security.hasImportDialog)window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onStop()
    }

    override fun onDestroy() {
        if (receiverRegistered) unregisterReceiver(screenPowerReceiver)
        super.onDestroy()
    }

    private fun lockNow() {
        catalogPermissionStep=0
        chooseSource = false
        gallerySession = null
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        arcanum.diagnostics.record(DiagnosticArea.SECURITY,DiagnosticEvent.SCREEN_LOCKED,verbose=true)
        if (security.manualLock()) prompt.cancelAuthentication()
    }

    private fun applyPrivacy(options: SecurityOptions, foreground: Boolean, authorized: Boolean) {
        if (SecurityPolicy.secureWindow(options.blockScreenshots, options.hideRecents, foreground, authorized)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!options.hideRecents && authorized)
    }

    private fun showPrompt() {
        try {
            prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.security_prompt_title))
                .setSubtitle(getString(R.string.security_unlock_description))
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText(getString(R.string.security_cancel))
                .build())
        } catch (_: Exception) {
            security.biometricEnded(showError = true)
        }
    }

    private fun requestSetupPermissions() {
        if (!security.beginPermissions()) return
        val requested = buildList {
            if (Build.VERSION.SDK_INT >= 33) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
                add(Manifest.permission.READ_MEDIA_VIDEO)
                if (Build.VERSION.SDK_INT >= 34) add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (requested.isEmpty()) {
            expectedPermissionDeparture = false
            security.permissionsEnded()
        } else {
            expectedPermissionDeparture = true
            try { permissionLauncher.launch(requested.toTypedArray()) }
            catch (_: Exception) {
                expectedPermissionDeparture = false
                security.permissionsEnded(failed = true)
            }
        }
    }
}

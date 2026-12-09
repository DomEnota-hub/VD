package com.domenota.arcanum

// Retained protected playback/zoom core adapted from ML MediaViewerScreen.kt @ 7f72377bd6c7be8d2264d8825a19350246047de5.
// Gallery chrome and approved PNG assets: ML 1.7.250 @ 38ced7faf658e82b8f486090f504bbda9804d592.
// Arcanum uses private-file data source, authorization, catalog watch/resume and the
// audited AppSlider in GalleryVideoChrome. No floating/external publication.
// No music search, editors, crop, passport or temporal markers.
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.NumberPicker
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings as SettingsIcon
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.window.DialogWindowProvider
import androidx.media3.datasource.FileDataSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.database.CatalogDatabase
import kotlinx.coroutines.CancellationException


@OptIn(UnstableApi::class)
@Composable
internal fun LocalVideoPlayer(
    item: MediaEntity,
    authorized: () -> Boolean,
    catalog: CatalogDatabase,
    onPosition: (Long, Long) -> Unit,
    playOnOpen: Boolean = false,
    onAutoNext: (() -> Unit)? = null,
    uri: Uri,
    fullscreen: Boolean,
    controlsLocked: Boolean,
    onControlsLockedChange: (Boolean) -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
    onVideoOrientation: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    galleryPagingEnabled: Boolean = false,
    onControlsVisibilityChanged: (Boolean) -> Unit = {},
    onPreviousVideo: ((Boolean) -> Unit)? = null,
    onNextVideo: ((Boolean) -> Unit)? = null,
    repeatOne: Boolean = false,
    requestedSpeed: Float = 1f,
    onAudioTrackCountChanged: (Int) -> Unit = {},
    galleryCommand: Pair<Int,String>? = null,
    menuOpen: Boolean = false,
    galleryChromeState:MutableState<Boolean>?=null,
    galleryChromeOpacity:()->Float={1f},
    onGallerySwipe:((Int)->Unit)?=null,
    onPlaybackGestureOwnershipChanged:(Boolean)->Unit={},
    coverRequest:Pair<Int,String>?=null,
    onCoverPosition:(Long)->Unit={},
    onFirstFrameReady:(Boolean)->Unit={}
) {
    val context = LocalContext.current
    val diagnostics=(context.applicationContext as? ArcanumApplication)?.diagnostics
    val latestPosition by rememberUpdatedState(onPosition)
    val latestAutoNext by rememberUpdatedState(onAutoNext)
    val itemId = item.id
    if (!authorized()) return
    val preferences = remember(context) { context.getSharedPreferences("viewer_options", Context.MODE_PRIVATE) }
    val seekIncrementMs = remember { preferences.getInt("seek_seconds",10).takeIf { it in listOf(5,10,15,30) }?.times(1000L) ?: 10000L }
    val controllerTimeout = remember { preferences.getInt("hide_seconds",3).takeIf { it in listOf(3,5,10) }?.times(1000) ?: VideoPlayerUiPolicy.NATIVE_CONTROLLER_TIMEOUT_MS }
    val gestureThresholdPx = with(LocalDensity.current) { 24.dp.toPx() }
    val playButtonHalfPx = with(LocalDensity.current) { 32.dp.toPx() }
    val toolbarHalfPx = with(LocalDensity.current) { 20.dp.toPx() }
    var timelineTop by remember { mutableStateOf<Float?>(null) }
    var timelineCenter by remember { mutableStateOf<Offset?>(null) }
    var timelineSize by remember { mutableStateOf(IntSize.Zero) }
    var timelinePosition by remember(uri) { mutableStateOf(0L) }
    var timelineDrag by remember(uri) { mutableStateOf<Long?>(null) }
    var videoViewportSize by remember { mutableStateOf(IntSize.Zero) }
    var gestureOrigin by remember { mutableStateOf(Offset.Zero) }
    var toolbarCenterY by remember { mutableStateOf<Float?>(null) }
    var nativePlayCenter by remember { mutableStateOf<Offset?>(null) }
    var videoResizeMode by rememberSaveable { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var forcedAspectRatio by rememberSaveable { mutableStateOf<Float?>(null) }
    var sourceAspectRatio by remember { mutableStateOf(0f) }
    var aspectFeedback by remember { mutableStateOf<String?>(null) }
    var aspectFeedbackRequest by remember { mutableStateOf(0L) }
    var aspectPanelOpen by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(aspectPanelOpen) { aspectPanelOpen = false }
    val aspectModes = listOf(
        "Вписать" to AspectRatioFrameLayout.RESIZE_MODE_FIT,
        "Заполнить с обрезкой" to AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        "Растянуть" to AspectRatioFrameLayout.RESIZE_MODE_FILL,
    )
    val lifecycleOwner = LocalLifecycleOwner.current
    var playbackError by remember(uri) { mutableStateOf<PlaybackException?>(null) }
    var retryGeneration by remember(uri) { mutableStateOf(0) }
    var seekFeedback by remember(uri) { mutableStateOf(SeekFeedbackState()) }
    var adjustmentFeedback by remember(uri) { mutableStateOf<String?>(null) }
    var adjustmentActive by remember(uri) { mutableStateOf(false) }
    var showTimePicker by remember(uri) { mutableStateOf(false) }
    var showPlayerSettings by remember(uri) { mutableStateOf(false) }
    var playableDurationMs by remember(uri) { mutableStateOf(0L) }
    var isPlaying by remember(uri) { mutableStateOf(false) }
    var playbackSpeed by remember(uri) { mutableStateOf(1f) }
    var playbackEnded by remember(uri) { mutableStateOf(false) }
    var scrubPositionMs by remember(uri) { mutableStateOf<Long?>(null) }
    val gestureScrubbing = scrubPositionMs != null
    val localChromeState=remember(uri) { mutableStateOf(true) }
    var chromeVisible by (galleryChromeState ?: localChromeState)
    var unlockVisible by remember(uri) { mutableStateOf(false) }
    var controlRevision by remember(uri) { mutableStateOf(0) }
    var timelineDragging by remember(uri) {mutableStateOf(false)}
    var trackCount by remember(uri) { mutableStateOf(0) }
    var showTracks by remember(uri) { mutableStateOf(false) }
    val liveVisibility by rememberUpdatedState(onControlsVisibilityChanged)
    val liveGallerySwipe by rememberUpdatedState(onGallerySwipe)
    val liveTrackCount by rememberUpdatedState(onAudioTrackCountChanged)
    LaunchedEffect(chromeVisible,controlsLocked) { liveVisibility(chromeVisible && !controlsLocked) }
    LaunchedEffect(isPlaying,chromeVisible,controlsLocked,controlRevision,menuOpen,aspectPanelOpen,showTracks,showTimePicker,timelineDragging,gestureScrubbing) {
        if(isPlaying && chromeVisible && !controlsLocked && !menuOpen && !aspectPanelOpen && !showTracks && !showTimePicker && !timelineDragging && !gestureScrubbing) {
            delay(controllerTimeout.toLong())
            chromeVisible=false
        }
    }
    val playerHost = remember(uri, retryGeneration) { arrayOfNulls<NativeVideoHost>(1) }
    val activity = remember(context) { context.findMlViewerActivity() }
    val playerWindow = (LocalView.current.parent as? DialogWindowProvider)?.window ?: activity?.window
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    DisposableEffect(playerWindow, uri) {
        val originalBrightness = playerWindow?.attributes?.screenBrightness
        onDispose {
            if (originalBrightness != null && playerWindow != null) playerWindow.attributes =
                playerWindow.attributes.apply { screenBrightness = originalBrightness }
        }
    }

    val playerStarted=remember(uri,retryGeneration){android.os.SystemClock.elapsedRealtime()}
    val player = remember(uri, retryGeneration) {
        val savedPosition = mlResumePosition(item.positionMs, item.durationMs ?: 0L, item.trashedAt != null)
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
            // Keep the private-storage transport; never fall back to network/playlist sources.
            setMediaSource(ProgressiveMediaSource.Factory(FileDataSource.Factory()).createMediaSource(MediaItem.fromUri(uri)))
            if (savedPosition > 0L) seekTo(savedPosition)
            diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.PLAYER_SOURCE_SET,durationMs=android.os.SystemClock.elapsedRealtime()-playerStarted,verbose=true)
            playWhenReady = playOnOpen && authorized()
            // NativeVideoHost prepares only after the actual surface has been laid out.
        }
    }
    fun playbackOwnsGestures()=VideoGesturePolicy.playbackOwnsGestures(player.playWhenReady,player.playbackState in setOf(Player.STATE_READY,Player.STATE_BUFFERING),player.playerError!=null)
    var playbackGestureActive by remember(player){mutableStateOf(playbackOwnsGestures())}
    val ownershipCallback by rememberUpdatedState(onPlaybackGestureOwnershipChanged)
    val frameCallback by rememberUpdatedState(onFirstFrameReady)
    var firstFrameRendered by remember(player){mutableStateOf(false)}
    var openingTimedOut by remember(player){mutableStateOf(false)}
    LaunchedEffect(player,firstFrameRendered,playbackError){
        if(!firstFrameRendered && playbackError==null){
            delay(20000L)
            if(authorized() && !firstFrameRendered && playbackError==null){openingTimedOut=true;player.pause();diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_OPEN_TIMEOUT)}
        }
    }
    val coverCallback by rememberUpdatedState(onCoverPosition)
    val holdSpeed=remember(player){VideoHoldSpeedSession()}
    var holdSpeedVisible by remember(player){mutableStateOf(false)}
    fun endHoldSpeed(){try{runCatching{holdSpeed.end(player::setPlaybackSpeed)}}finally{holdSpeedVisible=false}}
    fun beginHoldSpeed():Boolean {
        if(!authorized() || controlsLocked || playbackError!=null || playbackEnded || !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !player.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH))return false
        return runCatching{holdSpeed.begin(player.playbackParameters.speed,player.isPlaying,player::setPlaybackSpeed).also{holdSpeedVisible=it}}.getOrDefault(false)
    }
    LaunchedEffect(player,controlsLocked,fullscreen,videoViewportSize,aspectPanelOpen,showTimePicker,showTracks){endHoldSpeed()}
    LaunchedEffect(player,playbackGestureActive){ownershipCallback(playbackGestureActive);if(!playbackGestureActive){scrubPositionMs=null;endHoldSpeed()}}
    LaunchedEffect(coverRequest){if(coverRequest!=null && authorized()){endHoldSpeed();player.pause();coverCallback(player.currentPosition.coerceAtLeast(0L))}}
    LaunchedEffect(player,repeatOne) { player.repeatMode=if(repeatOne)Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }
    LaunchedEffect(player,requestedSpeed) { if(authorized())player.setPlaybackSpeed(requestedSpeed) }
    LaunchedEffect(galleryCommand) {
        if(authorized())when(galleryCommand?.second) {
            "aspect" -> aspectPanelOpen=true
            "time" -> if(playableDurationMs>0)showTimePicker=true
            "tracks" -> if(trackCount>=2)showTracks=true
            else -> Unit
        }
    }
    var discontinuity by remember(player) { mutableStateOf(0) }
    val seekTrace=remember(player){LocalSeekTrace()}
    var pendingSeek by remember(player){mutableStateOf<Long?>(null)}
    fun requestSeek(target:Long,precise:Boolean=false){
        if(!authorized() || player.duration<=0L || !player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))return
        val next=target.coerceIn(0L,player.duration)
        val stamp=android.os.SystemClock.elapsedRealtime()
        val request=seekTrace.begin(next,stamp,precise)
        pendingSeek=next;timelinePosition=next
        diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_SEEK_REQUEST,batch=request.id,verbose=true)
        // Bounded sync tolerance for gestures; explicit time dialog remains exact.
        player.setSeekParameters(if(precise)SeekParameters.EXACT else SeekParameters(750_000L,750_000L))
        player.seekTo(next)
    }
    DisposableEffect(player, lifecycleOwner, itemId) {
        frameCallback(false)
        fun updateTracks(tracks: androidx.media3.common.Tracks) {
            trackCount=tracks.groups.filter {it.type==C.TRACK_TYPE_AUDIO}.sumOf {group -> (0 until group.length).count {group.isTrackSupported(it)}}
            liveTrackCount(trackCount)
            if(trackCount<2)showTracks=false
        }
        updateTracks(player.currentTracks)
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame(){if(authorized()){
                firstFrameRendered=true;openingTimedOut=false;frameCallback(true)
                seekTrace.frame(android.os.SystemClock.elapsedRealtime())?.let{sample->diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_SEEK_FRAME,batch=sample.id,durationMs=sample.elapsedMs,verbose=true);pendingSeek=null;timelinePosition=player.currentPosition.coerceAtLeast(0L)}
            }}
            override fun onEvents(player:Player,events:Player.Events){playbackGestureActive=playbackOwnsGestures()}
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) { updateTracks(tracks) }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                discontinuity++
                if(authorized() && reason==Player.DISCONTINUITY_REASON_SEEK){
                    seekTrace.discontinuity(newPosition.positionMs,android.os.SystemClock.elapsedRealtime())?.let{sample->diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_SEEK_DISCONTINUITY,batch=sample.id,durationMs=sample.elapsedMs,verbose=true)}
                }
            }
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackParametersChanged(parameters: androidx.media3.common.PlaybackParameters) {
                playbackSpeed = parameters.speed
            }

            override fun onPlayerError(error: PlaybackException) {
                playbackError = error
                diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_FAILED,value=error.errorCode.toLong())
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    sourceAspectRatio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                    val rotatedLandscape = videoSize.width.toFloat() / videoSize.height > 1.05f
                    onVideoOrientation(rotatedLandscape)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                playableDurationMs = player.duration.coerceAtLeast(0L)
                if (playbackState == Player.STATE_ENDED) {
                    playbackEnded = true
                    chromeVisible = true
                    if (authorized() && item.trashedAt == null && playableDurationMs > 0L) latestPosition(0L, playableDurationMs)
                } else if (playbackState == Player.STATE_READY) {
                    if(authorized()){
                        diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_READY,durationMs=android.os.SystemClock.elapsedRealtime()-playerStarted,verbose=true)
                        seekTrace.ready(android.os.SystemClock.elapsedRealtime())?.let{sample->diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_SEEK_READY,batch=sample.id,durationMs=sample.elapsedMs,verbose=true)}
                    }
                    playbackEnded = false

                }
            }
        }
        player.addListener(listener)

        fun savePosition() {
            val duration = player.duration
            if (authorized() && item.trashedAt == null && duration > 0L) {
                val position = if (player.playbackState == Player.STATE_ENDED) 0L else
                    mlResumePosition(player.currentPosition, duration, false)
                latestPosition(position, duration)
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    endHoldSpeed()
                    savePosition()
                    player.pause()
                }
                Lifecycle.Event.ON_DESTROY -> savePosition()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            endHoldSpeed()
            ownershipCallback(false)
            savePosition()
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.removeListener(listener)
            playerHost[0]?.dispose()
            playerHost[0]=null
            diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.PLAYER_RELEASE)
            seekTrace.clear()
            player.release()
        }
    }

    // Retain Arcanum's catalog progress accounting, without temporal marker UI.
    LaunchedEffect(player) {
        var previous = player.currentPosition
        var previousWall = android.os.SystemClock.elapsedRealtime()
        var previousEpoch = discontinuity
        var wasPlaying = player.isPlaying
        var from: Long? = null
        var to = 0L
        var lastWrite = previousWall
        while (authorized()) {
            delay(200)
            if (!authorized()) break
            val duration = player.duration.coerceAtLeast(0L)
            val now = player.currentPosition.coerceIn(0L, duration)
            val wall = android.os.SystemClock.elapsedRealtime()
            seekTrace.expire(wall)?.let{sample->diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_SEEK_SAMPLE_EXPIRED,batch=sample.id,durationMs=sample.elapsedMs,verbose=true);pendingSeek=null}
            if(pendingSeek==null)timelinePosition=now
            val delta = now - previous
            val expected = (wall - previousWall) * player.playbackParameters.speed
            val normal = wasPlaying && discontinuity == previousEpoch && duration > 0 &&
                delta in 0..15000 && kotlin.math.abs(delta - expected) <= maxOf(700f, expected * .5f) &&
                item.trashedAt == null
            if (normal && delta > 0) { if (from == null) from = previous; to = now }
            val ended = player.playbackState == Player.STATE_ENDED
            if (from != null && (!normal || wall - lastWrite >= 5000 || ended || !player.isPlaying)) {
                try { if (authorized()) catalog.annotationDao().recordPlaybackRange(itemId, from!!, to, duration,
                    System.currentTimeMillis(), true, authorized) }
                catch (c: CancellationException) { throw c }
                catch (_: Exception) { /* A progress write failure cannot open an external file. */ }
                from = null
            }
            if (wall - lastWrite >= 5000) {
                if (duration > 0 && item.trashedAt == null && authorized()) latestPosition(
                    if (ended) 0L else mlResumePosition(now, duration, false), duration)
                lastWrite = wall
            }
            previous = now; previousWall = wall; previousEpoch = discontinuity; wasPlaying = player.isPlaying
        }
        player.pause()
    }
    LaunchedEffect(playbackEnded, controlsLocked) {
        if (playbackEnded && !controlsLocked && latestAutoNext != null &&
            context.getSharedPreferences("viewer_options", Context.MODE_PRIVATE).getBoolean("series_auto_next", true)) {
            delay(5000L)
            if (authorized() && player.playbackState == Player.STATE_ENDED) latestAutoNext?.invoke()
        }
    }

    LaunchedEffect(seekFeedback.revision) {
        if (seekFeedback.message != null) {
            val revision = seekFeedback.revision
            delay(750L)
            seekFeedback = seekFeedback.clearIfCurrent(revision)
        }
    }
    LaunchedEffect(adjustmentActive) {
        if (!adjustmentActive && adjustmentFeedback != null) {
            delay(900L)
            adjustmentFeedback = null
        }
    }

    LaunchedEffect(controlsLocked) { if(!controlsLocked)chromeVisible=true }
    LaunchedEffect(controlsLocked) {
        unlockVisible = false
    }
    LaunchedEffect(unlockVisible, controlsLocked) {
        if (controlsLocked && unlockVisible) {
            delay(3_000L)
            unlockVisible = false
        }
    }

    fun seekBy(deltaMs: Long) {
        val last = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        requestSeek(((pendingSeek ?: player.currentPosition) + deltaMs).coerceIn(0L,last))
        seekFeedback = seekFeedback.show(deltaMs)
    }

    fun toggleChrome() {
        chromeVisible=!chromeVisible
        controlRevision++
    }

    if (showTimePicker) GoToTimeDialog(
        durationMs = playableDurationMs,
        positionMs = player.currentPosition,
        onDismiss = { showTimePicker = false },
        onSeek = { requestSeek(it,precise=true); showTimePicker = false },
    )
    if(showTracks && trackCount>=2 && authorized()) ArcanumAlertDialog(
        onDismissRequest={showTracks=false},title={Text("Звуковые дорожки")},
        text={Column(Modifier.verticalScroll(rememberScrollState())) {
            TextButton(onClick={
                if(authorized())player.trackSelectionParameters=player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO).build()
                showTracks=false
            }) {Text("Автоматический выбор")}
            var ordinal=0
            player.currentTracks.groups.filter {it.type==C.TRACK_TYPE_AUDIO}.forEach {group ->
                (0 until group.length).filter {group.isTrackSupported(it)}.forEach {index ->
                    ordinal++
                    val format=group.getTrackFormat(index)
                    val title=format.label ?: format.language?.takeUnless {it=="und"} ?: "Дорожка $ordinal"
                    TextButton(onClick={
                        if(authorized())player.trackSelectionParameters=player.trackSelectionParameters.buildUpon().setOverrideForType(
                            androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup,index)).build()
                        showTracks=false
                    }) {Text(if(group.isTrackSelected(index))"✓ $title" else title)}
                }
            }
        }},confirmButton={PrimaryAction(onClick={showTracks=false}){Text("Закрыть")}})
    Box(
        modifier = modifier.background(androidx.compose.ui.graphics.Color.Black)
            .onSizeChanged { videoViewportSize = it },
        contentAlignment = Alignment.Center,
    ) {
        key(player) {
            AndroidView(
                factory={viewContext->NativeVideoHost(viewContext,galleryPagingEnabled,authorized,diagnostics).also{playerHost[0]=it}},
                update={host->playerHost[0]=host;host.configure(player,videoResizeMode,forcedAspectRatio ?: sourceAspectRatio)},
                modifier=Modifier.fillMaxSize(),
                onReset=null,
                onRelease = { released ->
                    released.dispose()
                    if(playerHost[0]===released)playerHost[0]=null
                }
            )
        }

        // Touches above the timeline control chrome; the timeline remains native and draggable.
        if (firstFrameRendered && !controlsLocked) {
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth()
.fillMaxHeight()
                .pointerInput(Unit) {
                    // Observe the first touch before drag slop, without consuming native taps.
                    awaitEachGesture {
                        gestureOrigin = awaitFirstDown(requireUnconsumed = false,
                            pass = PointerEventPass.Initial).position
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            if (event.changes.none { it.pressed }) break
                        }
                    }
                }
                .pointerInput(player,galleryPagingEnabled,playbackGestureActive,playableDurationMs,gestureThresholdPx,fullscreen) {
                    if(galleryPagingEnabled) {
                        var mode=GalleryHorizontalMode.NONE
                        var distanceX=0f
                        var distanceY=0f
                        var startPosition=0L
                        detectHorizontalDragGestures(
                            onDragStart={
                                distanceX=0f;distanceY=0f
                                startPosition=player.currentPosition.coerceAtLeast(0L)
                                mode=if(holdSpeed.active)GalleryHorizontalMode.NONE
                                    else if(playbackOwnsGestures()) VideoGesturePolicy.galleryHorizontalMode(gestureOrigin.y,size.height.toFloat(),liveGallerySwipe!=null)
                                    else if(liveGallerySwipe!=null)GalleryHorizontalMode.SWITCH_VIDEO else GalleryHorizontalMode.NONE
                                if(mode==GalleryHorizontalMode.SEEK && playableDurationMs<=0L)mode=GalleryHorizontalMode.NONE
                                if(mode==GalleryHorizontalMode.SEEK) scrubPositionMs=startPosition
                            },
                            onHorizontalDrag={change,_->
                                if(holdSpeed.active)change.consume()
                                else if(authorized() && mode!=GalleryHorizontalMode.NONE) {
                                    distanceX=change.position.x-gestureOrigin.x
                                    distanceY=change.position.y-gestureOrigin.y
                                    if(mode==GalleryHorizontalMode.SEEK && playbackOwnsGestures())
                                        scrubPositionMs=VideoScrubPolicy.target(startPosition,distanceX,size.width,playableDurationMs)
                                    change.consume()
                                }
                            },
                            onDragEnd={
                                if(authorized() && !holdSpeed.active)when(mode){
                                    GalleryHorizontalMode.SEEK->if(playbackOwnsGestures())scrubPositionMs?.let{requestSeek(it)}
                                    GalleryHorizontalMode.SWITCH_VIDEO->VideoGesturePolicy.gallerySwipeDirection(distanceX,size.width.toFloat(),gestureThresholdPx,distanceY)?.let{liveGallerySwipe?.invoke(it)}
                                    else->Unit
                                }
                                mode=GalleryHorizontalMode.NONE;scrubPositionMs=null
                            },
                            onDragCancel={mode=GalleryHorizontalMode.NONE;scrubPositionMs=null}
                        )
                    }
                }
                .pointerInput(player, playableDurationMs, activity, audioManager, gestureThresholdPx, videoViewportSize, galleryPagingEnabled, fullscreen) {
                    // Inline gallery horizontal swipes change files. Fullscreen retains player gestures.
                    if (galleryPagingEnabled) {
                        var mode = VideoGestureMode.NONE
                        var distance = 0f
                        var levelAtStart = 0f
                        detectVerticalDragGestures(
                            onDragStart = { mode = VideoGestureMode.NONE; distance = 0f },
                            onVerticalDrag = { change, amount ->
                                if(holdSpeed.active || !authorized()){change.consume();return@detectVerticalDragGestures}
                                distance = change.position.y-gestureOrigin.y
                                if (mode == VideoGestureMode.NONE) {
                                    mode = VideoGesturePolicy.intentionalMode(gestureOrigin.x, 0f, distance,
                                        size.width.toFloat(), gestureThresholdPx, gestureOrigin.y, videoViewportSize.height.toFloat())
                                    levelAtStart = when (mode) {
                                        VideoGestureMode.BRIGHTNESS -> playerWindow?.attributes?.screenBrightness?.takeIf { it >= 0f }
                                            ?: runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(.5f)
                                        VideoGestureMode.VOLUME -> audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                                            audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        else -> 0f
                                    }
                                    adjustmentActive = mode != VideoGestureMode.NONE
                                }
                                val level = VideoGesturePolicy.guardedLevel(levelAtStart, distance, size.height.toFloat())
                                when (mode) {
                                    VideoGestureMode.BRIGHTNESS -> {
                                        playerWindow?.let { window -> window.attributes = window.attributes.apply { screenBrightness = level.coerceAtLeast(.02f) } }
                                        adjustmentFeedback = "Яркость ${(level * 100).toInt()}%"
                                    }
                                    VideoGestureMode.VOLUME -> {
                                        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max).toInt().coerceIn(0, max), 0)
                                        adjustmentFeedback = "Громкость ${(level * 100).toInt()}%"
                                    }
                                    else -> Unit
                                }
                                if (mode != VideoGestureMode.NONE) change.consume()
                            }, onDragEnd = { adjustmentActive = false }, onDragCancel = { adjustmentActive = false })
                        return@pointerInput
                    }
                    var gestureMode = VideoGestureMode.NONE
                    var startX = 0f
                    var startY = 0f
                    var startPosition = 0L
                    var horizontalDistance = 0f
                    var verticalDistance = 0f
                    var totalX = 0f
                    var totalY = 0f
                    var startLevel = 0f
                    detectDragGestures(
                        onDragStart = { start ->
                            gestureMode = VideoGestureMode.NONE
                            startX = gestureOrigin.x
                            startY = gestureOrigin.y
                            horizontalDistance = 0f
                            verticalDistance = 0f
                            totalX = 0f
                            totalY = 0f
                        },
                        onDrag = { change, dragAmount ->
                            if(holdSpeed.active || !authorized()){change.consume();return@detectDragGestures}
                            totalX += dragAmount.x
                            totalY += dragAmount.y
                            if (gestureMode == VideoGestureMode.NONE) {
                                gestureMode = VideoGesturePolicy.intentionalMode(startX,
                                    totalX, totalY, size.width.toFloat(), gestureThresholdPx, startY, videoViewportSize.height.toFloat())
                                when (gestureMode) {
                                    VideoGestureMode.SEEK -> {
                                        if (playableDurationMs > 0L) {
                                            startPosition = player.currentPosition.coerceAtLeast(0L)
                                            scrubPositionMs = startPosition
                                            horizontalDistance = totalX
                                        }
                                    }
                                    VideoGestureMode.BRIGHTNESS -> {
                                        startLevel = playerWindow?.attributes?.screenBrightness
                                            ?.takeIf { it >= 0f } ?: runCatching {
                                                Settings.System.getInt(context.contentResolver,
                                                    Settings.System.SCREEN_BRIGHTNESS) / 255f
                                            }.getOrDefault(0.5f)
                                        adjustmentActive = true
                                    }
                                    VideoGestureMode.VOLUME -> {
                                        val maxVolume = audioManager.getStreamMaxVolume(
                                            AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        startLevel = audioManager.getStreamVolume(
                                            AudioManager.STREAM_MUSIC).toFloat() / maxVolume
                                        adjustmentActive = true
                                    }
                                    VideoGestureMode.NONE -> Unit
                                }
                            }
                            when (gestureMode) {
                                VideoGestureMode.SEEK -> if (playableDurationMs > 0L) {
                                    horizontalDistance = totalX
                                    val target = VideoScrubPolicy.target(startPosition,
                                        horizontalDistance, size.width, playableDurationMs)
                                    scrubPositionMs = target
                                }
                                VideoGestureMode.BRIGHTNESS -> {
                                    verticalDistance = totalY
                                    val level = VideoGesturePolicy.guardedLevel(startLevel,
                                        verticalDistance, size.height.toFloat())
                                    playerWindow?.let { window ->
                                        window.attributes = window.attributes.apply {
                                            screenBrightness = level.coerceAtLeast(0.02f)
                                        }
                                    }
                                    adjustmentFeedback = "Яркость ${((level * 100).toInt())}%"
                                }
                                VideoGestureMode.VOLUME -> {
                                    verticalDistance = totalY
                                    val level = VideoGesturePolicy.guardedLevel(startLevel,
                                        verticalDistance, size.height.toFloat())
                                    val maxVolume = audioManager.getStreamMaxVolume(
                                        AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC,
                                        (level * maxVolume).toInt().coerceIn(0, maxVolume), 0)
                                    adjustmentFeedback = "Громкость ${((level * 100).toInt())}%"
                                }
                                VideoGestureMode.NONE -> Unit
                            }
                            change.consume()
                        },
                        onDragEnd = {
                            if (gestureMode == VideoGestureMode.SEEK) {
                                scrubPositionMs?.let{requestSeek(it)}
                            }
                            scrubPositionMs = null
                            adjustmentActive = false
                        },
                        onDragCancel = {
                            scrubPositionMs = null
                            adjustmentActive = false
                        },
                    )
                }
                .pointerInput(player) {
                    detectVideoCanvasTaps(
                        onTap = { if(authorized())toggleChrome() },
                        onDoubleTap = { tap ->
                            when {
                                !authorized()->Unit
                                tap.x < size.width * .42f -> seekBy(-seekIncrementMs)
                                tap.x > size.width * .58f -> seekBy(seekIncrementMs)
                                else -> toggleChrome()
                            }
                        },
                        onHoldStart={beginHoldSpeed()},onHoldEnd={endHoldSpeed()}
                    )
                })
        }
        if(holdSpeedVisible && !controlsLocked)Text("2×",modifier=Modifier.align(Alignment.TopCenter).padding(top=84.dp).background(Color.Black.copy(alpha=.65f),MaterialTheme.shapes.medium).padding(10.dp),color=Color.White)
        if(firstFrameRendered)GalleryVideoChrome(visible=chromeVisible,locked=controlsLocked,unlockVisible=false,
            playing=playbackGestureActive,positionMs=scrubPositionMs ?: pendingSeek ?: timelinePosition,durationMs=playableDurationMs,
            hasPrevious=onPreviousVideo!=null,hasNext=onNextVideo!=null,
            onPlayPause={
                if(authorized()) {
                    if(playbackOwnsGestures())player.pause() else {
                        if(playbackEnded){requestSeek(0,precise=true);playbackEnded=false}
                        player.play()
                    }
                    controlRevision++
                }
            },onPrevious={
                if(authorized()) {
                    if(player.currentPosition>3000L || onPreviousVideo==null)requestSeek(0,precise=true)
                    else onPreviousVideo(playbackOwnsGestures())
                    controlRevision++
                }
            },onNext={if(authorized())onNextVideo?.invoke(playbackOwnsGestures())},
            onSeekTo={if(authorized()){requestSeek(it);controlRevision++}},
            onScrubState={timelineDragging=it;controlRevision++},
            onLockChange={if(authorized())onControlsLockedChange(it)},
            centerControlsVisible=!gestureScrubbing,opacity=galleryChromeOpacity(),fullscreen=fullscreen,
            showSeekTimeline=gestureScrubbing)
        if (!controlsLocked) scrubPositionMs?.let { position ->
            Text("${formatVideoTime(position)} / ${formatVideoTime(playableDurationMs)}",
                color = androidx.compose.ui.graphics.Color.White,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.Center).background(
                    androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.7f),
                    MaterialTheme.shapes.medium).padding(10.dp))
        }
        if (!controlsLocked) seekFeedback.message?.let { feedback ->
            Text(feedback, color = androidx.compose.ui.graphics.Color.White,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center).background(
                    androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.65f),
                    MaterialTheme.shapes.medium).padding(10.dp))
        }
        if (!controlsLocked) adjustmentFeedback?.let { feedback ->
            Text(feedback, color = androidx.compose.ui.graphics.Color.White,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center).background(
                    androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.65f),
                    MaterialTheme.shapes.medium).padding(10.dp))
        }

        if (!controlsLocked) VideoFormatNotice(aspectFeedback, aspectFeedbackRequest,
            Modifier.align(Alignment.Center).offset(y = (-64).dp))
        if(firstFrameRendered && controlsLocked) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures(onTap={unlockVisible=!unlockVisible})
            })
            if(unlockVisible)IconButton(onClick={if(authorized())onControlsLockedChange(false)},
                modifier=Modifier.align(Alignment.CenterEnd).padding(end=16.dp).size(52.dp)) {
                OutlinedVideoControlIcon(Icons.Rounded.Lock,"Разблокировать управление",Modifier.size(27.dp))
            }
        }

        if (aspectPanelOpen) Box(Modifier.fillMaxSize().clickable { aspectPanelOpen = false })
        androidx.compose.animation.AnimatedVisibility(
            visible = aspectPanelOpen,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = androidx.compose.animation.slideInHorizontally { it },
            exit = androidx.compose.animation.slideOutHorizontally { it },
        ) {
            Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                modifier = Modifier.fillMaxHeight().width(260.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Text("Соотношение сторон", style = MaterialTheme.typography.titleMedium)
                    aspectModes.forEach { (label, mode) ->
                        TextButton(onClick = {
                            forcedAspectRatio = null
                            videoResizeMode = mode
                            aspectFeedback = label
                            aspectFeedbackRequest++
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (forcedAspectRatio == null && videoResizeMode == mode) "✓ $label" else label)
                        }
                    }
                    listOf("16:9" to 16f / 9, "4:3" to 4f / 3, "16:10" to 1.6f,
                        "2:1" to 2f, "2.21:1" to 2.21f, "2.35:1" to 2.35f,
                        "2.39:1" to 2.39f, "5:4" to 1.25f).forEach { (label, ratio) ->
                        TextButton(onClick = {
                            forcedAspectRatio = ratio
                            videoResizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            aspectFeedback = label
                            aspectFeedbackRequest++
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (forcedAspectRatio == ratio) "✓ $label" else label)
                        }
                    }
                    TextButton(onClick = { aspectPanelOpen = false }, modifier = Modifier.fillMaxWidth()) {
                        Text("Закрыть")
                    }
                }
            }
        }

        if(!firstFrameRendered)Box(Modifier.matchParentSize().background(Color.Black))
        if(openingTimedOut && playbackError==null)Column(Modifier.align(Alignment.Center).padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally){
            ErrorNotice("Не удалось дождаться первого кадра")
            TextButton(onClick={if(authorized()){frameCallback(false);retryGeneration++}}){Text("Повторить")}
        }
        playbackError?.let { error ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(28.dp)
                    .background(
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        MaterialTheme.shapes.large,
                    )
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ErrorNotice(playbackErrorText(error))
                TextButton(
                    onClick = {
                        if(authorized()){frameCallback(false);playbackError = null;retryGeneration++}
                    },
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Text("  Повторить")
                }
            }
        }
    }
}


private fun playbackErrorText(error: PlaybackException): String = when (error.errorCode) {
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED ->
        "Этот формат или кодек пока не поддерживается встроенным проигрывателем"
    else -> "Не удалось воспроизвести видео"
}

private fun formatVideoTime(positionMs: Long): String {
    val seconds = positionMs.coerceAtLeast(0L) / 1000L
    val minutes = seconds / 60L
    return if (minutes >= 60L) "%d:%02d:%02d".format(minutes / 60L, minutes % 60L, seconds % 60L)
    else "%d:%02d".format(minutes, seconds % 60L)
}

@Composable
private fun GoToTimeDialog(durationMs: Long, positionMs: Long, onDismiss: () -> Unit,
    onSeek: (Long) -> Unit) {
    val limit = (durationMs / 1000L).coerceAtLeast(0L)
    val initial = (positionMs / 1000L).coerceIn(0L, limit)
    var hours by remember(durationMs) { mutableStateOf((initial / 3600L).toInt()) }
    var minutes by remember(durationMs) { mutableStateOf(((initial / 60L) % 60L).toInt()) }
    var seconds by remember(durationMs) { mutableStateOf((initial % 60L).toInt()) }
    val maxHours = (limit / 3600L).coerceAtMost(999L).toInt()
    val maxMinutes = if (hours == maxHours) ((limit / 60L) % 60L).toInt() else 59
    val maxSeconds = if (hours == maxHours && minutes == maxMinutes) (limit % 60L).toInt() else 59
    ArcanumAlertDialog(onDismissRequest = onDismiss,
        title = { Text("Перейти ко времени") },
        text = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically) {
                TimeWheel(hours, maxHours, "ч", Modifier.weight(1f)) { value ->
                    hours = value
                    minutes = minutes.coerceAtMost(if (value == maxHours) ((limit / 60L) % 60L).toInt() else 59)
                    seconds = seconds.coerceAtMost(if (value == maxHours && minutes == ((limit / 60L) % 60L).toInt())
                        (limit % 60L).toInt() else 59)
                }
                TimeWheel(minutes, maxMinutes, "мин", Modifier.weight(1f)) { value ->
                    minutes = value
                    seconds = seconds.coerceAtMost(if (hours == maxHours && value == maxMinutes)
                        (limit % 60L).toInt() else 59)
                }
                TimeWheel(seconds, maxSeconds, "с", Modifier.weight(1f)) { seconds = it }
            }
        },
        confirmButton = { PrimaryAction(onClick = {
            onSeek(((hours * 3600L + minutes * 60L + seconds) * 1000L).coerceAtMost(durationMs))
        }) { Text("Перейти") } },
        dismissButton = { SecondaryAction(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun TimeWheel(value: Int, maximum: Int, label: String, modifier: Modifier,
    onValueChange: (Int) -> Unit) {
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        AndroidView(factory = { context -> NumberPicker(context).apply {
            minValue = 0
            maxValue = if (maximum == 1) 3 else maximum
            if (maximum == 1) displayedValues = arrayOf("0", "1", "0", "1")
            this.value = value.coerceAtMost(maximum)
            wrapSelectorWheel = maximum > 0
            if (Build.VERSION.SDK_INT >= 29) setTextColor(textColor)
            descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
            setOnValueChangedListener { _, _, new ->
                onValueChange(if (maximum == 1) new % 2 else new)
            }
        } }, update = { picker ->
            if (Build.VERSION.SDK_INT >= 29) picker.setTextColor(textColor)
            val pickerMaximum = if (maximum == 1) 3 else maximum
            if (picker.maxValue != pickerMaximum) {
                picker.displayedValues = null
                picker.maxValue = pickerMaximum
                if (maximum == 1) picker.displayedValues = arrayOf("0", "1", "0", "1")
            }
            picker.wrapSelectorWheel = maximum > 0
            if ((if (maximum == 1) picker.value % 2 else picker.value) != value)
                picker.value = value.coerceAtMost(maximum)
        }, modifier = Modifier.size(width = 84.dp, height = 150.dp))
    }
}


internal tailrec fun Context.findMlViewerActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findMlViewerActivity()
    else -> null
}

/** Same resume thresholds as ML; a completed video opens at zero without a prompt. */
internal fun mlResumePosition(position: Long, duration: Long, trashed: Boolean): Long =
    if (trashed || position <= 1000L || (duration > 0L && position >= duration - 1500L)) 0L
    else position.coerceAtLeast(0L)

@Composable
internal fun ZoomablePhoto(
    item: MediaEntity,
    photos: PrivatePhotos,
    position: Int,
    count: Int,
    onZoomedChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showMetadata: Boolean = true,
    onTap: () -> Unit = {},
    rotationDegrees: Int = 0,
) {
    if (!photos.canView()) return
    val context = LocalContext.current
    val animate = remember(context) { photoPrefs(context).getBoolean("animation", true) }
    var animation by remember(item.id) { mutableStateOf<PhotoAnimation?>(null) }
    var decoded by remember(item.id) { mutableStateOf<DecodedPhoto?>(null) }
    var failed by remember(item.id) { mutableStateOf(false) }
    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
    var containerSize by remember(item.id) { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(item.id, photos) {
        try {
            decoded = photos.photo(item)
            failed = decoded == null
            if(animate && decoded!=null) animation=photos.animation(item)
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { failed = true }
        catch (_: OutOfMemoryError) { failed = true }
    }

    LaunchedEffect(scale) {
        onZoomedChanged(scale > 1.01f)
    }

    Box(
        modifier = modifier
            .background(androidx.compose.ui.graphics.Color.Black)
            .onSizeChanged { size ->
                containerSize = size
                val image = decoded
                if (image != null) {
                    offset = clampPhotoOffset(offset, scale, size, image)
                }
            }
            .pointerInput(item.id, decoded, containerSize) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        val image = decoded ?: return@detectTapGestures
                        if (scale > 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                            offset = clampPhotoOffset(Offset.Zero, scale, containerSize, image)
                        }
                    },
                )
            }
            .pointerInput(item.id, decoded, containerSize) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var transformActive = scale > 1.01f
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2) transformActive = true
                        if (!transformActive) {
                            // Keep a one-finger swipe unconsumed so HorizontalPager can page.
                            continue
                        }

                        val image = decoded ?: continue
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                        val proposed = if (nextScale <= 1.01f) Offset.Zero else offset + pan
                        scale = nextScale
                        offset = clampPhotoOffset(proposed, nextScale, containerSize, image)
                        event.changes.forEach { change ->
                            if (change.pressed || change.previousPressed) change.consume()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            decoded != null -> {
                val image = requireNotNull(decoded)
                val transform = Modifier.fillMaxSize().testTag("photo_viewer_image").graphicsLayer {
                    scaleX = scale;scaleY = scale;translationX = offset.x;translationY = offset.y;rotationZ=rotationDegrees.toFloat()
                }
                val drawable=animation?.drawable
                if(drawable!=null)AnimatedPhotoView(drawable,"Фото: ${item.originalName}",photos,transform)
                else Image(bitmap=image.bitmap.asImageBitmap(),contentDescription="Фото: ${item.originalName}",
                    contentScale=ContentScale.Fit,modifier=transform)

                if (showMetadata) Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.56f))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "${image.sourceWidth} × ${image.sourceHeight} · ${formatMediaSize(item.sizeBytes)}",
                        color = androidx.compose.ui.graphics.Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (count > 1) {
                        Text(
                            "$position / $count",
                            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.78f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            failed -> Text(
                "Не удалось открыть изображение",
                color = androidx.compose.ui.graphics.Color.White,
            )
            else -> CircularProgressIndicator()
        }
    }
}

private fun clampPhotoOffset(
    proposed: Offset,
    scale: Float,
    container: IntSize,
    image: DecodedPhoto,
): Offset {
    if (scale <= 1.01f || container.width <= 0 || container.height <= 0) return Offset.Zero

    val fitScale = min(
        container.width.toFloat() / image.sourceWidth.coerceAtLeast(1),
        container.height.toFloat() / image.sourceHeight.coerceAtLeast(1),
    )
    val displayedWidth = image.sourceWidth * fitScale * scale
    val displayedHeight = image.sourceHeight * fitScale * scale
    val maxX = max(0f, (displayedWidth - container.width) / 2f)
    val maxY = max(0f, (displayedHeight - container.height) / 2f)

    return Offset(
        x = proposed.x.coerceIn(-maxX, maxX),
        y = proposed.y.coerceIn(-maxY, maxY),
    )
}

private fun formatMediaSize(bytes: Long?): String {
    val value = bytes ?: return "размер неизвестен"
    val kb = value / 1024.0
    return when {
        value < 1024L -> "$value Б"
        kb < 1024.0 -> String.format(java.util.Locale.US, "%.1f КБ", kb)
        kb < 1024.0 * 1024.0 ->
            String.format(java.util.Locale.US, "%.1f МБ", kb / 1024.0)
        else -> String.format(java.util.Locale.US, "%.2f ГБ", kb / 1024.0 / 1024.0)
    }
}


package com.domenota.arcanum

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.TrackSelectionOverride
import java.util.Locale
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.FileDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.VideoMarkerEntity
import com.domenota.arcanum.designsystem.AppSlider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ML MediaViewerScreen LocalVideoPlayer (7f72377): ExoPlayer/audio focus,
 * PlayerView fit, 3s controller, 10s seek, pause/release and resume.
 * No ML overlay/service/remote source/watch-history dependencies.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun PrivateVideoViewer(item: MediaEntity, isAuthorized: () -> Boolean,
                                onClose: () -> Unit, onInfo: () -> Unit,
                                onPosition: (Long, Long) -> Unit,
                                onFavorite: (() -> Unit)? = null, onTrash: (() -> Unit)? = null,
                                onMetadata: ((ViewerMetadataField) -> Unit)? = null, onPrevious: (() -> Unit)? = null,
                                onNext: (() -> Unit)? = null,onShare: (() -> Unit)? = null,
                                catalog: CatalogDatabase? = null,initialMarker: VideoMarkerEntity? = null,
                                playOnOpen: Boolean = false,onAutoNext: (() -> Unit)? = null) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val seekIncrement=remember(context) {context.getSharedPreferences("viewer_options",android.content.Context.MODE_PRIVATE)
        .getInt("seek_seconds",10).let {if(it in listOf(5,10,15,30))it else 10}.toLong()*1000L}
    val save by rememberUpdatedState(onPosition)
    var revision by remember(item.id) { mutableIntStateOf(0) }
    var file by remember(item.id, revision) { mutableStateOf<File?>(null) }
    var failureCode by remember(item.id, revision) { mutableStateOf<String?>(null) }
    LaunchedEffect(item.id, revision) {
        try {
            if (!isAuthorized()) throw ImportAccessDenied()
            val found = withContext(Dispatchers.IO) { ownedViewerFile(context, item, "VIDEO") }
            if (!isAuthorized()) throw ImportAccessDenied()
            file = found
        } catch (c: CancellationException) { throw c }
        catch (e: Exception) { failureCode = viewerFailureCode(e, "VIDEO_OPEN_FAILED") }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false, securePolicy = SecureFlagPolicy.Inherit)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val local = file
                if (failureCode != null) Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    TextButton(onClick = onClose) { Text("Назад") }
                    Text(stringResource(R.string.video_open_failed), color = MaterialTheme.colorScheme.error)
                    Text(requireNotNull(failureCode), color = Color.White, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { revision++ }) { Text(stringResource(R.string.import_retry)) }
                } else if (local == null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.loading), color = Color.White)
                    TextButton(onClick = onClose) { Text("Назад") }
                }
                else key(item.id, revision) {
                    var player by remember { mutableStateOf<ExoPlayer?>(null) }
                    DisposableEffect(local, owner) {
                        var created: ExoPlayer? = null
                        var listener: Player.Listener? = null
                        var observer: LifecycleEventObserver? = null
                        try {
                            if (!isAuthorized()) throw ImportAccessDenied()
                            val p = ExoPlayer.Builder(context)
                                .setAudioAttributes(AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                                    .setUsage(C.USAGE_MEDIA).build(), true)
                                .setHandleAudioBecomingNoisy(true)
                                .setSeekBackIncrementMs(seekIncrement).setSeekForwardIncrementMs(seekIncrement)
                                .build()
                            created = p
                            // Progressive and file-only: no HLS/DASH/HTTP fallback from untrusted bytes.
                            p.setMediaSource(ProgressiveMediaSource.Factory(FileDataSource.Factory())
                                .createMediaSource(MediaItem.fromUri(Uri.fromFile(local))))
                            if (item.positionMs > 0L && item.trashedAt == null && initialMarker==null && !playOnOpen) p.seekTo(item.positionMs)
                            p.playWhenReady = playOnOpen && isAuthorized()
                            listener = object : Player.Listener {
                                override fun onPlayerError(error: PlaybackException) { failureCode = "MEDIA3_" + error.errorCode }
                            }
                            p.addListener(requireNotNull(listener))
                            observer = LifecycleEventObserver { _, event ->
                                if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                                    if(p.duration>0L)save(videoResumePosition(p.currentPosition,p.duration),p.duration)
                                    p.pause()
                                }
                            }
                            owner.lifecycle.addObserver(requireNotNull(observer))
                            p.prepare()
                            player = p
                        } catch (c: CancellationException) {
                            created?.release()
                            throw c
                        } catch (e: Exception) {
                            observer?.let { owner.lifecycle.removeObserver(it) }
                            created?.release()
                            created = null
                            failureCode = viewerFailureCode(e, "VIDEO_PLAYER_FAILED")
                        }
                        onDispose {
                            observer?.let { owner.lifecycle.removeObserver(it) }
                            created?.let { p ->
                                if (p.duration > 0L)
                                    save(videoResumePosition(p.currentPosition, p.duration), p.duration)
                                listener?.let { p.removeListener(it) }
                                p.release()
                            }
                            player = null
                        }
                    }
                    val p = player
                    if (p != null) {
                        LaunchedEffect(p) {
                            while (true) {
                                if (!isAuthorized()) { p.pause(); break }
                                if (p.duration > 0L) save(videoResumePosition(p.currentPosition, p.duration), p.duration)
                                delay(5_000)
                            }
                        }
                        MLVideoControls(item, p, onClose, onInfo, onFavorite, onTrash, onMetadata,
                            onPrevious, onNext, isAuthorized,onShare,catalog,initialMarker,playOnOpen,onAutoNext)
                    }
                }
            }
        }
    }
}


/** ML player chrome, adapted to a file-only ExoPlayer and secure Dialog.
 * Only one player is mounted. No overlays, external intents or editor dependencies.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MLVideoControls(item: MediaEntity, player: ExoPlayer,
                            onClose: () -> Unit, onInfo: () -> Unit,
                            onFavorite: (() -> Unit)?, onTrash: (() -> Unit)?,
                            onMetadata: ((ViewerMetadataField) -> Unit)?, onPrevious: (() -> Unit)?,
                            onNext: (() -> Unit)?, authorized: () -> Boolean,onShare: (() -> Unit)?,
                            catalog: CatalogDatabase?,initialMarker: VideoMarkerEntity?,playOnOpen: Boolean,onAutoNext: (() -> Unit)?) {
    val context=LocalContext.current
    val viewerPreferences=remember(context) {context.getSharedPreferences("viewer_options",android.content.Context.MODE_PRIVATE)}
    val seekIncrement=remember(viewerPreferences) {viewerPreferences.getInt("seek_seconds",10).let {if(it in listOf(5,10,15,30))it else 10}.toLong()*1000L}
    val hideMillis=remember(viewerPreferences) {viewerPreferences.getInt("hide_seconds",3).let {if(it in listOf(3,5,10))it else 3}.toLong()*1000L}
    val scope=rememberCoroutineScope()
    var watched by remember(item.id) {mutableStateOf(false)}
    var viewerError by remember {mutableStateOf(false)}
    LaunchedEffect(item.id,catalog) {try {if(catalog!=null && authorized())watched=catalog.annotationDao().viewState(item.id)?.watched==true}catch(c: CancellationException){throw c}catch(_: Exception){viewerError=true}}
    var chrome by remember(item.id) { mutableStateOf(true) }
    val annotations=if(catalog!=null)rememberVideoAnnotations(catalog,item,player,authorized,initialMarker) else null
    var resumePrompt by remember(item.id) {mutableStateOf(item.positionMs>0 && initialMarker==null && !playOnOpen && item.trashedAt==null)}
    LaunchedEffect(annotations?.blocking) {if(annotations?.blocking==true)chrome=true}
    var locked by remember(item.id) { mutableStateOf(false) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var playing by remember(item.id) { mutableStateOf(player.isPlaying) }
    var duration by remember(item.id) { mutableLongStateOf(0L) }
    var position by remember(item.id) { mutableLongStateOf(0L) }
    var scrub by remember(item.id) { mutableStateOf<Float?>(null) }
    var resize by remember(item.id) { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var settings by remember(item.id) { mutableStateOf<String?>(null) }
    var menuOpen by remember(item.id) { mutableStateOf(false) }
    var repeat by remember(item.id) { mutableStateOf(false) }
    var speed by remember(item.id) { mutableFloatStateOf(1f) }
    var touch by remember(item.id) { mutableIntStateOf(0) }
    var videoZoom by remember(item.id) {mutableFloatStateOf(1f)}
    var gestureFeedback by remember {mutableStateOf<String?>(null)}
    var ended by remember(item.id) {mutableStateOf(false)}
    var autoCancelled by remember(item.id) {mutableStateOf(false)}
    var autoCountdown by remember(item.id) {mutableIntStateOf(0)}
    LaunchedEffect(gestureFeedback) {if(gestureFeedback!=null){delay(1200);gestureFeedback=null}}
    val latestAutoNext by rememberUpdatedState(onAutoNext)
    fun canAdvanceSeries(): Boolean = authorized() && latestAutoNext!=null && !autoCancelled &&
        !locked && annotations?.fragment==null && player.repeatMode==Player.REPEAT_MODE_OFF &&
        player.playbackState==Player.STATE_ENDED && viewerPreferences.getBoolean("series_auto_next",true)
    LaunchedEffect(ended,onAutoNext!=null,repeat,annotations?.fragment,locked) {
        if(!ended)autoCancelled=false
        if(ended && canAdvanceSeries()) {
            for(second in 5 downTo 1) {
                if(!canAdvanceSeries())break
                autoCountdown=second;delay(1000)
            }
            if(canAdvanceSeries()){autoCountdown=0;latestAutoNext?.invoke()}
        }
        autoCountdown=0
    }
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window
    DisposableEffect(window) {
        val original=window?.attributes?.screenBrightness
        onDispose {if(original!=null)window?.let {it.attributes=it.attributes.apply {screenBrightness=original}}}
    }
    DisposableEffect(window, fullscreen, chrome, locked) {
        val bars = window?.let { WindowInsetsControllerCompat(it, view) }
        if (fullscreen || !chrome || locked) {
            bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars?.hide(WindowInsetsCompat.Type.systemBars())
        } else bars?.show(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    BackHandler(enabled = fullscreen || locked) {
        if (locked) { locked = false; chrome = true } else fullscreen = false
    }
    LaunchedEffect(player) {
        while (true) {
            if (!authorized()) { player.pause(); break }
            playing = player.isPlaying
            ended=player.playbackState==Player.STATE_ENDED
            duration = player.duration.coerceAtLeast(0L)
            position = player.currentPosition.coerceAtLeast(0L)
            delay(200)
        }
    }
    LaunchedEffect(playing, chrome, touch, settings, scrub, locked, menuOpen,annotations?.blocking,resumePrompt) {
        if (playing && chrome && settings == null && scrub == null && !locked && !menuOpen && annotations?.blocking!=true && !resumePrompt) {
            delay(hideMillis)
            chrome = false
        }
    }
    fun seek(delta: Long) {
        if (authorized() && duration > 0L) player.seekTo((player.currentPosition + delta).coerceIn(0L, duration))
        touch++
    }
    fun togglePlayback() {
        if (!authorized()) return
        if (player.isPlaying) player.pause() else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
        touch++
    }
    val visible = chrome && !locked
    // ML-style reserved viewport. Keep PlayerView mounted when chrome changes.
    Column(Modifier.fillMaxSize().background(Color.Black).then(
        if(visible && !fullscreen)Modifier.safeDrawingPadding() else Modifier)) {
        if(visible && !fullscreen) ViewerHeader(item,onClose)
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().testTag("video_viewport")) {
        AndroidView(factory = { context ->
            PlayerView(context).apply {
                resizeMode = resize
                useController = false
                this.player = player
            }
        }, modifier = Modifier.fillMaxSize().graphicsLayer {scaleX=videoZoom;scaleY=videoZoom},
            update = { it.player = player; it.resizeMode = resize }, onRelease = { it.player = null })
        Box(Modifier.fillMaxSize().pointerInput(locked,player,window) {
            awaitEachGesture {
                val first=awaitFirstDown(requireUnconsumed=false)
                if(locked)return@awaitEachGesture
                var start=first.position;var delta=Offset.Zero;var mode=VideoGestureMode.NONE
                var initialLevel=0f;val initialPosition=player.currentPosition;var target: Long?=null;var zooming=false
                while(true) {
                    val event=awaitPointerEvent()
                    if(!authorized()) {player.pause();break}
                    val fingers=event.changes.count {it.pressed}
                    if(fingers==0) {if(target!=null && !zooming)player.seekTo(target!!);scrub=null;break}
                    if(fingers>=2) {
                        zooming=true;target=null;scrub=null
                        videoZoom=(videoZoom*event.calculateZoom()).coerceIn(1f,3f)
                        event.changes.forEach {it.consume()};touch++;continue
                    }
                    if(zooming)continue
                    val change=event.changes.firstOrNull {it.id==first.id} ?: continue
                    delta=change.position-start
                    if(mode==VideoGestureMode.NONE) {
                        mode=VideoGesturePolicy.intentionalMode(start.x,delta.x,delta.y,size.width.toFloat(),24.dp.toPx(),start.y,size.height.toFloat())
                        initialLevel=if(mode==VideoGestureMode.BRIGHTNESS)window?.attributes?.screenBrightness?.takeIf {it>=0} ?: .5f else player.volume
                    }
                    when(mode) {
                        VideoGestureMode.SEEK->if(player.duration>0) {
                            target=VideoScrubPolicy.target(initialPosition,delta.x,size.width,player.duration)
                            scrub=target!!.toDouble().div(player.duration).toFloat();chrome=true
                        }
                        VideoGestureMode.BRIGHTNESS->{val level=VideoGesturePolicy.guardedLevel(initialLevel,delta.y,size.height.toFloat())
                            window?.let {it.attributes=it.attributes.apply {screenBrightness=level.coerceAtLeast(.02f)}}
                            gestureFeedback="Яркость ${(level*100).toInt()}%"}
                        VideoGestureMode.VOLUME->{val level=VideoGesturePolicy.guardedLevel(initialLevel,delta.y,size.height.toFloat());player.volume=level;gestureFeedback="Громкость видео ${(level*100).toInt()}%"}
                        else->Unit
                    }
                    if(mode!=VideoGestureMode.NONE){change.consume();touch++}
                }
            }
        }.pointerInput(locked, duration) {
            detectTapGestures(onTap = { chrome = !chrome; touch++ },
                onDoubleTap = {
                    if (!locked) when {
                        it.x < size.width * .42f -> seek(-seekIncrement)
                        it.x > size.width * .58f -> seek(seekIncrement)
                        else -> togglePlayback()
                    }
                })
        })
            gestureFeedback?.let {
                Text(it,color=Color.White,modifier=Modifier.align(Alignment.Center)
                    .background(Color.Black.copy(alpha=.7f),MaterialTheme.shapes.medium).padding(10.dp))
            }
            if(visible) {
                IconButton(onClick=::togglePlayback,modifier=Modifier.align(Alignment.Center).size(64.dp)) {
                    Icon(if(playing)Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if(playing)"Пауза" else "Воспроизвести",Modifier.size(36.dp),tint=Color.White)
                }
                Row(Modifier.align(Alignment.TopEnd).padding(end=8.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).combinedClickable(
                        onClick={
                            if(authorized()) {
                                resize=when(resize) {
                                    AspectRatioFrameLayout.RESIZE_MODE_FIT->AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM->AspectRatioFrameLayout.RESIZE_MODE_FILL
                                    else->AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                                gestureFeedback=when(resize) {
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM->"Заполнить с обрезкой"
                                    AspectRatioFrameLayout.RESIZE_MODE_FILL->"Растянуть"
                                    else->"По размеру экрана"
                                }
                                touch++
                            }
                        },
                        onLongClick={settings="Пропорции видео";touch++}),
                        contentAlignment=Alignment.Center) {
                        Icon(Icons.Rounded.AspectRatio,"Соотношение сторон. Удерживайте для списка",tint=Color.White)
                    }
                    IconButton(onClick={
                        if(authorized()) {
                            speed=when {speed<=1f->1.25f;speed<=1.25f->1.5f;speed<=1.5f->2f;else->1f}
                            player.setPlaybackSpeed(speed);touch++
                        }
                    }) {Text("${speed}×",color=Color.White,style=MaterialTheme.typography.labelMedium)}
                    IconButton(onClick={settings="Настройки плеера";touch++}) {
                        Icon(Icons.Rounded.Settings,"Настройки плеера",tint=Color.White)
                    }
                    IconButton(onClick={fullscreen=!fullscreen;touch++}) {
                        Icon(if(fullscreen)Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            if(fullscreen)"Обычный режим" else "На весь экран",tint=Color.White)
                    }
                }
                IconButton(onClick={locked=true;chrome=false},modifier=Modifier.align(Alignment.CenterEnd).padding(end=12.dp)) {
                    Icon(Icons.Rounded.LockOpen,"Заблокировать управление",tint=Color.White)
                }
            } else if(locked && chrome) IconButton(onClick={locked=false;touch++},
                modifier=Modifier.align(Alignment.CenterEnd).padding(end=12.dp)) {
                Icon(Icons.Rounded.Lock,"Разблокировать управление",tint=Color.White)
            }
        }
        if(visible) {
            Column(Modifier.fillMaxWidth().background(Color.Black).testTag("video_transport_bar")) {
                if(annotations!=null && catalog!=null)VideoMarkerToolbar(annotations,catalog,item,player,authorized)
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(formatViewerTime(scrub?.let { (it * duration).toLong() } ?: position),
                        color = Color.White, style = MaterialTheme.typography.labelMedium)
                    AppSlider(value = scrub ?: if (duration > 0) (position.toDouble()/duration).toFloat().coerceIn(0f,1f) else 0f,
                        onValueChange = { scrub = it; touch++ }, enabled = duration > 0,
                        onValueChangeFinished = {
                            if (authorized() && duration > 0) scrub?.let { player.seekTo((it.toDouble()*duration).toLong().coerceIn(0,duration)) }
                            scrub = null; touch++
                        }, modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                        activeColor = Color.White, inactiveColor = Color(0xFF777777))
                    Text(formatViewerTime(duration), color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
                if(!fullscreen && (onPrevious!=null || onNext!=null)) Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),
                    horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                    IconButton(onClick={onPrevious?.invoke()},enabled=onPrevious!=null) {
                        Icon(Icons.Rounded.SkipPrevious,"Предыдущий материал",tint=if(onPrevious!=null)Color.White else Color.Gray)
                    }
                    IconButton(onClick={onNext?.invoke()},enabled=onNext!=null) {
                        Icon(Icons.Rounded.SkipNext,"Следующий материал",tint=if(onNext!=null)Color.White else Color.Gray)
                    }
                }
                if (!fullscreen) ViewerFooter(item, onInfo, onFavorite, onTrash, onMetadata,
                    onMenuVisibility = { menuOpen = it; touch++ },onShare=onShare) { close ->
                    ViewerMenuItem(if (repeat) "Отключить повтор" else "Зациклить видео", Icons.Rounded.Repeat,enabled=annotations?.fragment==null) {
                        close()
                        if (authorized()) {
                            repeat = !repeat
                            player.repeatMode = if (repeat) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                        }
                    }
                    if(catalog!=null && item.trashedAt==null)ViewerMenuItem(if(watched)"Отметить непросмотренным" else "Отметить просмотренным",Icons.Rounded.CheckCircle) {
                        close();scope.launch {try {catalog.annotationDao().setWatched(item.id,!watched,authorized);watched=!watched}catch(c: CancellationException){throw c}catch(_: Exception){viewerError=true}}
                    }
                    ViewerMenuItem("Скорость воспроизведения", Icons.Rounded.Speed) { close(); settings = "Скорость воспроизведения" }
                    ViewerMenuItem("Пропорции видео", Icons.Rounded.AspectRatio) { close(); settings = "Пропорции видео" }
                    ViewerMenuItem("Звуковые дорожки", Icons.Rounded.MusicNote) { close(); settings = "Звуковые дорожки" }
                    ViewerMenuItem("Перейти ко времени", Icons.Rounded.AccessTime) { close(); settings = "Перейти ко времени" }

                }
            }
        }
    }
    if(autoCountdown>0)AlertDialog(onDismissRequest={autoCancelled=true;autoCountdown=0},title={Text("Следующая серия через $autoCountdown с")},
        confirmButton={TextButton(onClick={
            val advance=canAdvanceSeries();autoCancelled=true;autoCountdown=0
            if(advance)latestAutoNext?.invoke()
        }) {Text("Смотреть сейчас")}},
        dismissButton={TextButton(onClick={autoCancelled=true;autoCountdown=0}) {Text("Остаться здесь")}})
    if(viewerError)AlertDialog(onDismissRequest={viewerError=false},title={Text("Видео")},text={Text("Не удалось сохранить статус просмотра")},confirmButton={TextButton(onClick={viewerError=false}) {Text("Понятно")}})
    if(annotations!=null && catalog!=null)VideoAnnotationDialogs(annotations,catalog,item,player,authorized)
    if(resumePrompt)AlertDialog(onDismissRequest={resumePrompt=false},title={Text("Продолжить просмотр?")},
        text={Text("Сохранённая позиция: ${formatViewerTime(item.positionMs)}")},
        confirmButton={TextButton(onClick={if(authorized()){player.seekTo(item.positionMs);player.play()};resumePrompt=false}) {Text("Продолжить")}},
        dismissButton={TextButton(onClick={if(authorized()){player.seekTo(0);player.play()};resumePrompt=false}) {Text("Сначала")}})
    settings?.let { option ->
        MaterialTheme(colorScheme = darkColorScheme(primary = Color.White, surface = Color(0xFF2C2C2C), onSurface = Color.White)) {
            var time by remember(option) { mutableStateOf(formatViewerTime(position)) }
            AlertDialog(onDismissRequest = { settings = null; touch++ }, title = { Text(option) },
                text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    when (option) {
                        "Настройки плеера" -> listOf("Скорость воспроизведения","Пропорции видео","Звуковые дорожки","Перейти ко времени").forEach { label ->
                            TextButton(onClick={settings=label;touch++},modifier=Modifier.fillMaxWidth()) {Text(label)}
                        }
                        "Скорость воспроизведения" -> listOf(.5f,.75f,1f,1.25f,1.5f,2f).forEach { value ->
                            TextButton(onClick = {
                                if (authorized()) { speed = value; player.setPlaybackSpeed(value) }
                                settings = null; touch++
                            }) { Text((if (speed == value) "✓  " else "") + value.toString() + "×") }
                        }
                        "Пропорции видео" -> listOf("По размеру экрана" to AspectRatioFrameLayout.RESIZE_MODE_FIT,
                            "Заполнить с обрезкой" to AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                            "Растянуть" to AspectRatioFrameLayout.RESIZE_MODE_FILL).forEach { (name, value) ->
                            TextButton(onClick = { resize = value; settings = null; touch++ }) {
                                Text((if (resize == value) "✓  " else "") + name)
                            }
                        }
                        "Звуковые дорожки" -> {
                            val groups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                            if (groups.isEmpty()) Text("Звуковые дорожки недоступны")
                            groups.forEach { group ->
                                for (i in 0 until group.length) {
                                    val format = group.getTrackFormat(i)
                                    TextButton(enabled = group.isTrackSupported(i), onClick = {
                                        if (authorized()) player.trackSelectionParameters = player.trackSelectionParameters
                                            .buildUpon().setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i)).build()
                                        settings = null; touch++
                                    }) { Text((if (group.isTrackSelected(i)) "✓  " else "") +
                                        (format.label ?: format.language ?: "Дорожка " + (i + 1))) }
                                }
                            }
                        }
                        "Перейти ко времени" -> OutlinedTextField(time, { time = it.take(12) },
                            label = { Text("ЧЧ:ММ:СС") }, singleLine = true)
                    }
                } },
                confirmButton = {
                    if (option == "Перейти ко времени") TextButton(enabled = parseViewerTime(time)?.let { it <= duration } == true,
                        onClick = {
                            if (authorized()) parseViewerTime(time)?.let { player.seekTo(it.coerceIn(0,duration)) }
                            settings = null; touch++
                        }) { Text("Перейти") }
                    else TextButton(onClick = { settings = null; touch++ }) { Text("Закрыть") }
                }, dismissButton = { TextButton(onClick = { settings = null; touch++ }) { Text("Отмена") } })
        }
    }
}

private fun formatViewerTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000
    return if (seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60)
    else String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60)
}

private fun parseViewerTime(text: String): Long? {
    val pieces = text.trim().split(":")
    if (pieces.size !in 1..3) return null
    val numbers = pieces.map { it.toLongOrNull() ?: return null }
    if (numbers.any { it !in 0L..999999L } || numbers.drop(1).any { it >= 60L }) return null
    return numbers.fold(0L) { total, value -> total*60 + value }*1000
}

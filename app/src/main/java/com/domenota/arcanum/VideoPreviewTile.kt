package com.domenota.arcanum

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.FileDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import com.domenota.arcanum.database.*
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.abs

internal fun toggledVideoPreview(active: String?, requested: String): String? = requested.takeUnless { it == active }

internal fun videoPreviewSwipe(dx:Float,dy:Float,width:Float,threshold:Float):Boolean=
    dx.isFinite() && dy.isFinite() && width>0 && abs(dx)>=maxOf(threshold,width*.12f) && abs(dx)>=abs(dy)*1.5f

internal fun Modifier.videoPreviewGesture(enabled:Boolean,onSwipe:()->Unit):Modifier=composed {
    if(!enabled)return@composed this
    val threshold=with(LocalDensity.current){24.dp.toPx()}
    val latest by rememberUpdatedState(onSwipe)
    pointerInput(enabled,threshold){
        awaitEachGesture {
            val down=awaitFirstDown(requireUnconsumed=true)
            var accepted=false
            var finalX=0f;var finalY=0f
            while(true){
                val event=awaitPointerEvent()
                val change=event.changes.firstOrNull{it.id==down.id} ?: break
                if(event.changes.any{it.id!=down.id && it.pressed})break
                if(change.isConsumed && !accepted)break
                finalX=change.position.x-down.position.x;finalY=change.position.y-down.position.y
                if(!accepted && abs(finalY)>viewConfiguration.touchSlop && abs(finalY)>abs(finalX))break
                if(!accepted && videoPreviewSwipe(finalX,finalY,size.width.toFloat(),threshold))accepted=true
                if(accepted)change.consume()
                if(!change.pressed){
                    if(accepted && videoPreviewSwipe(finalX,finalY,size.width.toFloat(),threshold))latest()
                    break
                }
            }
        }
    }
}

/** Observe a tap after its target handles it. Swipes still reach the card. */
internal fun Modifier.stopVideoPreviewOnTap(enabled: Boolean, onTap: () -> Unit): Modifier = composed {
    if (!enabled) return@composed this
    val latest by rememberUpdatedState(onTap)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            val beganAt = down.uptimeMillis
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val touch = event.changes.firstOrNull { it.id == down.id } ?: break
                if (event.changes.any { it.id != down.id && it.pressed } ||
                    (touch.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                if (!touch.pressed) {
                    if (touch.uptimeMillis - beganAt < viewConfiguration.longPressTimeoutMillis) latest()
                    break
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable internal fun BoxScope.VideoPreviewTile(item:MediaEntity,catalog:CatalogDatabase,authorized:()->Boolean,fit:Boolean,onFinish:()->Unit) {
    if(!authorized())return
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var stopped by remember(item.id){mutableStateOf(false)}
    val closePlayback = remember(item.id) { arrayOfNulls<() -> Unit>(1) }
    val finish by rememberUpdatedState(onFinish)
    var ready by remember(item.id,item.sha256){mutableStateOf<File?>(null)}
    val notices=LocalArcanumNotices.current
    val journal=(context.applicationContext as? ArcanumApplication)?.diagnostics
    fun stop() {
        if (!stopped) {
            stopped = true
            closePlayback[0]?.invoke()
            finish()
        }
    }
    val latestStop by rememberUpdatedState(::stop)
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) latestStop()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (stopped) return
    LaunchedEffect(item.id,item.sha256){
        try {
            if(!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)){finish();return@LaunchedEffect}
            ready=VideoPreviewStore.prepare(context,catalog,item,authorized)
            requireCatalogAccess(authorized)
        }catch(c:TimeoutCancellationException){if(authorized())notices?.show("Подготовка видеопревью заняла слишком много времени",true);finish()}catch(c:CancellationException){throw c}catch(e:VideoPreviewPreparationFailure){
            val message=when(e.stage){
                VideoPreviewStage.TRANSFER->"Видеопревью недоступно во время переноса файлов"
                VideoPreviewStage.POWER->"Создание видеопревью приостановлено энергосбережением. Готовые превью доступны."
                VideoPreviewStage.SPACE->"Недостаточно места для видеопревью"
                else->"Не удалось подготовить видеопревью"
            }
            if(authorized())notices?.show(message,e.stage!=VideoPreviewStage.POWER);finish()
        }catch(_:Exception){if(authorized())notices?.show("Не удалось подготовить видеопревью",true);finish()}
    }
    val file=ready
    if(file==null){CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp));return}
    val player=remember(file){
        ExoPlayer.Builder(context).build().apply{
            setMediaSource(ProgressiveMediaSource.Factory(FileDataSource.Factory()).createMediaSource(MediaItem.fromUri(Uri.fromFile(file))))
            volume=0f;trackSelectionParameters=trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO,true).build()
            repeatMode=Player.REPEAT_MODE_OFF;playWhenReady=true
        }
    }
    val host=remember(player){arrayOfNulls<NativeVideoHost>(1)}
    var progress by remember(player){mutableFloatStateOf(0f)}
    val playback = remember(player) {
        VideoPreviewPlayback(
            detach = { host[0]?.dispose(); host[0] = null },
            release = player::release,
        )
    }
    DisposableEffect(playback) {
        closePlayback[0] = playback::close
        onDispose {
            closePlayback[0] = null
            playback.close()
        }
    }
    AndroidView(factory={NativeVideoHost(it,true,authorized,null,onPreviewInvisible={latestStop()}).also{host[0]=it}},modifier=Modifier.matchParentSize(),
        update={view->host[0]=view;view.configure(player,if(fit)AspectRatioFrameLayout.RESIZE_MODE_FIT else AspectRatioFrameLayout.RESIZE_MODE_ZOOM,0f)},
        onReset=null,onRelease={view->view.dispose();if(host[0]===view)host[0]=null})
    LaunchedEffect(player){
        val started=android.os.SystemClock.elapsedRealtime()
        while(!playback.closed && authorized() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && !TransferCoordinator.consumer.isLocked) {
            if(player.playerError!=null){journal?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_PREVIEW_FAILED,value=13,total=player.playerError?.errorCode?.toLong());if(authorized())notices?.show("Не удалось воспроизвести видеопревью",true);break}
            if(player.playbackState==Player.STATE_ENDED || android.os.SystemClock.elapsedRealtime()-started>30000L)break
            if(player.duration>0)progress=(player.currentPosition.toDouble()/player.duration).toFloat().coerceIn(0f,1f)
            delay(100)
        }
        latestStop()
    }
    LinearProgressIndicator(progress={progress},modifier=Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp))
}


/** Called on the main thread by both the lifecycle and the native host.
 * Detach the surface before releasing the player, including on a hidden window. */
internal class VideoPreviewPlayback(private val detach: () -> Unit, private val release: () -> Unit) {
    var closed = false
        private set

    fun close() {
        if (closed) return
        closed = true
        try { detach() } finally { release() }
    }
}

package com.domenota.arcanum

import android.net.Uri
import androidx.compose.foundation.background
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
                                onPosition: (Long, Long) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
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
        securePolicy = SecureFlagPolicy.Inherit)) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack,
                    stringResource(R.string.photo_back)) }
                Text(item.title, Modifier.weight(1f), maxLines = 2)
                IconButton(onClick = onInfo) { Icon(Icons.Default.Info, stringResource(R.string.photo_info)) }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val local = file
                if (failureCode != null) Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.video_open_failed), color = MaterialTheme.colorScheme.error)
                    Text(requireNotNull(failureCode), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { revision++ }) { Text(stringResource(R.string.import_retry)) }
                } else if (local == null) Text(stringResource(R.string.loading))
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
                                .setSeekBackIncrementMs(10_000L).setSeekForwardIncrementMs(10_000L)
                                .build()
                            created = p
                            // Progressive and file-only: no HLS/DASH/HTTP fallback from untrusted bytes.
                            p.setMediaSource(ProgressiveMediaSource.Factory(FileDataSource.Factory())
                                .createMediaSource(MediaItem.fromUri(Uri.fromFile(local))))
                            if (item.positionMs > 0L && item.trashedAt == null) p.seekTo(item.positionMs)
                            p.playWhenReady = false
                            listener = object : Player.Listener {
                                override fun onPlayerError(error: PlaybackException) { failureCode = "MEDIA3_" + error.errorCode }
                            }
                            p.addListener(requireNotNull(listener))
                            observer = LifecycleEventObserver { _, event ->
                                if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) p.pause()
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
                                if (isAuthorized() && p.duration > 0L)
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
                        AndroidView(factory = { viewContext ->
                            PlayerView(viewContext).apply {
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                useController = true
                                controllerShowTimeoutMs = 3_000
                                this.player = p
                            }
                        }, modifier = Modifier.fillMaxSize(),
                            update = { it.player = p }, onRelease = { it.player = null })
                    }
                }
            }
        }
    }
}

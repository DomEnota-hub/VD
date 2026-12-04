package com.domenota.arcanum

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.domenota.arcanum.database.MediaEntity
import kotlinx.coroutines.CancellationException
import kotlin.math.min
import kotlin.math.max

/** Zoom/pan/tap/clamping adapted from ML MediaViewerScreen at7f72377, read-only private decoder. */
@Composable
internal fun PhotoViewer(item: MediaEntity, photos: PrivatePhotos, onClose: () -> Unit,
                         onInfo: () -> Unit, onFavorite: () -> Unit) {
    var controls by remember(item.id) { mutableStateOf(true) }
    var revision by remember(item.id) { mutableIntStateOf(0) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
        securePolicy = SecureFlagPolicy.Inherit)) {
        BackHandler(onBack = onClose)
        val view = LocalView.current
        val window = (view.parent as? DialogWindowProvider)?.window
        DisposableEffect(window, controls) {
            val insets = window?.let { WindowInsetsControllerCompat(it, view) }
            if (controls) insets?.show(WindowInsetsCompat.Type.systemBars()) else {
                insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                insets?.hide(WindowInsetsCompat.Type.systemBars())
            }
            onDispose { insets?.show(WindowInsetsCompat.Type.systemBars()) }
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            key(item.id, revision) {
                PrivateZoomablePhoto(item, photos, onRetry = { revision++ },
                    position = 1, count = 1, onZoomedChanged = {},
                    modifier = Modifier.fillMaxSize(), showMetadata = controls,
                    onTap = { controls = !controls })
            }
            if (controls) Row(Modifier.fillMaxWidth().align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = .75f)).statusBarsPadding().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack,
                    stringResource(R.string.photo_back)) }
                Text(item.title, modifier = Modifier.weight(1f), maxLines = 2,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = onFavorite) { Icon(if (item.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    stringResource(if (item.favorite) R.string.library_unfavorite else R.string.library_favorite)) }
                IconButton(onClick = onInfo) { Icon(Icons.Default.Info, stringResource(R.string.photo_info)) }
            }
        }
    }
}

@Composable
private fun PrivateZoomablePhoto(
    item: MediaEntity,
    photos: PrivatePhotos,
    onRetry: () -> Unit,
    position: Int,
    count: Int,
    onZoomedChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showMetadata: Boolean = true,
    onTap: () -> Unit = {},
) {
    val context = LocalContext.current
    val uri = item.id
    var decoded by remember(uri) { mutableStateOf<DecodedPhoto?>(null) }
    var failureCode by remember(uri) { mutableStateOf<String?>(null) }
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    var containerSize by remember(uri) { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(uri, item.sha256, photos) {
        try { decoded = photos.photo(item) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (e: Exception) { failureCode = viewerFailureCode(e, "PHOTO_DECODE_FAILED") }
        catch (e: OutOfMemoryError) { failureCode = viewerFailureCode(e, "PHOTO_DECODE_FAILED") }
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
            .pointerInput(uri, decoded, containerSize) {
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
            .pointerInput(uri, decoded, containerSize) {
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
                Image(
                    bitmap = image.bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.photo_content_description, item.title),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize().testTag("photo_viewer_image")
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )

                if (showMetadata) Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.56f))
                        .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "${image.sourceWidth} × ${image.sourceHeight} · ${Formatter.formatFileSize(context, item.sizeBytes)}",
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
            failureCode != null -> Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.photo_open_failed), color = MaterialTheme.colorScheme.error)
                Text(requireNotNull(failureCode), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onRetry) { Text(stringResource(R.string.import_retry)) }
            }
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


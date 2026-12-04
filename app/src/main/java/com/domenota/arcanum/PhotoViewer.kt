package com.domenota.arcanum

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import android.graphics.RectF
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.rounded.ViewWeek
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.rounded.RotateRight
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
                         onInfo: () -> Unit, onFavorite: (() -> Unit)?,
                         onTrash: (() -> Unit)? = null, onMetadata: ((ViewerMetadataField) -> Unit)? = null,
                         onNavigate: (Int) -> Unit = {},position: Int=1,count: Int=1,
                         contextItems: List<MediaEntity> = emptyList(),onJump: (Int)->Unit={},
                         onSelect: (MediaEntity)->Unit={},onShare: (() -> Unit)?=null) {
    var controls by remember(item.id) { mutableStateOf(true) }
    var revision by remember(item.id) { mutableIntStateOf(0) }
    var rotation by remember(item.id) { mutableIntStateOf(0) }
    val photoContext=LocalContext.current
    val options=remember(photoContext){photoPrefs(photoContext)}
    var strip by remember {mutableStateOf(options.getBoolean("strip",false))}
    var jump by remember {mutableStateOf<String?>(null)}
    LaunchedEffect(item.id,contextItems,photos) {
        if(!options.getBoolean("prefetch",true))return@LaunchedEffect
        delay(180)
        val index=contextItems.indexOfFirst {it.id==item.id}
        if(index>=0)for(row in listOfNotNull(contextItems.getOrNull(index+1),contextItems.getOrNull(index-1))) {
            if(row.kind!="IMAGE")continue
            try {photos.prefetch(row)}
            catch(c: CancellationException){throw c}
            catch(_: Exception){}catch(_: OutOfMemoryError){}
        }
    }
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
        // A single photo viewport is retained across chrome transitions.
        // The normal mode reserves real space for both bars, like ML gallery.
        Column(Modifier.fillMaxSize().background(Color.Black).then(
            if(controls)Modifier.safeDrawingPadding() else Modifier)) {
            if(controls) {
                ViewerHeader(item,onClose) {
                    TextButton(onClick={jump=position.coerceAtLeast(1).toString()},enabled=count>0) {
                        Text(if(count<0) "Загрузка…" else if(position<=0) "Вне выборки" else "$position / $count",color=Color.White)
                    }
                    IconButton(onClick={strip=!strip}) {Icon(Icons.Rounded.ViewWeek,"Лента миниатюр",tint=Color.White)}
                    IconButton(onClick={rotation=(rotation+90)%360}) {
                        Icon(Icons.Rounded.RotateRight,"Повернуть изображение",tint=Color.White,modifier=Modifier.size(24.dp))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().testTag("photo_viewport")) {
                key(item.id,revision) {
                    PrivateZoomablePhoto(item,photos,onRetry={revision++},
                        position=position,count=count,onZoomedChanged={},
                        modifier=Modifier.fillMaxSize(),showMetadata=false,
                        onTap={controls=!controls},rotation=rotation,onNavigate=onNavigate)
                }
            }
            if(controls) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),
                    horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                    val dimensions=if(item.width!=null && item.height!=null) "${item.width} × ${item.height} · " else ""
                    Text(dimensions+Formatter.formatFileSize(photoContext,item.sizeBytes),color=Color(0xFFAAAAAA),
                        style=MaterialTheme.typography.bodySmall)
                }
                if(strip) LazyRow(Modifier.fillMaxWidth().height(76.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    items(contextItems,key={it.id}) {row ->
                        Box(Modifier.padding(4.dp).size(64.dp).clickable {onSelect(row)},contentAlignment=Alignment.Center) {
                            PrivateMediaThumbnail(row,photos,ContentScale.Fit) {}
                            if(row.id==item.id)Box(Modifier.matchParentSize().background(Color.White.copy(alpha=.16f)))
                        }
                    }
                }
                ViewerFooter(item,onInfo,onFavorite,onTrash,onMetadata,onShare=onShare)
            }
        }
        jump?.let {value->AlertDialog(onDismissRequest={jump=null},title={Text("Перейти к фотографии")},
            text={OutlinedTextField(value,{jump=it.filter(Char::isDigit).take(9)},label={Text("Номер от 1 до $count")},singleLine=true)},
            confirmButton={TextButton(enabled=value.toIntOrNull()?.let {it in 1..count}==true,onClick={onJump(value.toInt());jump=null}) {Text("Перейти")}},
            dismissButton={TextButton(onClick={jump=null}) {Text("Отмена")}})}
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
    rotation: Int = 0,
    onNavigate: (Int) -> Unit = {},
) {
    val context = LocalContext.current
    val uri = item.id
    var decoded by remember(uri) { mutableStateOf<DecodedPhoto?>(null) }
    var detail by remember(uri) {mutableStateOf<PhotoDetail?>(null)}
    var animation by remember(uri) {mutableStateOf<PhotoAnimation?>(null)}
    var failureCode by remember(uri) { mutableStateOf<String?>(null) }
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    var containerSize by remember(uri) { mutableStateOf(IntSize.Zero) }
    val navigate by rememberUpdatedState(onNavigate)
    LaunchedEffect(rotation) { scale = 1f; offset = Offset.Zero }

    LaunchedEffect(uri, item.sha256, photos) {
        try {
            animation=if(photoPrefs(context).getBoolean("animation",true))photos.animation(item) else null
            decoded=photos.photo(item)
        }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (e: Exception) { failureCode = viewerFailureCode(e, "PHOTO_DECODE_FAILED") }
        catch (e: OutOfMemoryError) { failureCode = viewerFailureCode(e, "PHOTO_DECODE_FAILED") }
    }

    LaunchedEffect(scale) {
        onZoomedChanged(scale > 1.01f)
    }
    LaunchedEffect(uri,scale,offset,containerSize,rotation,decoded,animation) {
        detail=null
        val image=decoded
        if(image!=null && animation?.isAnimated!=true && scale>1.3f && rotation==0 && containerSize.width>0 && containerSize.height>0) {
            delay(180)
            val fit=min(containerSize.width.toFloat()/image.sourceWidth,containerSize.height.toFloat()/image.sourceHeight)
            val w=image.sourceWidth*fit*scale;val h=image.sourceHeight*fit*scale
            val left=(containerSize.width-w)/2+offset.x;val top=(containerSize.height-h)/2+offset.y
            val visible=RectF(((-left)/w).coerceIn(0f,1f),((-top)/h).coerceIn(0f,1f),
                ((containerSize.width-left)/w).coerceIn(0f,1f),((containerSize.height-top)/h).coerceIn(0f,1f))
            try {if(visible.width()>0 && visible.height()>0)detail=photos.detail(item,visible)}
            catch(c: CancellationException){throw c}catch(_: Exception){}catch(_: OutOfMemoryError){}
        }
    }


    Box(
        modifier = modifier
            .background(androidx.compose.ui.graphics.Color.Black).clipToBounds()
            .onSizeChanged { size ->
                containerSize = size
                val image = decoded
                if (image != null) {
                    offset = clampPhotoOffset(offset, scale, size, image, rotation)
                }
            }
            .pointerInput(uri, decoded, containerSize, rotation) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        val image = decoded ?: return@detectTapGestures
                        if (scale > 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                            offset = clampPhotoOffset(Offset.Zero, scale, containerSize, image, rotation)
                        }
                    },
                )
            }
            .pointerInput(uri, decoded, containerSize, rotation) {
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    var last = first.position
                    var transformActive = scale > 1.01f
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.firstOrNull { it.id == first.id }?.let { last = it.position }
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            val delta = last - first.position
                            if (!transformActive && kotlin.math.abs(delta.x) > 64.dp.toPx() &&
                                kotlin.math.abs(delta.x) > 1.5f * kotlin.math.abs(delta.y)) {
                                navigate(if (delta.x < 0f) 1 else -1)
                            }
                            break
                        }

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
                        offset = clampPhotoOffset(proposed, nextScale, containerSize, image, rotation)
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
                val transformed=Modifier.fillMaxSize().testTag("photo_viewer_image").graphicsLayer {
                            val turned = rotation % 180 != 0
                            val correction = if (turned && containerSize.width > 0 && containerSize.height > 0) {
                                val originalFit = min(containerSize.width.toFloat() / image.sourceWidth,
                                    containerSize.height.toFloat() / image.sourceHeight)
                                val rotatedFit = min(containerSize.width.toFloat() / image.sourceHeight,
                                    containerSize.height.toFloat() / image.sourceWidth)
                                rotatedFit / originalFit
                            } else 1f
                            rotationZ = rotation.toFloat()
                            scaleX = scale * correction
                            scaleY = scale * correction
                            translationX = offset.x
                            translationY = offset.y
                        }
                val description=stringResource(R.string.photo_content_description,item.title)
                val drawable=animation?.drawable
                if(drawable!=null) AnimatedPhotoView(drawable,description,photos,transformed)
                else Image(bitmap=image.bitmap.asImageBitmap(),contentDescription=description,
                    contentScale=ContentScale.Fit,modifier=transformed)
                animation?.warning?.let {warning->
                    Text(warning,modifier=Modifier.align(Alignment.Center).padding(12.dp)
                        .background(Color.Black.copy(alpha=.65f)).padding(6.dp),
                        color=Color.White,style=MaterialTheme.typography.bodySmall)
                }

                detail?.takeIf {rotation==0 && scale>1.3f && animation?.isAnimated!=true}?.let {tile->
                    Canvas(Modifier.fillMaxSize()) {
                        val fit=min(size.width/image.sourceWidth,size.height/image.sourceHeight)
                        val w=image.sourceWidth*fit*scale;val h=image.sourceHeight*fit*scale
                        val left=(size.width-w)/2+offset.x;val top=(size.height-h)/2+offset.y
                        drawImage(tile.bitmap.asImageBitmap(),srcOffset=IntOffset.Zero,srcSize=IntSize(tile.bitmap.width,tile.bitmap.height),
                            dstOffset=IntOffset((left+tile.rect.left*w).toInt(),(top+tile.rect.top*h).toInt()),
                            dstSize=IntSize((tile.rect.width()*w).toInt().coerceAtLeast(1),(tile.rect.height()*h).toInt().coerceAtLeast(1)))
                    }
                }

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
    rotation: Int = 0,
): Offset {
    if (scale <= 1.01f || container.width <= 0 || container.height <= 0) return Offset.Zero

    val w = if (rotation % 180 != 0) image.sourceHeight else image.sourceWidth
    val h = if (rotation % 180 != 0) image.sourceWidth else image.sourceHeight
    val fitScale = min(container.width.toFloat() / w.coerceAtLeast(1),
        container.height.toFloat() / h.coerceAtLeast(1))
    val displayedWidth = w * fitScale * scale
    val displayedHeight = h * fitScale * scale
    val maxX = max(0f, (displayedWidth - container.width) / 2f)
    val maxY = max(0f, (displayedHeight - container.height) / 2f)

    return Offset(
        x = proposed.x.coerceIn(-maxX, maxX),
        y = proposed.y.coerceIn(-maxY, maxY),
    )
}


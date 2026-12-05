package com.domenota.arcanum

import android.content.pm.ActivityInfo
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.domenota.arcanum.database.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ML 1.7.250 gallery chrome @ 38ced7faf658e82b8f486090f504bbda9804d592.
 * Arcanum retains its protected file transport, session gate, AppSlider and catalog actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun ArcanumMediaViewer(
    item: MediaEntity, media: List<MediaEntity>, photos: PrivatePhotos,
    catalog: CatalogDatabase, authorized: () -> Boolean,
    onBack: () -> Unit, onShare: (() -> Unit)?, onFavorite: (() -> Unit)?,
    onTrash: (() -> Unit)?, onMetadata: ((ViewerMetadataField) -> Unit)?,
    onSelect: (MediaEntity) -> Unit, onPosition: (Long, Long) -> Unit,
    playOnOpen: Boolean = false, onAutoNext: (() -> Unit)? = null,
    onVideoNeighbor: ((Int,Boolean)->Unit)? = null,
    hasPreviousVideo: Boolean = false, hasNextVideo: Boolean = false,
) {
    if (!authorized()) return
    val queue = remember(media, item) {
        val rows = media.filter { it.kind in setOf("IMAGE","VIDEO") }.distinctBy { it.id }
        if (rows.any { it.id == item.id }) rows.map { if(it.id==item.id)item else it }
        else listOf(item) + rows
    }
    val ids = queue.map { it.id }
    val pager = rememberPagerState(initialPage = ids.indexOf(item.id).coerceAtLeast(0), pageCount = { queue.size })
    val prefetchContext=LocalContext.current
    LaunchedEffect(item.id,ids) {
        if(photoPrefs(prefetchContext).getBoolean("prefetch",true)) {
            val index=ids.indexOf(item.id)
            listOfNotNull(queue.getOrNull(index-1),queue.getOrNull(index+1)).filter {it.kind=="IMAGE"}.forEach {neighbor->
                if(authorized())try{photos.prefetch(neighbor)}catch(c:CancellationException){throw c}catch(_:Exception){}
            }
        }
    }
    var pagerReady by remember(ids) { mutableStateOf(false) }
    var chrome by rememberSaveable { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var fullscreen by rememberSaveable(item.id) { mutableStateOf(false) }
    var locked by rememberSaveable(item.id) { mutableStateOf(false) }
    var landscape by rememberSaveable(item.id) { mutableStateOf(false) }
    var menu by remember(item.id) { mutableStateOf(false) }
    var info by remember(item.id) { mutableStateOf(false) }
    var photoRotation by rememberSaveable(item.id){mutableStateOf(0)}
    var rotateVideo by rememberSaveable(item.id){mutableStateOf(false)}
    var repeatOne by remember(item.id){mutableStateOf(false)}
    var speed by remember(item.id){mutableStateOf(1f)}
    var audioTrackCount by remember(item.id){mutableStateOf(0)}
    var command by remember(item.id){mutableStateOf<Pair<Int,String>?>(null)}
    var commandSeq by remember(item.id){mutableStateOf(0)}
    val diagnostics=(prefetchContext.applicationContext as? ArcanumApplication)?.diagnostics
    LaunchedEffect(item.id){chrome=true;if(authorized())diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIEWER_OPENED,value=if(item.kind=="VIDEO")2L else 1L,verbose=true)}
    LaunchedEffect(chrome,locked,fullscreen){if(authorized())diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIEWER_CHROME,
        value=if(chrome && !locked)1L else 0L,total=if(fullscreen)1L else 0L,verbose=true)}

    LaunchedEffect(ids, item.id) {
        pagerReady = false
        pager.scrollToPage(ids.indexOf(item.id).coerceAtLeast(0))
        zoomed = false
        pagerReady = true
    }
    LaunchedEffect(pager.settledPage, pager.isScrollInProgress, pagerReady) {
        if (pagerReady && !pager.isScrollInProgress && authorized())
            queue.getOrNull(pager.settledPage)?.takeIf { it.id != item.id }?.let(onSelect)
    }
    Dialog(onDismissRequest = onBack, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
        securePolicy = SecureFlagPolicy.Inherit)) {
        val context = LocalContext.current
        val view = LocalView.current
        val activity = remember(context) { context.findMlViewerActivity() }
        val window = (view.parent as? DialogWindowProvider)?.window
        DisposableEffect(fullscreen, landscape, rotateVideo, activity, window) {
            val previousOrientation = activity?.requestedOrientation
            val bars = window?.let { WindowInsetsControllerCompat(it, view) }
            if(rotateVideo && item.kind=="VIDEO")activity?.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            if (fullscreen) {
                activity?.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                bars?.hide(WindowInsetsCompat.Type.systemBars())
            }
            onDispose {
                if(fullscreen || rotateVideo) {
                    if(previousOrientation!=null)activity?.requestedOrientation = previousOrientation
                    bars?.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
        BackHandler(fullscreen || locked) { if(locked)locked=false else fullscreen=false }
        Box(Modifier.fillMaxSize().background(Color.Black).then(if(fullscreen)Modifier else Modifier.safeDrawingPadding())) {
            Box(Modifier.fillMaxSize()) {
                HorizontalPager(state = pager, key = { page -> queue.getOrNull(page)?.id ?: "pending-gallery-page:$page" },
                    beyondViewportPageCount = 0, userScrollEnabled = pagerReady && !zoomed && !fullscreen && !locked,
                    modifier = Modifier.fillMaxSize()) { page ->
                    val row = queue.getOrNull(page) ?: return@HorizontalPager
                    if(!authorized())return@HorizontalPager
                    if (row.kind == "IMAGE") key(row.id, pager.settledPage) {
                        ZoomablePhoto(row, photos, page+1, queue.size,
                            onZoomedChanged = { if(page==pager.currentPage)zoomed=it },
                            modifier = Modifier.fillMaxSize(), showMetadata = false, onTap = { chrome = !chrome },rotationDegrees=if(row.id==item.id)photoRotation else 0)
                    } else if (pagerReady && row.id==item.id && page==pager.settledPage && !pager.isScrollInProgress) key(row.id) {
                        var uri by remember(row.id) { mutableStateOf<Uri?>(null) }
                        var failed by remember(row.id) { mutableStateOf(false) }
                        var revision by remember(row.id) { mutableStateOf(0) }
                        LaunchedEffect(row.id,revision) {
                            try {
                                requireCatalogAccess(authorized)
                                val file=withContext(Dispatchers.IO){ownedViewerFile(context,row,"VIDEO")}
                                requireCatalogAccess(authorized)
                                uri=Uri.fromFile(file);failed=false
                                diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIEWER_FILE_READY,verbose=true)
                            }catch(c: CancellationException){throw c}catch(_: Exception){failed=true;diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIEWER_FILE_FAILED)}
                        }
                        val verified=uri
                        if(verified!=null && authorized())LocalVideoPlayer(row,authorized,catalog,onPosition,
                            playOnOpen,onAutoNext,verified,fullscreen,locked,{locked=it},{fullscreen=it},{landscape=it},
                            modifier=Modifier.fillMaxSize(),galleryPagingEnabled=true,
                            onControlsVisibilityChanged={chrome=it},
                            onPreviousVideo=if(hasPreviousVideo && onVideoNeighbor!=null){{playing->if(authorized())onVideoNeighbor(-1,playing)}} else null,
                            onNextVideo=if(hasNextVideo && onVideoNeighbor!=null){{playing->if(authorized())onVideoNeighbor(1,playing)}} else null,
                            repeatOne=repeatOne,requestedSpeed=speed,onAudioTrackCountChanged={audioTrackCount=it},
                            galleryCommand=command,menuOpen=menu)
                        else Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                            if(failed)TextButton(onClick={failed=false;revision++}) {Text("Не удалось открыть. Повторить")}
                            else CircularProgressIndicator()
                        }
                    } else Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                        PrivateMediaThumbnail(row,photos,ContentScale.Fit){}
                        Icon(Icons.Rounded.PlayArrow,null,Modifier.size(48.dp),Color.White)
                    }
                }
                if(chrome && !locked && authorized()) {
                    val date=Instant.ofEpochMilli(item.createdAt ?: item.addedAt).atZone(ZoneId.systemDefault())
                    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(viewerOverlayColor)) {
                        GalleryV10Header(date.format(DateTimeFormatter.ofPattern("d MMMM yyyy",java.util.Locale("ru"))),
                            date.format(DateTimeFormatter.ofPattern("HH:mm")),onBack=onBack,onRotate={
                                if(item.kind=="IMAGE")photoRotation=(photoRotation+90)%360 else rotateVideo=!rotateVideo
                            })
                    }
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(viewerOverlayColor)) {
                        GalleryV10Bottom(item.favorite,onShare?.let{action->{if(authorized())action()}},
                            onMetadata?.let{action->{if(authorized())action(ViewerMetadataField.TAGS)}},
                            onFavorite?.let{action->{if(authorized())action()}},
                            onTrash?.let{action->{if(authorized())action()}},{menu=true})
                    }
                }
                if(menu && authorized())GalleryV10Popup(isPhoto=item.kind=="IMAGE",repeatOne=repeatOne,speed=speed,
                    allowCollection=onMetadata!=null,audioTrackCount=audioTrackCount,onDismiss={menu=false},
                    onSpeed={if(authorized()){speed=it;menu=false}},onAction={action->
                        if(authorized())when(action) {
                            "loop" -> repeatOne=!repeatOne
                            "info" -> {menu=false;info=true}
                            "album" -> {menu=false;onMetadata?.invoke(ViewerMetadataField.COLLECTIONS)}
                            "aspect","time","tracks" -> {menu=false;commandSeq++;command=commandSeq to action}
                            else -> Unit
                        }
                    })
            }
        }
        if(info && authorized())MlCatalogInfo(item,catalog,authorized,onClose={info=false},onMetadata=onMetadata?.let { edit ->
            { field -> info=false;edit(field) }
        })
    }
}

@Composable
private fun MlCatalogInfo(item: MediaEntity,catalog: CatalogDatabase,authorized: () -> Boolean,
    onClose: () -> Unit,onMetadata: ((ViewerMetadataField)->Unit)?) {
    val context=LocalContext.current
    var relations by remember(item.id) {mutableStateOf<List<Pair<ViewerMetadataField,String>>?>(null)}
    var error by remember(item.id) {mutableStateOf(false)}
    LaunchedEffect(item.id) {
        try {
            requireCatalogAccess(authorized)
            val metadata=catalog.organizationDao().materialMetadata(item)
            val collections=catalog.relationsDao().materialCollections(item.id)
            val people=catalog.relationsDao().materialPeople(item.id)
            requireCatalogAccess(authorized)
            relations=listOf(ViewerMetadataField.CATEGORY to metadata.category,
                ViewerMetadataField.TAGS to metadata.tags.joinToString(", "),
                ViewerMetadataField.COLLECTIONS to collections.joinToString(", "){it.name},
                ViewerMetadataField.PEOPLE to people.joinToString(", "){it.name})
        } catch(c: CancellationException){throw c}catch(_: Exception){error=true}
    }
    AlertDialog(onDismissRequest=onClose,title={Text("Сведения")},text={
        Column(Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(item.originalName)
            if(item.title!=item.originalName)Text(item.title)
            if(item.width!=null && item.height!=null)Text("${item.width} × ${item.height}")
            Text(Formatter.formatFileSize(context,item.sizeBytes))
            HorizontalDivider()
            relations?.forEach { (field,value) ->
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Icon(when(field){
                        ViewerMetadataField.CATEGORY->Icons.Rounded.FolderOpen
                        ViewerMetadataField.TAGS->ArcanumTagIcon
                        ViewerMetadataField.COLLECTIONS->Icons.Rounded.CollectionsBookmark
                        ViewerMetadataField.PEOPLE->Icons.Rounded.People
                        else->Icons.Rounded.Info
                    },null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f)) {
                        Text(when(field){ViewerMetadataField.CATEGORY->"Категория";ViewerMetadataField.TAGS->"Теги"
                            ViewerMetadataField.COLLECTIONS->"Коллекции";ViewerMetadataField.PEOPLE->"Люди";else->"Сведения"},
                            style=MaterialTheme.typography.labelMedium)
                        Text(value.ifBlank{"Не назначено"},style=MaterialTheme.typography.bodyMedium)
                    }
                    if(onMetadata!=null)IconButton(onClick={if(authorized())onMetadata(field)}) {Icon(Icons.Rounded.Edit,"Изменить")}
                }
            }
            if(relations==null && !error)CircularProgressIndicator()
            if(error)Text("Не удалось загрузить сведения",color=MaterialTheme.colorScheme.error)
        }
    },confirmButton={TextButton(onClick=onClose){Text("Закрыть")}})
}

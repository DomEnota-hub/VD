package com.domenota.arcanum

import android.content.pm.ActivityInfo
import android.os.Build
import android.view.WindowManager
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import android.net.Uri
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
import androidx.room.withTransaction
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
    mediaReady:Boolean=true,
    onCover:((Long)->Unit)?=null,
) {
    if (!authorized()) return
    val queue = remember(media, item.id) {
        val rows = media.filter { it.kind in setOf("IMAGE","VIDEO") }.distinctBy { it.id }
        if (rows.any { it.id == item.id }) rows.map { if(it.id==item.id)item else it }
        else listOf(item) + rows
    }
    val ids = queue.map { it.id }
    val pager = rememberPagerState(initialPage = ids.indexOf(item.id).coerceAtLeast(0), pageCount = { queue.size })
    val prefetchContext=LocalContext.current
    LaunchedEffect(item.id){if(item.kind=="VIDEO" && authorized())
        (prefetchContext.applicationContext as? ArcanumApplication)?.integrityRuntime?.pause("Пауза: просмотр видео")
    }
    val openStarted=remember(item.id){android.os.SystemClock.elapsedRealtime()}
    LaunchedEffect(item.id,ids) {
        if(item.kind=="IMAGE" && photoPrefs(prefetchContext).getBoolean("prefetch",true)) {
            val index=ids.indexOf(item.id)
            listOfNotNull(queue.getOrNull(index-1),queue.getOrNull(index+1)).filter {it.kind=="IMAGE"}.forEach {neighbor->
                if(authorized())try{photos.prefetch(neighbor)}catch(c:CancellationException){throw c}catch(_:Exception){}
            }
        }
    }
    var pagerReady by remember(ids) { mutableStateOf(false) }
    var playbackOwnsPager by remember(item.id){mutableStateOf(false)}
    var videoFrameReady by remember(item.id){mutableStateOf(false)}
    val chromeState=rememberSaveable { mutableStateOf(true) }
    var chrome by chromeState
    val chromeOpacity=remember { Animatable(1f) }
    var zoomed by remember { mutableStateOf(false) }
    var fullscreen by rememberSaveable(item.id) { mutableStateOf(false) }
    var locked by rememberSaveable(item.id) { mutableStateOf(false) }
    LaunchedEffect(chrome,locked) {
        if(chrome && !locked) chromeOpacity.animateTo(1f,tween(180))
        else if(locked)chromeOpacity.snapTo(0f) else chromeOpacity.animateTo(0f,tween(120))
    }
    var landscape by rememberSaveable(item.id) { mutableStateOf(false) }
    var menu by remember(item.id) { mutableStateOf(false) }
    var info by remember(item.id) { mutableStateOf(false) }
    var photoRotation by rememberSaveable(item.id){mutableStateOf(0)}

    var repeatOne by remember(item.id){mutableStateOf(false)}
    var speed by remember(item.id){mutableStateOf(1f)}
    var audioTrackCount by remember(item.id){mutableStateOf(0)}
    var command by remember(item.id){mutableStateOf<Pair<Int,String>?>(null)}
    var commandSeq by remember(item.id){mutableStateOf(0)}
    var coverRequest by remember(item.id){mutableStateOf<Pair<Int,String>?>(null)}
    val diagnostics=(prefetchContext.applicationContext as? ArcanumApplication)?.diagnostics
    DisposableEffect(item.id) { diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIEWER_MOUNT); onDispose { diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIEWER_UNMOUNT) } }
    LaunchedEffect(chrome,locked,fullscreen){if(!chrome || locked || fullscreen)menu=false}
    LaunchedEffect(item.id){chrome=true;if(authorized())diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIEWER_OPENED,value=if(item.kind=="VIDEO")2L else 1L)}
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
    ViewerViewportWindow(onBack) {
        val context = LocalContext.current
        val view = LocalView.current
        val activity = remember(context) { context.findMlViewerActivity() }
        val dialogWindow = (view.parent as? DialogWindowProvider)?.window
        val window = dialogWindow ?: activity?.window
        val isLandscape = compactLandscapeViewport()
        // Explicit full-window geometry: only the overlays consume insets.
        // Never modify FLAG_SECURE or transfer the viewer to a different Activity.
        DisposableEffect(window,activity) {
            val oldOrientation=activity?.requestedOrientation
            val bars=window?.let{WindowInsetsControllerCompat(it,it.decorView)}
            val oldBehavior=bars?.systemBarsBehavior
            val oldStatusIcons=bars?.isAppearanceLightStatusBars
            val oldNavIcons=bars?.isAppearanceLightNavigationBars
            @Suppress("DEPRECATION")
            val oldStatus=window?.statusBarColor
            @Suppress("DEPRECATION")
            val oldNav=window?.navigationBarColor
            val oldStatusContrast=if(Build.VERSION.SDK_INT>=29)window?.isStatusBarContrastEnforced else null
            val oldNavContrast=if(Build.VERSION.SDK_INT>=29)window?.isNavigationBarContrastEnforced else null
            dialogWindow?.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT)
            onDispose {
                if(oldOrientation!=null)activity?.requestedOrientation=oldOrientation
                if(window!=null && bars!=null) {
                    @Suppress("DEPRECATION")
                    if(oldStatus!=null)window.statusBarColor=oldStatus
                    @Suppress("DEPRECATION")
                    if(oldNav!=null)window.navigationBarColor=oldNav
                    if(oldBehavior!=null)bars.systemBarsBehavior=oldBehavior
                    if(oldStatusIcons!=null)bars.isAppearanceLightStatusBars=oldStatusIcons
                    if(oldNavIcons!=null)bars.isAppearanceLightNavigationBars=oldNavIcons
                    if(Build.VERSION.SDK_INT>=29) {
                        if(oldStatusContrast!=null)window.isStatusBarContrastEnforced=oldStatusContrast
                        if(oldNavContrast!=null)window.isNavigationBarContrastEnforced=oldNavContrast
                    }
                    bars.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
        LaunchedEffect(window,fullscreen,chrome,locked,isLandscape,item.kind) {
            if(window!=null) {
                @Suppress("DEPRECATION")
                window.statusBarColor=android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                window.navigationBarColor=android.graphics.Color.TRANSPARENT
                if(Build.VERSION.SDK_INT>=29) {
                    window.isStatusBarContrastEnforced=false
                    window.isNavigationBarContrastEnforced=false
                }
                val bars=WindowInsetsControllerCompat(window,window.decorView)
                bars.isAppearanceLightStatusBars=false
                bars.isAppearanceLightNavigationBars=false
                bars.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if(fullscreen || !chrome || locked)bars.hide(WindowInsetsCompat.Type.systemBars())
                else if(isLandscape) {
                    bars.hide(WindowInsetsCompat.Type.statusBars())
                    if(item.kind=="VIDEO")bars.hide(WindowInsetsCompat.Type.navigationBars())
                    else bars.show(WindowInsetsCompat.Type.navigationBars())
                } else bars.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        DisposableEffect(fullscreen,landscape,activity) {
            val prior=activity?.requestedOrientation
            if(fullscreen)activity?.requestedOrientation=if(landscape)ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            onDispose {if(fullscreen && prior!=null)activity?.requestedOrientation=prior}
        }
        BackHandler { if(locked)locked=false else if(fullscreen)fullscreen=false else onBack() }
        Box(Modifier.fillMaxSize().background(Color.Black).testTag("viewer_viewport").onSizeChanged { size ->
            diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIEWER_BOUNDS,value=size.width.toLong(),total=size.height.toLong(),verbose=true)
        }) {
                HorizontalPager(state = pager, key = { page -> queue.getOrNull(page)?.id ?: "pending-gallery-page:$page" },
                    beyondViewportPageCount = 0, userScrollEnabled = VideoGesturePolicy.galleryCanPage(pagerReady && mediaReady,zoomed,locked,playbackOwnsPager) && !fullscreen && (item.kind!="VIDEO" || videoFrameReady),
                    modifier = Modifier.fillMaxSize()) { page ->
                    val queued = queue.getOrNull(page) ?: return@HorizontalPager
                    val row=if(queued.id==item.id)item else queued
                    if(!authorized())return@HorizontalPager
                    if (row.kind == "IMAGE") key(row.id) {
                        ZoomablePhoto(row, photos, page+1, queue.size,
                            onZoomedChanged = { if(page==pager.currentPage)zoomed=it },
                            modifier = Modifier.fillMaxSize(), showMetadata = false, onTap = { if(authorized() && row.id==item.id)chrome = !chrome },rotationDegrees=if(row.id==item.id)photoRotation else 0)
                    } else Box(Modifier.fillMaxSize().background(Color.Black),contentAlignment=Alignment.Center) {
                        if(row.id!=item.id && (item.kind!="VIDEO" || videoFrameReady))PrivateMediaThumbnail(row,photos,ContentScale.Fit){}
                    }
                }
                if(item.kind=="VIDEO" && authorized()) key(item.id) {
                        val row=item
                        var uri by remember(row.id) { mutableStateOf<Uri?>(null) }
                        var failed by remember(row.id) { mutableStateOf(false) }
                        var revision by remember(row.id) { mutableStateOf(0) }
                        LaunchedEffect(row.id,revision) {
                            try {
                                requireCatalogAccess(authorized)
                                val file=withContext(Dispatchers.IO){ownedViewerFile(context,row,"VIDEO")}
                                requireCatalogAccess(authorized)
                                uri=Uri.fromFile(file);failed=false
                                diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIEWER_FILE_READY,durationMs=android.os.SystemClock.elapsedRealtime()-openStarted,verbose=true)
                            }catch(c: CancellationException){throw c}catch(_: Exception){failed=true;diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIEWER_FILE_FAILED)}
                        }
                        val verified=uri
                        if(verified!=null && authorized())LocalVideoPlayer(row,authorized,catalog,onPosition,
                            playOnOpen,onAutoNext,verified,fullscreen,locked,{locked=it},{fullscreen=it},{landscape=it},
                            modifier=Modifier.fillMaxSize(),galleryPagingEnabled=true,
                            // The player mutates the same state directly; no delayed mirror callback.
                            onPreviousVideo=if(hasPreviousVideo && onVideoNeighbor!=null){{playing->if(authorized())onVideoNeighbor(-1,playing)}} else null,
                            onNextVideo=if(hasNextVideo && onVideoNeighbor!=null){{playing->if(authorized())onVideoNeighbor(1,playing)}} else null,
                            repeatOne=repeatOne,requestedSpeed=speed,onAudioTrackCountChanged={audioTrackCount=it},
                            galleryCommand=command,menuOpen=menu,galleryChromeState=chromeState,galleryChromeOpacity={chromeOpacity.value},
                            onPlaybackGestureOwnershipChanged={playbackOwnsPager=it},onFirstFrameReady={ready->
                                if(ready && !videoFrameReady && authorized())diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_FIRST_FRAME,durationMs=android.os.SystemClock.elapsedRealtime()-openStarted,verbose=true)
                                videoFrameReady=ready
                            },coverRequest=coverRequest,onCoverPosition={time->coverRequest=null;if(authorized())onCover?.invoke(time)},
                            onGallerySwipe=if(mediaReady && pagerReady && !locked && !fullscreen && queue.size>1){{delta-> if(authorized() && !pager.isScrollInProgress) queue.getOrNull(pager.settledPage+delta)?.let(onSelect) }}else null)
                        else Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                            if(failed)Column(Modifier.padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                                ErrorNotice("Не удалось открыть видео")
                                TextButton(onClick={if(authorized()){failed=false;revision++}}){Text("Повторить")}
                            }
                        }
                }
                if(authorized() && (item.kind!="VIDEO" || videoFrameReady)) {
                    val date=Instant.ofEpochMilli(item.createdAt ?: item.addedAt).atZone(ZoneId.systemDefault())
                    ViewerActionOverlay(
                        visible=chrome && !locked && !fullscreen,
                        video=item.kind=="VIDEO",landscape=isLandscape,
                        date=date.format(DateTimeFormatter.ofPattern("d MMMM yyyy",java.util.Locale("ru"))),
                        time=date.format(DateTimeFormatter.ofPattern("HH:mm")),
                        favorite=item.favorite,onBack=onBack,onRotate={
                            if(authorized()) {
                                if(item.kind=="IMAGE")photoRotation=(photoRotation+90)%360
                                else activity?.requestedOrientation=if(isLandscape)ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                    else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            }
                        },
                        onShare=onShare?.let{action->{if(authorized())action()}},
                        onTags=onMetadata?.let{action->{if(authorized())action(ViewerMetadataField.TAGS)}},
                        onFavorite=onFavorite?.let{action->{if(authorized())action()}},
                        onDelete=onTrash?.let{action->{if(authorized())action()}},
                        onMenu={if(authorized())menu=true},opacity=chromeOpacity.value
                    )
                }
                if(menu && chrome && !locked && !fullscreen && authorized() && (item.kind!="VIDEO" || videoFrameReady))Box(Modifier.matchParentSize().zIndex(2f)) { GalleryV10Popup(isPhoto=item.kind=="IMAGE",repeatOne=repeatOne,speed=speed,
                    allowCollection=onMetadata!=null,allowCover=onCover!=null,audioTrackCount=audioTrackCount,onDismiss={menu=false},
                    onSpeed={if(authorized()){speed=it;menu=false}},onAction={action->
                        if(authorized())when(action) {
                            "loop" -> repeatOne=!repeatOne
                            "info" -> {menu=false;info=true}
                            "cover" -> {menu=false;commandSeq++;coverRequest=commandSeq to "cover"}
                            "album" -> {menu=false;onMetadata?.invoke(ViewerMetadataField.COLLECTIONS)}
                            "aspect","time","tracks" -> {menu=false;commandSeq++;command=commandSeq to action}
                            else -> Unit
                        }
                    })
                }
        }
        if(info && authorized())MlCatalogInfo(item,catalog,authorized,onClose={info=false},onMetadata=onMetadata?.let { edit ->
            { field -> info=false;edit(field) }
        },onLeaveViewer=onBack)
    }
}

@Composable
private fun ViewerViewportWindow(onBack:()->Unit,content:@Composable ()->Unit) {
    if(LocalViewerInActivity.current)content() else ProtectedFullscreenWindow(onBack,immersive=true,content=content)
}

@Composable
internal fun MlCatalogInfo(item: MediaEntity,catalog: CatalogDatabase,authorized: () -> Boolean,
    onClose: () -> Unit,onMetadata: ((ViewerMetadataField)->Unit)?,onLeaveViewer:(()->Unit)?=null,
    onOpenMedia:((MediaEntity)->Unit)?=null) {
    val context=LocalContext.current
    val navigate=LocalFileRelationNavigation.current
    val photos=remember(context,catalog){PrivatePhotos(context,authorized)}
    DisposableEffect(photos){onDispose{photos.clearMemory()}}
    var relations by remember(item.id) {mutableStateOf<List<FileRelationGroup>?>(null)}
    var error by remember(item.id) {mutableStateOf(false)}
    var actual by remember(item.id){mutableStateOf<MediaEntity?>(null)}
    var link by remember(item.id){mutableStateOf<String?>(null)}
    var linkError by remember(item.id){mutableStateOf(false)}
    var copyError by remember(item.id){mutableStateOf(false)}
    LaunchedEffect(item.id) {
        try {
            requireCatalogAccess(authorized)
            val snapshot=catalog.withTransaction {
                val current=requireNotNull(catalog.mediaDao().find(item.id))
                check(current.trashedAt==null)
                val groups=loadFileRelationGroups(catalog,current,authorized)
                val source=catalog.materialLinks().find(item.id)
                Triple(current,groups,source)
            }
            requireCatalogAccess(authorized)
            actual=snapshot.first;relations=snapshot.second;link=snapshot.third
        } catch(c: CancellationException){throw c}catch(_: Exception){error=true}
    }
    if(!authorized())return
    ProtectedFullscreenWindow(onDismissRequest=onClose){
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
            BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = compactLandscapeViewport() && maxWidth >= 480.dp
            Column(Modifier.fillMaxSize()){
                Row(Modifier.fillMaxWidth().padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick=onClose){Icon(Icons.AutoMirrored.Rounded.ArrowBack,"Назад")}
                    Text("О файле",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                }
                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                val mediaHeader: @Composable ()->Unit = {
                    actual?.let{current->
                        FileInfoMediaHeader(current,photos,authorized,onOpen={
                            if(authorized()){
                                if(onOpenMedia!=null)onOpenMedia(current) else onClose()
                            }
                        }, maxPreviewHeight=if(wide)160.dp else 260.dp)
                        Text(materialLinkIdentifier(current.title).ifBlank{materialLinkIdentifier(current.originalName)},
                            style=if(wide)MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
                    }
                }
                val details: @Composable ()->Unit = {
                    relations?.forEach { group ->
                        val field=group.field
                        Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
                            Column(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp)){
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    Icon(when(field){
                                        ViewerMetadataField.CATEGORY->Icons.Rounded.FolderOpen
                                        ViewerMetadataField.TAGS->ArcanumTagIcon
                                        ViewerMetadataField.COLLECTIONS->Icons.Rounded.CollectionsBookmark
                                        ViewerMetadataField.PEOPLE->Icons.Rounded.People
                                        else->Icons.Rounded.Info
                                    },null,Modifier.size(20.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(when(field){ViewerMetadataField.CATEGORY->"Категория";ViewerMetadataField.TAGS->"Теги"
                                        ViewerMetadataField.COLLECTIONS->"Коллекции";ViewerMetadataField.PEOPLE->"Люди";else->"Сведения"},
                                        Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
                                    if(onMetadata!=null)IconButton(onClick={if(authorized())onMetadata(field)}){Icon(Icons.Rounded.Edit,"Изменить")}
                                }
                                val portrait: (@Composable (FileRelationTarget) -> Unit)? =
                                    if (field == ViewerMetadataField.PEOPLE) {
                                        { target -> PersonPortrait(catalog, target.id, authorized, Modifier.size(28.dp)) }
                                    } else null
                                FileRelationRows(group.targets, enabled = navigate != null && authorized(), leading = portrait) { target ->
                                    if(authorized() && navigate!=null){
                                        onClose();onLeaveViewer?.invoke();navigate(target)
                                    }
                                }
                            }
                        }
                    }
                    link?.takeIf{it.isNotBlank()}?.let{url->
                        Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
                            Row(Modifier.fillMaxWidth().padding(start=12.dp,end=4.dp,top=8.dp,bottom=8.dp),
                                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                                Icon(Icons.Rounded.Link,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                                Column(Modifier.weight(1f)){
                                    Text("Ссылка",style=MaterialTheme.typography.labelMedium)
                                    Text(url,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.primary)
                                }
                                IconButton(enabled=authorized(),onClick={
                                    if(authorized()){
                                        copyError=!copyMaterialSourceToClipboard(context,url,authorized)
                                        if(!copyError && Build.VERSION.SDK_INT<33)
                                            android.widget.Toast.makeText(context,"Ссылка скопирована",android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }){Icon(Icons.Rounded.ContentCopy,"Копировать ссылку",tint=MaterialTheme.colorScheme.primary)}
                                IconButton(enabled=authorized(),onClick={
                                    if(authorized())try{
                                        val address=requireNotNull(materialSourceOpenUrl(url))
                                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,Uri.parse(address)).addCategory(android.content.Intent.CATEGORY_BROWSABLE))
                                        linkError=false
                                    }catch(_:Exception){linkError=true}
                                }){Icon(Icons.Rounded.OpenInNew,"Открыть ссылку",tint=MaterialTheme.colorScheme.primary)}
                            }
                        }
                        if(linkError)ErrorNotice("Не удалось открыть ссылку")
                        if(copyError)ErrorNotice("Не удалось скопировать ссылку")
                    }
                    if(relations==null && !error)CircularProgressIndicator()
                    if(error)ErrorNotice("Не удалось загрузить сведения")
                }
                if(wide) {
                    Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal=12.dp,vertical=6.dp),
                        horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(0.9f).fillMaxHeight().verticalScroll(rememberScrollState()),
                            verticalArrangement=Arrangement.spacedBy(6.dp)){mediaHeader()}
                        Column(Modifier.weight(1.3f).fillMaxHeight().verticalScroll(rememberScrollState()).testTag("file_info_landscape_details"),
                            verticalArrangement=Arrangement.spacedBy(6.dp)){details()}
                    }
                } else Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement=Arrangement.spacedBy(12.dp)){mediaHeader();details()}
            }
        }
            }
    }
}

/** Explicit user action only; do not expose private source addresses in clipboard previews. */
internal fun copyMaterialSourceToClipboard(context:android.content.Context,url:String,authorized:()->Boolean):Boolean {
    if(!authorized() || materialSourceOpenUrl(url)==null)return false
    return try{
        val clip=android.content.ClipData.newPlainText("Ссылка",url)
        clip.description.extras=android.os.PersistableBundle().apply{
            putBoolean("android.content.extra.IS_SENSITIVE",true)
        }
        if(!authorized())return false
        val clipboard=context.getSystemService(android.content.ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(clip)
        true
    }catch(_:Exception){false}
}

@Composable
private fun FileInfoMediaHeader(item:MediaEntity,photos:PrivatePhotos,authorized:()->Boolean,onOpen:()->Unit,maxPreviewHeight:androidx.compose.ui.unit.Dp=260.dp){
    val supported=item.kind in setOf("VIDEO","IMAGE","PDF")
    Surface(onClick={if(authorized())onOpen()},enabled=supported && authorized(),
        shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceVariant,
        border=androidx.compose.foundation.BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant),
        modifier=Modifier.fillMaxWidth().testTag("file_info_media")){
        Box(Modifier.fillMaxWidth().heightIn(max=maxPreviewHeight).aspectRatio(16f/9f),contentAlignment=Alignment.Center){
            if(authorized())PrivateMediaThumbnail(item,photos,ContentScale.Fit){}
            if(supported)Surface(shape=androidx.compose.foundation.shape.CircleShape,color=Color.Black.copy(alpha=.65f),
                modifier=Modifier.size(56.dp)){
                Box(contentAlignment=Alignment.Center){
                    Icon(when(item.kind){"VIDEO"->Icons.Rounded.PlayArrow;"PDF"->Icons.Rounded.MenuBook;else->Icons.Rounded.Fullscreen},
                        if(item.kind=="VIDEO")"Воспроизвести" else "Открыть материал",tint=Color.White,modifier=Modifier.size(30.dp))
                }
            }
        }
    }
}

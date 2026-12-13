package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.ImportSeriesPlan
import com.domenota.arcanum.database.ImportAssignments
import com.domenota.arcanum.database.validMaterialSourceUrl
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.ImportMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOf

/**
 * Functional picker surface. Mount only inside the authorized catalog route.
 * No rememberSaveable for source metadata; disposal clears selection and thumbnails.
 * The caller owns permission dialogs, durable enqueue and lifecycle authorization.
 */
@Composable
internal fun GalleryPickerScreen(
    data: GalleryPickerData,
    isAuthorized: () -> Boolean,
    onRequestPermissions: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: suspend (List<ImportSource>, ImportMode) -> Unit,
    thumbnailLoader: GalleryThumbnailLoader? = null,
    permissionRevision: Int = 0,
    catalog: CatalogDatabase?=null,
    onConfirmSeries: (suspend (List<ImportSource>,ImportMode,ImportSeriesPlan)->Unit)?=null,
    onRequestOriginal: (()->Unit)?=null,
    onBatchConfirm: (suspend (List<ImportSource>,ImportMode,ImportSeriesPlan?,ImportDuplicatePolicy)->Unit)?=null,
    onAssignedBatchConfirm:(suspend (List<ImportSource>,ImportMode,ImportSeriesPlan?,ImportDuplicatePolicy,ImportAssignments)->Unit)?=null,
    draft:ImportDraft?=null
) {
    val owner=remember(data,draft){draft ?: ImportDraft()}
    val selection = owner.selection
    val coroutineScope = rememberCoroutineScope()
    var scopes by remember(data) { mutableStateOf(emptyList<GalleryScope>()) }
    var active by remember(data) { mutableStateOf<GalleryScope?>(null) }
    var grants by remember(data) { mutableStateOf(GalleryPermissions(GalleryAccess.NONE, GalleryAccess.NONE)) }
    var albums by remember(data) { mutableStateOf(emptyList<GalleryAlbum>()) }
    var showAlbums by remember { mutableStateOf(false) }
    var albumLabel by remember { mutableStateOf<String?>(null) }
    var searchOpen by remember { mutableStateOf(false) }
    var term by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var columns by remember { mutableIntStateOf(3) }
    val sortPrefs=androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("gallery_sort",android.content.Context.MODE_PRIVATE)
    var sort by remember(data){mutableStateOf(GallerySort.entries.firstOrNull{it.name==sortPrefs.getString("key","DATE")} ?: GallerySort.DATE)}
    var reverse by remember(data){mutableStateOf(sortPrefs.getBoolean("reverse",false))}
    var sortMenu by remember{mutableStateOf(false)}
    LaunchedEffect(term) { kotlinx.coroutines.delay(220); searchQuery=term.trim() }
    var reload by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var validatedRevision by remember(data){mutableStateOf<Int?>(null)}
    var bulkJob by remember { mutableStateOf<Job?>(null) }
    var bulkCount by remember { mutableIntStateOf(0) }
    var confirming by owner::confirming
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }

    DisposableEffect(selection, thumbnailLoader) {
        onDispose { if(draft==null)selection.clear(); thumbnailLoader?.clear() }
    }
    fun chooseScope(scope: GalleryScope, label:String?=null) {
        active = scope.copy(nameQuery="")
        albumLabel=label
        showAlbums = false
        reload++
    }

    LaunchedEffect(data, permissionRevision) {
        // Recheck all retained sources when the authorized route is mounted or grants change.
        validatedRevision=null
        val oldBulk = bulkJob
        oldBulk?.cancel()
        oldBulk?.join()
        val previous=selection.snapshot()
        confirming=false
        thumbnailLoader?.clear()
        showAlbums = false
        albumLabel=null;term="";searchQuery=""
        active = null
        scopes = emptyList()
        albums = emptyList()
        loading = true
        error = false
        try {
            if (!isAuthorized()) throw ImportAccessDenied()
            grants = data.permissions()
            scopes = data.scopes()
            active = scopes.firstOrNull()
            if(previous.isNotEmpty()){
                val valid=if(data is GallerySources)data.revalidate(previous) else emptyList()
                if(!isAuthorized())throw ImportAccessDenied()
                selection.clear();selection.addAll(valid)
                if(valid==previous)confirming=owner.sourceIdentity==previous
                else {owner.closeConfirmation();error=true}
            }
            validatedRevision=permissionRevision
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { selection.clear();owner.closeConfirmation();error = true }
        finally { loading = false }
    }

    LaunchedEffect(data, active, reload, permissionRevision, showAlbums) {
        val scope = active ?: return@LaunchedEffect
        if (!showAlbums) return@LaunchedEffect
        loading = true
        error = false
        albums = emptyList()
        try {
            if (!isAuthorized()) throw ImportAccessDenied()
            albums = data.albums(scope.copy(bucket = null))
            if (!isAuthorized()) throw ImportAccessDenied()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { error = true }
        finally { loading = false }
    }
    val navScope=active?.copy(nameQuery=searchQuery,sort=if(data.supportsSorting)sort else null,reverse=reverse)
    val latestNavigationScope by rememberUpdatedState(navScope to permissionRevision)
    var navAnchor by remember(navScope,permissionRevision){mutableStateOf<Long?>(null)}
    var navRevision by remember(navScope,permissionRevision){mutableIntStateOf(0)}
    var sortedStart by remember(navScope,permissionRevision){mutableStateOf<Long?>(null)}
    var navTotal by remember(navScope,permissionRevision){mutableIntStateOf(0)}
    var navRank by remember(navScope,permissionRevision){mutableIntStateOf(0)}
    var navBounds by remember(navScope,permissionRevision){mutableStateOf<Pair<java.time.LocalDate,java.time.LocalDate>?>(null)}
    val gridState=remember(navScope){androidx.compose.foundation.lazy.grid.LazyGridState()}
    fun navigate(target:GalleryNavigation?){if(latestNavigationScope==(navScope to permissionRevision) && isAuthorized() && target?.id!=null && target.id<Long.MAX_VALUE){navAnchor=target.id;navRank=target.rank;navTotal=target.total;sortedStart=(target.rank/100*100).toLong();navRevision++}}
    fun jumpRank(index:Int){val current=navScope ?: return;coroutineScope.launch{try{navigate(data.navigation(current,rank=index))}catch(c:CancellationException){throw c}catch(_:Exception){error=true}}}
    fun openCalendar(){val current=navScope ?: return;coroutineScope.launch{try{val info=data.navigation(current,bounds=true);if(latestNavigationScope==(navScope to permissionRevision) && isAuthorized() && info?.firstMs!=null && info.lastMs!=null)navBounds=galleryDay(info.firstMs) to galleryDay(info.lastMs)}catch(c:CancellationException){throw c}catch(_:Exception){error=true}}}
    val mediaFlow = remember(data, navScope, reload, permissionRevision, showAlbums,navRevision) {
        val chosen = navScope
        if (chosen == null || showAlbums) flowOf(PagingData.empty<ImportSource>())
        else Pager(PagingConfig(pageSize = 100, initialLoadSize = 100,
            prefetchDistance = 18, maxSize = 400, enablePlaceholders = false),initialKey=if(chosen.sort!=null)sortedStart else navAnchor?.plus(1)) {
            if(chosen.sort!=null)GallerySortedPagingSource(data,chosen,isAuthorized) else GalleryPagingSource(data, chosen, isAuthorized)
        }.flow
    }
    val media = mediaFlow.collectAsLazyPagingItems()
    LaunchedEffect(navScope,media.loadState.refresh,navRevision,showAlbums){
        if(navScope==null || showAlbums || !data.supportsNavigation || !isAuthorized())return@LaunchedEffect
        try{val info=data.navigation(navScope);if(isAuthorized())navTotal=info?.total ?: 0
            if(media.loadState.refresh is LoadState.NotLoading){navAnchor?.let{id->val index=media.itemSnapshotList.items.indexOfFirst{galleryUriId(it.uri)==id};if(index>=0){gridState.scrollToItem(index);navAnchor=null}}}
        }catch(c:CancellationException){throw c}catch(_:Exception){navTotal=0}
    }
    LaunchedEffect(navScope,media,gridState){if(navScope!=null && data.supportsNavigation)snapshotFlow{val i=gridState.firstVisibleItemIndex;if(i in 0 until media.itemCount)media.peek(i)?.uri?.let(::galleryUriId)else null}.collectLatest{id->
        kotlinx.coroutines.delay(100)
        if(id!=null && isAuthorized())try{data.navigation(navScope,id=id)?.let{navRank=it.rank;navTotal=it.total}}catch(c:CancellationException){throw c}catch(_:Exception){}
    }}
    val refreshing = !showAlbums && media.loadState.refresh is LoadState.Loading
    val busy = loading || refreshing || bulkJob != null || submitting || term.trim()!=searchQuery
    fun cancelOrBack() {
        when {
            submitting -> Unit
            bulkJob != null -> bulkJob?.cancel()
            confirming -> owner.closeConfirmation()
            showAlbums -> showAlbums = false
            else -> onCancel()
        }
    }
    BackHandler { cancelOrBack() }
    navBounds?.takeIf{isAuthorized()}?.let{(first,last)->GalleryCalendar(first,last,{navBounds=null}){day->navBounds=null;val current=navScope;if(current!=null)coroutineScope.launch{try{navigate(data.navigation(current,day=galleryDayBounds(day)))}catch(c:CancellationException){throw c}catch(_:Exception){error=true}}}}

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val compactHeader=if(maxHeight<480.dp) Modifier.heightIn(max=maxHeight*.44f).verticalScroll(rememberScrollState()) else Modifier
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CatalogAction(Icons.Outlined.Close,stringResource(R.string.import_cancel),enabled=!submitting,onClick=::cancelOrBack)
            Text(stringResource(R.string.import_gallery), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f))
            CatalogAction(Icons.Outlined.CalendarToday,"Перейти к дате",enabled=!busy && !showAlbums && navTotal>0){openCalendar()}
            CatalogAction(Icons.Outlined.Search,"Поиск",enabled=!busy && active!=null && !showAlbums){searchOpen=!searchOpen}
            CatalogAction(Icons.Outlined.GridView,"Столбцов: $columns",enabled=!busy){columns=if(columns==4)2 else columns+1}
        }
        Column(Modifier.fillMaxWidth().then(compactHeader),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        if (searchOpen || term.isNotBlank()) OutlinedTextField(term,{term=it.take(160)},modifier=Modifier.fillMaxWidth(),singleLine=true,enabled=bulkJob==null && !submitting,placeholder={Text("Название файла")},trailingIcon={SearchClear(term,bulkJob==null && !submitting){term="";searchQuery=""}})
        if (grants.images == GalleryAccess.SELECTED || grants.videos == GalleryAccess.SELECTED) {
            Text(stringResource(R.string.import_partial_access), style = MaterialTheme.typography.bodySmall)
        }
        if (grants.images != GalleryAccess.FULL || grants.videos != GalleryAccess.FULL) {
            OutlinedButton(onClick = onRequestPermissions, enabled = !busy) {
                Text(stringResource(R.string.import_permissions))
            }
        }
        val originalContext=androidx.compose.ui.platform.LocalContext.current
        if(onRequestOriginal!=null && android.os.Build.VERSION.SDK_INT>=29 &&
            !remember(permissionRevision){hasOriginalMediaAccess(originalContext)}) {
            OutlinedButton(onClick=onRequestOriginal,enabled=!busy) {Text("Доступ к оригиналам")}
        }
        if (scopes.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                scopes.forEach { scope ->
                    val type = stringResource(if (scope.kind == SourceKind.IMAGE) R.string.import_images else R.string.import_videos)
                    FilterChip(selected = active?.copy(bucket = null) == scope, onClick = { chooseScope(scope) },
                        enabled = !busy, label = {
                            Text(if (scopes.map { it.volume }.distinct().size > 1)
                                stringResource(R.string.import_volume_type, type, scope.volume) else type)
                        })
                }
            }
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick={showAlbums=!showAlbums},enabled=!busy && active!=null,modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=10.dp,vertical=5.dp)) {
                    Icon(if(showAlbums)Icons.Outlined.GridView else Icons.Outlined.Folder,null,Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if(showAlbums)"К материалам" else albumLabel ?: "Все альбомы",modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                    Icon(Icons.Outlined.ExpandMore,null,Modifier.size(18.dp))
                }
                CatalogAction(Icons.Outlined.Collections,stringResource(R.string.import_all_type),
                    enabled=!busy && active?.bucket!=null){active?.let {chooseScope(it.copy(bucket=null))}}
                if(data.supportsSorting && !showAlbums)Box{
                    CatalogAction(Icons.Outlined.Sort,"Сортировка",enabled=!busy && active!=null){sortMenu=true}
                    ArcanumMenu(sortMenu,{sortMenu=false}){
                        fun update(value:GallerySort,flipped:Boolean){sort=value;reverse=flipped;sortPrefs.edit().putString("key",value.name).putBoolean("reverse",flipped).apply();sortMenu=false}
                        GallerySort.entries.forEach{value->ArcanumMenuRow(value.label,sort==value,{update(value,if(sort==value)reverse else false)},{Icon(Icons.Outlined.Sort,null)})}
                        HorizontalDivider()
                        ArcanumMenuAction(when(sort){GallerySort.DATE->if(reverse)"Сначала старые" else "Сначала новые";GallerySort.SIZE->if(reverse)"Сначала меньшие" else "Сначала большие";GallerySort.NAME->if(reverse)"Я → А" else "А → Я"},{update(sort,!reverse)},{Icon(Icons.Outlined.SwapVert,null)})
                    }
                }
                CatalogAction(Icons.Outlined.Clear,stringResource(R.string.import_clear),enabled=!busy && selection.count>0,onClick=selection::clear)
            }
        }

        if (error) {
            ErrorNotice(stringResource(R.string.import_read_error))
            CatalogAction(Icons.Outlined.Refresh,stringResource(R.string.import_retry),enabled=!busy && active!=null){reload++}
        }

        if (!showAlbums && active != null) {
            if (media.loadState.append is LoadState.Error || media.loadState.prepend is LoadState.Error)
                TextButton(onClick = { media.retry() }) { Text(stringResource(R.string.import_retry)) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CatalogAction(Icons.Outlined.Checklist,stringResource(R.string.import_select_loaded),
                    enabled=!busy && media.itemCount>0){selection.togglePage(media.itemSnapshotList.items)}
                CatalogAction(Icons.Outlined.SelectAll,if(searchQuery.isNotBlank())"Выбрать все результаты поиска" else stringResource(if(active?.bucket!=null)R.string.import_select_album else R.string.import_select_all),
                    enabled=!busy,onClick={
                    val scope = active?.copy(nameQuery=searchQuery) ?: return@CatalogAction
                    bulkCount = 0
                    error = false
                    bulkJob = coroutineScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                        try {
                            val all = collectGalleryScope(data, scope, isAuthorized) { bulkCount = it }
                            selection.addAll(all)
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { error = true }
                        finally { bulkJob = null }
                    }
                    bulkJob?.start()
                })
            }
        }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                loading || refreshing -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                scopes.isEmpty() -> Text(stringResource(R.string.import_no_gallery),
                    Modifier.align(Alignment.Center))
                showAlbums -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(albums, key = { it.scope.bucket.orEmpty() }) { album ->
                        Card(onClick = { chooseScope(album.scope,album.name ?: "Без названия") }, enabled = !busy) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(album.name ?: stringResource(R.string.import_unnamed_album),
                                    Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(stringResource(R.string.import_album_count, album.count))
                            }
                        }
                    }
                }
                media.loadState.refresh is LoadState.Error -> TextButton(
                    onClick = { media.retry() }, modifier = Modifier.align(Alignment.Center)) {
                    Text(stringResource(R.string.import_retry))
                }
                media.itemCount == 0 -> Text(stringResource(R.string.import_no_items), Modifier.align(Alignment.Center))
                else -> Row(Modifier.fillMaxSize()) {
                LazyVerticalGrid(columns = GridCells.Fixed(columns),state=gridState, modifier = Modifier.weight(1f).fillMaxHeight(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(media.itemCount, key = media.itemKey { it.uri }) { index ->
                        val source = media[index]
                        if (source != null) GalleryTile(source, selection.contains(source), !busy, thumbnailLoader) {
                            selection.toggle(source)
                        }
                    }
                }
                GalleryFastScrollLane(navTotal,navRank,gridState.isScrollInProgress,!busy && isAuthorized(),labelFor={i->if(sort==GallerySort.DATE)navScope?.let{data.navigation(it,rank=i)?.dateMs?.let(::galleryDateText)} else "${i+1} / $navTotal"},onCommit=::jumpRank)
                }
            }
        }
        if (bulkJob != null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(R.string.import_scanned, bulkCount))
            CatalogAction(Icons.Outlined.Close,stringResource(R.string.import_cancel_selection)){bulkJob?.cancel()}
        }

        HorizontalDivider()
        val summary = selection.summary()
        Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.surfaceVariant) {
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(pluralStringResource(R.plurals.import_selected_count, summary.count, summary.count),style=MaterialTheme.typography.titleSmall,maxLines=2)
                    Text(importSizeText(summary), style = MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = { owner.sourceIdentity=selection.snapshot();confirming = true }, enabled = !busy && validatedRevision==permissionRevision && selection.count > 0,shape=RoundedCornerShape(12.dp)) {
                    Text(stringResource(R.string.import_continue))
                }
            }
        }
    }

    }
    if (confirming && validatedRevision==permissionRevision && !loading && isAuthorized()) {
        fun submit(mode: ImportMode,plan: ImportSeriesPlan?,policy:ImportDuplicatePolicy=ImportDuplicatePolicy.ASK,assignments:ImportAssignments=ImportAssignments()) {
            if (!submitting) {
                submitting = true
                coroutineScope.launch {
                    try {
                        if (!isAuthorized()) throw ImportAccessDenied()
                        val selected=selection.snapshot()
                        if(onAssignedBatchConfirm!=null)onAssignedBatchConfirm(selected,mode,plan,policy,assignments)
                        else if(onBatchConfirm!=null)onBatchConfirm(selected,mode,plan,policy)
                        else if(plan!=null)requireNotNull(onConfirmSeries).invoke(selected,mode,plan) else onConfirm(selected,mode)
                        owner.reset()
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { error = true; confirming = false }
                    finally { submitting = false }
                }
            }
        }
        ImportConfirmationDialog(selection.summary(), busy = submitting, onDismiss = {
            if (!submitting) owner.closeConfirmation()
        }, onConfirm = {mode->submit(mode,null)},catalog=catalog,sources=selection.snapshot(),draft=owner,
            authorized=isAuthorized,onPlanConfirm=if(onConfirmSeries!=null){{mode,plan->submit(mode,plan)}} else null,
            onBatchConfirm=if(onBatchConfirm!=null){{mode,plan,policy->submit(mode,plan,policy)}} else null,
            onAssignedBatchConfirm=if(onAssignedBatchConfirm!=null){{mode,plan,policy,assignments->submit(mode,plan,policy,assignments)}} else null)
    }
}

@Composable
private fun GalleryTile(source: ImportSource, selected: Boolean, enabled: Boolean,
                        loader: GalleryThumbnailLoader?, onClick: () -> Unit) {
    // Reset immediately when identity changes; the old image must not label a new item.
    var pixels by remember(source.uri){mutableStateOf(0)}
    val bucket=galleryThumbnailBucket(pixels)
    var bitmap by remember(source, loader) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(source,loader,bucket,pixels>0,enabled) {
        if(pixels>0 && enabled && loader!=null){
            // A transient provider miss should not leave a visible tile blank.
            // Delay happens outside the shared decoder permits and is cancellable.
            for(attempt in 0 until 2){
                if(attempt>0)kotlinx.coroutines.delay(250)
                val ready=loader.load(source,bucket)
                if(ready!=null){bitmap=ready;break}
            }
        }
    }
    Card(Modifier.fillMaxWidth().semantics { this.selected = selected; contentDescription = source.name }
        .clickable(enabled = enabled, role = Role.Checkbox, onClick = onClick),
        shape=RoundedCornerShape(10.dp),border=if(selected)BorderStroke(2.dp,MaterialTheme.colorScheme.primary) else null) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).onSizeChanged{pixels=maxOf(it.width,it.height)}.background(MaterialTheme.colorScheme.surfaceVariant)) {
            val image = bitmap
            if (image != null) Image(image.asImageBitmap(), contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(if (source.kind == SourceKind.IMAGE) Icons.Default.Image else Icons.Default.VideoLibrary,
                contentDescription = null, modifier = Modifier.align(Alignment.Center).size(32.dp))
            if (source.kind==SourceKind.VIDEO)Surface(Modifier.align(Alignment.BottomStart).padding(5.dp),shape=RoundedCornerShape(5.dp),color=Color.Black.copy(alpha=.65f)) {
                Icon(Icons.Outlined.PlayArrow,null,Modifier.padding(3.dp).size(18.dp),tint=Color.White)
            }
            Surface(Modifier.align(Alignment.TopEnd).padding(6.dp).size(23.dp),shape=CircleShape,
                color=if(selected)MaterialTheme.colorScheme.primary else Color.Black.copy(alpha=.35f),
                border=BorderStroke(1.5.dp,if(selected)MaterialTheme.colorScheme.primary else Color.White.copy(alpha=.8f))) {
                if(selected)Icon(Icons.Outlined.Check,contentDescription=stringResource(R.string.import_selected),modifier=Modifier.padding(3.dp),tint=MaterialTheme.colorScheme.onPrimary)
                else Box(Modifier.fillMaxSize())
            }
        }
     }
}

/** Shared with the SAF/Share confirmation; each fresh confirmation defaults to MOVE. */
@Composable
internal fun ImportConfirmationDialog(summary: SourceSummary, busy: Boolean,
                                      onDismiss: () -> Unit, onConfirm: (ImportMode) -> Unit,
                                      catalog: CatalogDatabase?=null,sources: List<ImportSource> = emptyList(),
                                      authorized: ()->Boolean={true},
                                      onPlanConfirm: ((ImportMode,ImportSeriesPlan)->Unit)?=null,
                                      onBatchConfirm: ((ImportMode,ImportSeriesPlan?,ImportDuplicatePolicy)->Unit)?=null,
                                      offeredMoveWrites:Set<String> = emptySet(),
                                      onAssignedBatchConfirm:((ImportMode,ImportSeriesPlan?,ImportDuplicatePolicy,ImportAssignments)->Unit)?=null,draft:ImportDraft?=null) {
    val context=androidx.compose.ui.platform.LocalContext.current
    val owner=remember(draft){draft ?: ImportDraft()}
    val mode=owner.mode ?: owner.defaultMode(context)
    var policy by owner::policy
    var preflight by remember(sources,offeredMoveWrites) {mutableStateOf<MovePreflight?>(null)}
    LaunchedEffect(mode,sources,offeredMoveWrites) {
        preflight=null
        if(mode==ImportMode.MOVE && sources.isNotEmpty() && authorized() && TransferAcceptance.EXTERNAL_SOURCE_REMOVAL) {
            try {preflight=inspectMoveSources(context,sources,offeredMoveWrites,authorized)}
            catch(c:kotlinx.coroutines.CancellationException){throw c}
            catch(_:Exception){preflight=MovePreflight(unsupported=sources.size)}
        }
    }
    var assignments by owner::assignments
    var editingAssignment by owner::editingAssignment
    val hasPdf=sources.any{it.kind==SourceKind.PDF}
    val assignmentEnabled=catalog!=null && onAssignedBatchConfirm!=null && sources.isNotEmpty()
    val automatic=importTemplateLabels(catalog,if(assignmentEnabled && !hasPdf)assignments.personIds else emptySet(),authorized)
    val finalTags=effectiveImportTags(assignments.tagIds,automatic.orEmpty())
    val tagsReady=!assignmentEnabled || (automatic!=null && finalTags.size<=100)
    var chooseSeries by owner::chooseSeries
    var seriesId by owner::seriesId
    var seriesName by remember {mutableStateOf("")}
    var sequence by remember {mutableStateOf(false)}
    var cycleReady by remember {mutableStateOf(false)}
    var season by owner::season
    var episode by owner::episode
    val available=catalog!=null && (onPlanConfirm!=null || onBatchConfirm!=null || onAssignedBatchConfirm!=null) && sources.size in 1..500 && sources.all {it.kind==SourceKind.VIDEO}
    LaunchedEffect(seriesId) {
        val id=seriesId
        cycleReady=false
        if(id!=null && catalog!=null && authorized()) {
            val cycle=catalog.relationsDao().collection(id)
            if(authorized() && cycle?.kind=="SERIES") {
                seriesName=cycle.name;sequence=cycle.cycleLayout=="SEQUENCE";cycleReady=true
            }
        }
    }
    val s=if(sequence)0 else season.toIntOrNull();val n=episode.toIntOrNull()
    val plan=if(available && cycleReady && seriesId!=null && s!=null && s>=0 && n!=null && n>=0 && n.toLong()+sources.size-1<=Int.MAX_VALUE)
        ImportSeriesPlan(requireNotNull(seriesId),s,n) else null
    if(editingAssignment=="COLLECTION_KIND" && catalog!=null){
        AssignmentDialog(onDismissRequest={editingAssignment=null},compact=true,title={Text("Коллекция")},text={
            Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                TextButton(enabled=authorized(),modifier=Modifier.fillMaxWidth(),onClick={editingAssignment="COLLECTION"}){Icon(Icons.Outlined.CollectionsBookmark,null);Spacer(Modifier.width(8.dp));Text("Обычная коллекция")}
                if(available)TextButton(enabled=authorized(),modifier=Modifier.fillMaxWidth(),onClick={editingAssignment=null;chooseSeries=true}){Icon(Icons.Outlined.VideoLibrary,null);Spacer(Modifier.width(8.dp));Text("Цикл")}
                if(assignments.collectionId!=null || seriesId!=null)TextButton(enabled=authorized(),modifier=Modifier.fillMaxWidth(),onClick={assignments=assignments.copy(collectionId=null);seriesId=null;editingAssignment=null}){Text("Без коллекции")}
            }
        },confirmButton={SecondaryAction(onClick={editingAssignment=null}){Text("Отмена")}})
        return
    }
    editingAssignment?.let{kind->
        if(catalog!=null && authorized())ImportAssignmentPicker(catalog,kind,assignments,authorized,onClose={editingAssignment=null;owner.pendingIds=null},onApply={
            assignments=it
            if(kind=="COLLECTION" && it.collectionId!=null){seriesId=null;seriesName=""}
            editingAssignment=null;owner.pendingIds=null
        },draft=owner)
        return
    }
    // Never stack the cycle picker over the import confirmation.
    if(chooseSeries && catalog!=null) {
        SeriesPickerDialog(catalog,authorized,onClose={chooseSeries=false},onSelect={
            if(seriesId!=it){cycleReady=false;season="1";episode="1"};seriesId=it;assignments=assignments.copy(collectionId=null);chooseSeries=false
        })
        return
    }
    AssignmentDialog(onDismissRequest = { if (!busy) onDismiss() }, expanded=true,
        title = { Text(stringResource(R.string.import_confirmation)) },
        text = {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(pluralStringResource(R.plurals.material_count, summary.count, summary.count))
                Text(importSizeText(summary))
                ImportMode.entries.forEach { option ->
                    Row(Modifier.fillMaxWidth().selectable(selected = mode == option,
                        enabled = !busy, role = Role.RadioButton, onClick = { owner.mode = option }).testTag("import_mode_${option.name}"),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == option, onClick = null, enabled = !busy)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(if (option == ImportMode.MOVE) R.string.import_move else R.string.import_copy))
                    }
                }
                if(mode==ImportMode.MOVE)Text(if(TransferAcceptance.EXTERNAL_SOURCE_REMOVAL)
                    "Удаляются только подтверждённые исходники после проверки копии." else "Исходники сохранятся.",
                    style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                if(mode==ImportMode.MOVE && sources.isNotEmpty() && TransferAcceptance.EXTERNAL_SOURCE_REMOVAL) {
                    val check=preflight
                    MovePreflightSummary(check)
                    if(check!=null && check.needsAccess+check.unsupported>0) {
                        Text("Без подтверждённого доступа исходники останутся.",style=MaterialTheme.typography.bodySmall)
                        if(check.unsupported>0)TextButton(onClick={owner.mode=ImportMode.COPY},enabled=!busy){Text("Копировать вместо переноса")}
                    }
                }
                if(assignmentEnabled) {
                    val raw=assignments.sourceLink.orEmpty()
                    OutlinedTextField(raw,{assignments=assignments.copy(sourceLink=it.take(2048).takeIf{v->v.isNotEmpty()})},
                        label={Text("Ссылка")},placeholder={Text("Адрес сайта")},singleLine=true,
                        leadingIcon={Icon(Icons.Outlined.Link,null)},trailingIcon={SearchClear(raw){assignments=assignments.copy(sourceLink=null)}},
                        enabled=!busy && authorized(),isError=raw.isNotBlank() && validMaterialSourceUrl(raw)==null,modifier=Modifier.fillMaxWidth().testTag("import_source_link"))
                    if(raw.isNotBlank() && validMaterialSourceUrl(raw)==null)Text("Некорректный адрес",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                }
                if(onBatchConfirm!=null || onAssignedBatchConfirm!=null)SettingsChoiceRow("Дубликаты",policy.name,
                    buildList {
                        if(TransferAcceptance.PRIVATE_SOURCE_REMOVAL)add("SKIP" to "Пропустить")
                        add("KEEP_BOTH" to "Сохранить оба");add("ASK" to "Спрашивать")
                    },!busy){policy=ImportDuplicatePolicy.valueOf(it)}
                if(assignmentEnabled){
                    ImportAssignmentSummary(requireNotNull(catalog),assignments,hasPdf,enabled=!busy && authorized(),authorized=authorized,automatic=automatic,cycleName=seriesId?.let{seriesName.ifBlank{"Цикл"}},onChoose={owner.pendingIds=null;editingAssignment=if(it=="COLLECTION" && available)"COLLECTION_KIND" else it})
                }
                if(available) {
                    if(!assignmentEnabled)TextButton(enabled=!busy,onClick={chooseSeries=true}) {Text(if(seriesId==null)"Коллекция · цикл" else seriesName.ifBlank {"Выбрать цикл"})}
                    if(seriesId!=null) {
                        Row {
                            if(!sequence)OutlinedTextField(season,{season=it.filter(Char::isDigit).take(10)},label={Text("Сезон")},modifier=Modifier.weight(1f),singleLine=true,enabled=!busy)
                            OutlinedTextField(episode,{episode=it.filter(Char::isDigit).take(10)},label={Text(if(sequence)"Первая часть" else "Первая серия")},modifier=Modifier.weight(1f),singleLine=true,enabled=!busy)
                        }
                        val sorted=remember(sources){orderedSeriesSources(sources)}
                        sorted.take(5).forEachIndexed {index,row->
                            Text("${if(plan!=null)plan.firstEpisode.toLong()+index else "—"} · ${row.name}",maxLines=1)
                        }
                        if(sorted.size>5)Text("Ещё ${sorted.size-5}",style=MaterialTheme.typography.bodySmall)
                        TextButton(enabled=!busy,onClick={seriesId=null;seriesName=""}) {Text("Не назначать цикл")}
                    }
                }
                if(assignmentEnabled && finalTags.size>100)ErrorNotice("Вместе с автотегами выбрано больше 100 тегов. Уменьшите количество.")
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            PrimaryAction(onClick = { if(onAssignedBatchConfirm!=null)onAssignedBatchConfirm(mode,plan,policy,assignments.copy(tagIds=finalTags,sourceLink=validMaterialSourceUrl(assignments.sourceLink.orEmpty()))) else if(onBatchConfirm!=null)onBatchConfirm(mode,plan,policy) else if(plan!=null)requireNotNull(onPlanConfirm).invoke(mode,plan) else onConfirm(mode) },
                enabled = !busy && tagsReady && (assignments.sourceLink.isNullOrBlank() || validMaterialSourceUrl(assignments.sourceLink.orEmpty())!=null) && summary.count > 0 && (seriesId==null || plan!=null) && (mode!=ImportMode.MOVE || sources.isEmpty() || !TransferAcceptance.EXTERNAL_SOURCE_REMOVAL || preflight!=null),modifier=Modifier.testTag("import_confirm_batch")) {
                Text(if(mode==ImportMode.MOVE)"Переместить" else "Копировать")
            }
        },
        dismissButton = { SecondaryAction(onClick = onDismiss, enabled = !busy) {
            Text(stringResource(R.string.import_cancel))
        } })

}

@Composable
private fun importSizeText(summary: SourceSummary): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    val known = android.text.format.Formatter.formatFileSize(context, summary.knownBytes)
    return when {
        summary.overflow -> stringResource(R.string.import_size_overflow)
        summary.unknownCount > 0 -> stringResource(R.string.import_size_unknown, known, summary.unknownCount)
        else -> known
    }
}

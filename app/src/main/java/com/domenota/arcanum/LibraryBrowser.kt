package com.domenota.arcanum

import android.text.format.Formatter
import androidx.compose.foundation.combinedClickable
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewStream
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.SwapVert
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/** Catalog-only browser; no file decode or sharing is performed by these cards. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class,kotlinx.coroutines.ExperimentalCoroutinesApi::class,ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryBrowser(catalog: CatalogDatabase, section: LibraryScope,
                            isAuthorized: () -> Boolean, modifier: Modifier = Modifier,
                            categoryId: String? = null, tagId: String? = null,
                            onExport: ((List<String>) -> Unit)? = null, onShare: ((List<String>) -> Unit)? = null,onExportSelection: ((String,Boolean)->Unit)?=null,
                            collectionId: String? = null, personId: String? = null,
                            withoutCategory: Boolean = false, personLinks: String = "ALL", seriesContext: Boolean = false,
                            compactAnnotationToggle: Boolean = false, mainLibrary: Boolean = false, searchRequest: Int = 0,
                            seriesSeason: Int? = null, fixedContextId: String? = null,
                            fixedRule: SmartCollectionRule? = null, fixedIssue: OrganizationIssue? = null) {
    val context = LocalContext.current
    val cycleFlow=remember(catalog,collectionId,seriesContext){
        if(seriesContext && collectionId!=null)catalog.relationsDao().observeCollection(collectionId)
        else kotlinx.coroutines.flow.flowOf(null)
    }
    val cycle by cycleFlow.collectAsState(null)
    val sequentialCycle=cycle?.cycleLayout=="SEQUENCE"
    val preferences = remember(context) { context.getSharedPreferences("library_display", android.content.Context.MODE_PRIVATE) }
    val retention=remember(context,section) {readTrashRetention(context)}
    val sessionStore: LibrarySessionStore = viewModel()
    val session=remember(section,categoryId,tagId,collectionId,personId,withoutCategory,personLinks,seriesContext,seriesSeason,fixedContextId) {
        val saved=runCatching {LibrarySort.valueOf(preferences.getString("sort",LibrarySort.NEWEST.name)!!)}.getOrDefault(LibrarySort.NEWEST)
        val initial=if(seriesContext) LibrarySort.SEASON else if(collectionId==null && saved in setOf(LibrarySort.SEASON,LibrarySort.EPISODE))LibrarySort.NEWEST else saved
        sessionStore.obtain(listOf(section.name,categoryId,tagId,collectionId,personId,withoutCategory,personLinks,seriesContext,seriesSeason,fixedContextId).joinToString(":"),
            initial,if(seriesContext)true else if(preferences.contains("ascending")) preferences.getBoolean("ascending",false) else null)
    }
    var typed by session.typed;var applied by session.applied;var kind by session.kind;var sort by session.sort
    val visualOnly=categoryId!=null || collectionId!=null || personId!=null || withoutCategory
    LaunchedEffect(visualOnly,seriesContext) {if(seriesContext)kind=LibraryKind.VIDEO else if(visualOnly && kind==LibraryKind.PDF)kind=LibraryKind.ALL}
    var ascending by session.ascending;var advanced by session.filters
    var actorTags by session.actorTags
    var actorTagMatch by session.actorTagMatch
    var showActorTags by remember(session) { mutableStateOf(false) }
    var showFilters by remember {mutableStateOf(false)}
    var searchOpen by session.searchOpen
    var handledSearch by remember(session) {mutableIntStateOf(searchRequest)}
    LaunchedEffect(searchRequest,mainLibrary) {
        if(mainLibrary && handledSearch!=searchRequest) {handledSearch=searchRequest;searchOpen=!searchOpen}
    }
    var annotationResults by session.annotationResults
    var columns by remember(preferences) { mutableIntStateOf(preferences.getInt("grid", 2).coerceIn(2, 4)) }
    val compactLandscape=compactLandscapeViewport()
    val screenWidthDp=measuredViewport().first
    val effectiveColumns=landscapeGridColumns(columns,screenWidthDp,compactLandscape)
    var feed by remember(preferences) { mutableStateOf(preferences.getBoolean("feed", false)) }
    var labels by remember(preferences) { mutableStateOf(preferences.getBoolean("labels", true)) }
    var feedLabels by remember(preferences) { mutableStateOf(preferences.getBoolean("feedLabels", true)) }
    // The catalog composition is deliberately disposed while backgrounded/locked.
    // Keep only the existing process-local session record; never keep a decoder alive.
    var viewing by session.viewing
    var autoPlay by remember(session){mutableStateOf(false)}
    val retainedViewer=remember(session){session.viewing.value}
    var restoredViewerReady by remember(session){mutableStateOf(retainedViewer==null)}
    LaunchedEffect(session){
        if(retainedViewer!=null){
            try{
                requireCatalogAccess(isAuthorized)
                val current=catalog.mediaDao().find(retainedViewer.id)
                requireCatalogAccess(isAuthorized)
                if(viewing?.id==retainedViewer.id){
                    viewing=restoreSessionViewer(retainedViewer,current,section)
                }
                restoredViewerReady=true
            }catch(c:CancellationException){throw c}catch(_:Exception){
                if(isAuthorized()){
                    if(viewing?.id==retainedViewer.id)viewing=null
                    restoredViewerReady=true
                }
            }
        }
    }
    var clearContinue by remember(session){mutableStateOf(false)}
    var selecting by session.selecting
    HideRootChrome(selecting, selection=true)
    HideRootChrome(viewing!=null && restoredViewerReady && isAuthorized())
    var trashAction by remember(session){mutableStateOf<String?>(null)}
    var rangeMode by remember(session){mutableStateOf(false)}
    var rangeAnchor by remember(session){mutableStateOf<MediaEntity?>(null)}
    var selectedVisible by remember(session) {mutableStateOf(emptySet<String>())}
    var selected by remember(section) { mutableStateOf<MediaEntity?>(null) }
    var previewId by remember(section){mutableStateOf<String?>(null)}
    var previewRevision by remember(section){mutableIntStateOf(0)}
    val previewPrefs=remember(context){context.getSharedPreferences("viewer_options",android.content.Context.MODE_PRIVATE)}
    var previewEnabled by remember(previewPrefs){mutableStateOf(previewPrefs.getBoolean("video_previews",true))}
    DisposableEffect(previewPrefs){val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,key->if(key=="video_previews")previewEnabled=previewPrefs.getBoolean(key,true)};previewPrefs.registerOnSharedPreferenceChangeListener(listener);onDispose{previewPrefs.unregisterOnSharedPreferenceChangeListener(listener)}}
    var coverTarget by remember(section){mutableStateOf<Triple<MediaEntity,Long?,android.graphics.Bitmap?>?>(null)}
    var editing by remember(section) { mutableStateOf<MediaEntity?>(null) }
    var fileInfo by remember(section) { mutableStateOf<MediaEntity?>(null) }
    var editingField by remember(section) { mutableStateOf(ViewerMetadataField.ALL) }
    var trashTarget by remember(section) { mutableStateOf<MediaEntity?>(null) }
    var purgeTarget by remember(section) { mutableStateOf<MediaEntity?>(null) }
    var undo by remember(section) { mutableStateOf<List<TrashStamp>>(emptyList()) }
    var undoEpoch by remember(session){mutableIntStateOf(0)}
    var bulkUndoEpoch by remember(session){mutableIntStateOf(0)}
    var bulkNotice by remember(session){mutableStateOf(false)}
    val bulkUndo by remember(catalog,session.selectionId){catalog.selectionDao().undoTotals(bulkUndoSession(session.selectionId))}.collectAsState(SelectionTotals(0,0))
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val notices=LocalArcanumNotices.current
    LaunchedEffect(viewing?.id){
        val opened=viewing
        if(opened!=null && opened.continueHidden && opened.trashedAt==null && isAuthorized())try{
            catalog.mediaDao().setContinueHidden(opened.id,false)
        }catch(c:CancellationException){throw c}catch(_:Exception){}
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val photos = remember(catalog) { PrivatePhotos(context, isAuthorized) }
    DisposableEffect(photos) { onDispose { photos.clearMemory() } }
    LaunchedEffect(typed) { delay(250); applied = typed }
    val query = remember(section, kind, applied, sort, categoryId, tagId, collectionId, personId, withoutCategory, advanced, ascending, personLinks,seriesSeason,visualOnly,fixedRule,fixedIssue,actorTags,actorTagMatch) {
        advanced.copy(scope=section,kind=if(seriesContext)LibraryKind.VIDEO else if(visualOnly && kind==LibraryKind.PDF)LibraryKind.ALL else kind,text=applied,sort=sort,categoryId=categoryId ?: advanced.categoryId,
            tagId=tagId ?: advanced.tagId,collectionId=collectionId ?: advanced.collectionId,personId=personId ?: advanced.personId,
            withoutCategory=if(categoryId!=null) false else withoutCategory || advanced.withoutCategory,ascending=ascending,personLinks=personLinks,visualOnly=visualOnly,seasonNumber=seriesSeason,smartRule=fixedRule,organizationIssue=fixedIssue,actorTags=actorTags,actorTagMatch=actorTagMatch)
    }
    val gridState=remember(session,query){androidx.compose.foundation.lazy.grid.LazyGridState()}
    var restoring by remember(session,query){mutableStateOf(true)}
    var restoreOffset by remember(session,query){mutableIntStateOf(0)}
    val additionalFilters=query.additionalFilterCount(categoryId,collectionId,personId,tagId,withoutCategory)
    val nestedContext=categoryId!=null || tagId!=null || collectionId!=null || personId!=null || withoutCategory || fixedContextId!=null
    val hasSearchConstraints=typed.isNotBlank() || kind!=LibraryKind.ALL || additionalFilters>0
    val latestQuery by rememberUpdatedState(query)
    var anchor by remember(query){mutableStateOf<Pair<Int,String>?>(null)}
    var initialResolved by remember(session,query){mutableStateOf(false)}
    var jumpRevision by remember(query){mutableIntStateOf(0)}
    var calendarBounds by remember(query){mutableStateOf<Pair<java.time.LocalDate,java.time.LocalDate>?>(null)}
    val gridNavigator=remember(catalog,isAuthorized){LibraryNavigator(catalog,isAuthorized)}
    fun navDate(row:MediaEntity):Long=if(query.sort==LibrarySort.CREATED)row.createdAt ?: row.addedAt else if(query.scope==LibraryScope.TRASH)row.trashedAt ?: row.addedAt else row.addedAt
    fun openCalendar(){scope.launch{try{requireCatalogAccess(isAuthorized);val first=catalog.mediaDao().libraryRows(query.dateBoundary(true)).firstOrNull() ?: return@launch;val last=catalog.mediaDao().libraryRows(query.dateBoundary(false)).firstOrNull() ?: return@launch;requireCatalogAccess(isAuthorized);if(latestQuery!=query)return@launch;calendarBounds=galleryDay(navDate(first)) to galleryDay(navDate(last))}catch(c:CancellationException){throw c}catch(_:Exception){error=true}}}
    LaunchedEffect(session,query){
        restoring=true
        try{
            requireCatalogAccess(isAuthorized)
            val same=session.lastQuery==query
            val previousId=if(same)session.firstId else null
            val oldIndex=if(same)session.firstIndex else 0
            restoreOffset=if(same)session.firstOffset else 0
            session.lastQuery=query
            if(!same){session.firstId=null;session.firstIndex=0;session.firstOffset=0}
            if(previousId!=null || oldIndex>0){
                val total=catalog.mediaDao().libraryCount(query.build(count=true))
                val previous=previousId?.let{catalog.mediaDao().find(it)}
                val rank=previous?.let{gridNavigator.position(query,it).first} ?: 0
                val index=if(rank>0)rank-1 else oldIndex.coerceIn(0,(total-1).coerceAtLeast(0))
                val target=if(rank>0)previous else gridNavigator.at(query,index)
                if(target!=null){anchor=index to target.id;jumpRevision++}else restoring=false
            }else restoring=false
        }catch(e:CancellationException){throw e}catch(_:Exception){restoring=false}
        finally{initialResolved=true}
    }
    val flow = remember(catalog, query,jumpRevision,initialResolved) {
        if(!initialResolved) kotlinx.coroutines.flow.flowOf(androidx.paging.PagingData.empty<MediaEntity>()) else
        Pager(PagingConfig(pageSize = 60, prefetchDistance = 12, enablePlaceholders = true,
            maxSize = 240,jumpThreshold = 180),initialKey=anchor?.first) {
            catalog.mediaDao().libraryPages(query.build())
        }.flow
    }
    val media = flow.collectAsLazyPagingItems()
    var warningRows by remember(session) { mutableStateOf(emptyMap<String, List<MaterialWarningTag>>()) }
    var warningMaterial by remember(session) { mutableStateOf<String?>(null) }
    LaunchedEffect(catalog, gridState) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }.toSet() }
            .flatMapLatest { ids ->
                if (ids.isEmpty()) kotlinx.coroutines.flow.flowOf(emptyList())
                else catalog.mediaDao().observeMaterialWarningTags(ids)
            }
            .collect { rows ->
                requireCatalogAccess(isAuthorized)
                warningRows = rows.groupBy { it.mediaId }
                warningMaterial?.let { if (it !in warningRows) warningMaterial = null }
            }
    }
    // Room offset paging with placeholders exposes absolute catalog indices,
    // including unloaded/dropped windows. Never count/rank the database on each scroll.
    val navTotal=media.itemCount
    // Repeated pointer updates coalesce into layout. Absolute Paging slots
    // remain valid outside loaded windows; distant accesses trigger a jump.
    // Calendar and session restore keep the separate ID-bound anchor path.
    fun dragToRank(index:Int){
        if(!isAuthorized() || restoring || latestQuery!=query || media.itemCount<=0)return
        previewId=null
        anchor=null
        gridState.requestScrollToItem(index.coerceIn(0,media.itemCount-1))
    }
    val navProgress by remember(media,gridState,feed,seriesContext,effectiveColumns){
        derivedStateOf {
            val first=gridState.firstVisibleItemIndex
            val height=gridState.layoutInfo.visibleItemsInfo.firstOrNull{it.index==first}?.size?.height ?: 0
            galleryScrollProgress(media.itemCount,first,gridState.firstVisibleItemScrollOffset,height,
                if(feed || seriesContext)1 else effectiveColumns,gridState.canScrollForward,gridState.canScrollBackward)
        }
    }
    LaunchedEffect(query,media,media.loadState.refresh,media.itemSnapshotList,jumpRevision){
        if(!isAuthorized() || !initialResolved || media.loadState.refresh !is LoadState.NotLoading)return@LaunchedEffect
        anchor?.let{target->
            val snapshot=media.itemSnapshotList
            val local=snapshot.items.indexOfFirst{it.id==target.second}
            if(local>=0){
                gridState.scrollToItem(snapshot.placeholdersBefore+local,if(restoring)restoreOffset else 0)
                anchor=null;restoring=false
            }else if(media.itemCount==0){
                anchor=null;restoring=false
            }else if(target.first in 0 until media.itemCount){
                // If the target was deleted while resolving, use its nearest
                // surviving absolute slot once the replacement window arrives.
                val row=media.peek(target.first)
                if(row!=null){
                    gridState.scrollToItem(target.first,if(restoring)restoreOffset else 0)
                    anchor=null;restoring=false
                }
            }else{
                gridState.scrollToItem((media.itemCount-1).coerceAtLeast(0))
                anchor=null;restoring=false
            }
        }
    }
    LaunchedEffect(session,query,media,restoring,anchor){
        if(!restoring && anchor==null)snapshotFlow{
            if(media.loadState.refresh is LoadState.NotLoading && media.itemCount>0 && gridState.layoutInfo.totalItemsCount>0){
                val i=gridState.firstVisibleItemIndex
                if(i in 0 until media.itemCount)media.peek(i)?.let{Triple(it.id,i,gridState.firstVisibleItemScrollOffset)}else null
            }else null
        }.collect{if(it!=null && isAuthorized()){session.firstId=it.first;session.firstIndex=it.second;session.firstOffset=it.third}}
    }
    LaunchedEffect(query) {rangeMode=false;rangeAnchor=null;previewId=null}
    LaunchedEffect(selecting,viewing,selected,showFilters,editing,coverTarget,previewEnabled,annotationResults){if(selecting || viewing!=null || selected!=null || showFilters || editing!=null || coverTarget!=null || !previewEnabled || annotationResults)previewId=null}
    LaunchedEffect(gridState,previewId){snapshotFlow{gridState.isScrollInProgress to gridState.layoutInfo.visibleItemsInfo.map{it.key}}.collect{(moving,keys)->val active=previewId;if(moving || (active!=null && keys.none{it==active}))previewId=null}}
    fun canPreview(item:MediaEntity)=previewEnabled && !selecting && !busy && section!=LibraryScope.TRASH && item.kind=="VIDEO" && item.trashedAt==null && item.sha256!=null && isAuthorized()
    fun togglePreview(item: MediaEntity) {
        if (!canPreview(item)) return
        previewId = toggledVideoPreview(previewId, item.id)
        previewRevision++
    }
    LaunchedEffect(sessionStore) {
        try {
            requireCatalogAccess(isAuthorized)
            catalog.selectionDao().cleanStale((System.currentTimeMillis()-7L*24*60*60*1000).coerceAtLeast(0),sessionStore.liveIds())
        }catch(c: CancellationException){throw c}catch(_: Exception){}
    }
    LaunchedEffect(media,session.selectionId) {
        snapshotFlow {media.itemSnapshotList.items.map {it.id}}.distinctUntilChanged()
            .flatMapLatest {ids->catalog.selectionDao().visible(session.selectionId,ids)}
            .collect {requireCatalogAccess(isAuthorized);selectedVisible=it.toSet()}
    }

    fun action(block: suspend () -> Unit) {
        if (busy || !isAuthorized()) return
        busy = true
        scope.launch {
            try {
                if (!isAuthorized()) throw ImportAccessDenied()
                block()
            } catch (c: CancellationException) { throw c }
            catch (_: Exception) { error = true; (context.applicationContext as? ArcanumApplication)?.diagnostics?.record(DiagnosticArea.UI,DiagnosticEvent.UI_ACTION_FAILED) }
            finally { busy = false }
        }
    }

    fun selectItem(item: MediaEntity) {
        if(!isAuthorized() || busy)return
        if(!rangeMode)action {catalog.selectionDao().toggle(session.selectionId,item.id,isAuthorized)}
        else {
            val first=rangeAnchor
            if(first==null)rangeAnchor=item
            else action {
                BulkCatalog(catalog,isAuthorized).selectRange(session.selectionId,query,first,item)
                rangeAnchor=null;rangeMode=false
            }
        }
    }

    fun closeSelection() {
        action {catalog.selectionDao().clear(session.selectionId);selecting=false;rangeMode=false;rangeAnchor=null}
    }
    androidx.activity.compose.BackHandler(selecting) {closeSelection()}
    val rootChrome = LocalRootChrome.current
    var shuffling by remember(session) { mutableStateOf(false) }
    val showShuffle = section != LibraryScope.TRASH && !annotationResults
    val canShuffle = showShuffle && !selecting && !busy && !shuffling && typed==applied &&
        query.kind in setOf(LibraryKind.ALL,LibraryKind.VIDEO)
    fun shuffleVideo() {
        if (!canShuffle || !isAuthorized()) return
        shuffling = true
        scope.launch {
            try {
                val chosen = findRandomLibraryVideo(context,catalog,query,isAuthorized)
                requireCatalogAccess(isAuthorized)
                if (latestQuery == query && viewing == null && !selecting) {
                    if (chosen == null) notices?.show("Нет доступных видео")
                    else {
                        keyboard?.hide()
                        previewId = null
                        autoPlay = false
                        viewing = chosen
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if(isAuthorized()) notices?.show("Не удалось выбрать видео",true)
            } finally {
                shuffling = false
            }
        }
    }
    val onShuffle by rememberUpdatedState(::shuffleVideo)
    DisposableEffect(rootChrome,mainLibrary,showShuffle,canShuffle) {
        val action = RootShuffleAction(canShuffle) { onShuffle() }
        if (mainLibrary && showShuffle) rootChrome?.shuffle = action
        onDispose { if (rootChrome != null && rootChrome.shuffle === action) rootChrome.shuffle = null }
    }
    DisposableEffect(rootChrome, previewId) {
        val stop: () -> Unit = { previewId = null }
        if (previewId != null) rootChrome?.stopVideoPreview = stop
        onDispose {
            if (rootChrome != null && rootChrome.stopVideoPreview === stop) rootChrome.stopVideoPreview = null
        }
    }
    Column(modifier.stopVideoPreviewOnTap(rootChrome == null && previewId != null) { previewId = null },
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if(!selecting) {
        if(section==LibraryScope.TRASH)TrashExpiryPanel(catalog,isAuthorized,retention)
        if(searchOpen || typed.isNotBlank()) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(value=typed,onValueChange={typed=it.take(200)},
                placeholder={Text(stringResource(R.string.library_search))},
                leadingIcon={Icon(Icons.Default.Search,null)},
                singleLine=true,modifier=Modifier.weight(1f),shape=RoundedCornerShape(13.dp),
                trailingIcon={SearchClear(typed){typed="";applied=""}})
        
        }
        if(additionalFilters>0) Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Фильтры: $additionalFilters",modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
            IconButton(onClick={advanced=LibraryQuery()}) {Icon(Icons.Outlined.Clear,"Сбросить фильтры")}
        }
        LibraryToolbarLayout {
            var kindMenu by remember {mutableStateOf(false)}
            Box(Modifier.fillMaxSize()) {
                LibraryToolbarTap("Тип материалов",onClick={kindMenu=true}){
                    Row(Modifier.fillMaxWidth().padding(horizontal=4.dp),
                        horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                        Icon(libraryKindIcon(kind),null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                        Text(libraryKindLabel(kind),maxLines=1,overflow=TextOverflow.Ellipsis,
                            modifier=Modifier.weight(1f,fill=false),color=MaterialTheme.colorScheme.primary)
                        Icon(Icons.Outlined.ArrowDropDown,null,modifier=Modifier.size(20.dp),tint=MaterialTheme.colorScheme.primary)
                    }
                }
                ArcanumMenu(kindMenu,{kindMenu=false}) {
                    LibraryKind.entries.filter {(!visualOnly || it!=LibraryKind.PDF) && (!seriesContext || it==LibraryKind.VIDEO)}.forEach { value ->
                        ArcanumMenuRow(libraryKindLabel(value),kind==value,{kind=value;kindMenu=false},leading={
                            Icon(libraryKindIcon(value),null)
                        })
                    }
                }
            }
            if((!mainLibrary || rootChrome==null) && showShuffle)
                LibraryShuffleButton(RootShuffleAction(canShuffle, ::shuffleVideo))
            if(!mainLibrary) LibraryToolbarIcon(Icons.Outlined.Search,"Поиск"){searchOpen=!searchOpen}
            if (personId != null && !annotationResults) {
                val label = if (actorTags.isEmpty()) "Теги актёра" else "Теги актёра, выбрано: ${actorTags.size}"
                LibraryToolbarTap(label, onClick = { if (isAuthorized()) showActorTags = true }) {
                    BadgedBox(badge = { if (actorTags.isNotEmpty()) Badge { Text(actorTags.size.toString()) } }) {
                        Icon(ArcanumTagIcon, null, Modifier.size(24.dp),
                            tint = if (actorTags.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if(!annotationResults && !selecting)LibraryToolbarIcon(Icons.Outlined.CalendarToday,"Перейти к дате",enabled=navTotal>0){openCalendar()}
            LibraryToolbarTap("Расширенные фильтры",onClick={showFilters=true}) {
                BadgedBox(badge={if(additionalFilters>0)Badge {Text(additionalFilters.toString())}}) {
                    Icon(Icons.Outlined.FilterAlt,null,Modifier.size(24.dp),tint=if(additionalFilters>0)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            var menu by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxSize()) {
                LibraryToolbarIcon(Icons.Outlined.Sort,"Сортировка: "+stringResource(sortLabel(sort))){menu=true}
                ArcanumMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    ArcanumMenuAction(if(ascending==true)"По возрастанию" else "По убыванию",onClick={
                            ascending=!(ascending ?: (sort in setOf(LibrarySort.OLDEST,LibrarySort.TITLE,LibrarySort.SEASON,LibrarySort.EPISODE)))
                            if(!seriesContext)preferences.edit().putBoolean("ascending",ascending!!).apply()
                            menu=false
                        },leading={Icon(Icons.Default.SwapVert,null)})
                    HorizontalDivider()
                    LibrarySort.entries.filter {it!=LibrarySort.OLDEST && (!sequentialCycle || it!=LibrarySort.SEASON) && (collectionId!=null || it !in setOf(LibrarySort.SEASON,LibrarySort.EPISODE))}.forEach { value ->
                        ArcanumMenuRow(if(sequentialCycle && value==LibrarySort.EPISODE)"По номеру части" else stringResource(sortLabel(value)),sort==value,
                            onClick = {
                                sort=value;ascending=value in setOf(LibrarySort.TITLE,LibrarySort.SEASON,LibrarySort.EPISODE)
                                if(!seriesContext)preferences.edit().putString("sort",value.name).putBoolean("ascending",ascending!!).apply()
                                menu=false
                            },leading={Icon(Icons.Outlined.Sort,null)})
                    }
                }
            }
            if(fixedContextId==null && compactAnnotationToggle && !visualOnly && section!=LibraryScope.TRASH)
                LibraryToolbarIcon(if(annotationResults)Icons.Default.GridView else Icons.Default.BookmarkBorder,
                    if(annotationResults)"Материалы" else "Закладки материалов",active=annotationResults){annotationResults=!annotationResults}
            if(!selecting && !annotationResults) LibraryToolbarIcon(Icons.Outlined.CheckCircle,"Выбрать материалы"){selecting=true}
            var displayMenu by remember { mutableStateOf(false) }
            if(!seriesContext) Box(Modifier.fillMaxSize()) {
                LibraryToolbarIcon(if(feed)Icons.Outlined.ViewStream else Icons.Outlined.GridView,
                    stringResource(R.string.library_display)){displayMenu=true}
                ArcanumMenu(expanded = displayMenu, onDismissRequest = { displayMenu = false }) {
                    listOf(2, 3, 4).forEach { n ->
                        ArcanumMenuRow("${landscapeGridColumns(n,screenWidthDp,compactLandscape)} в ряд",!feed && columns==n,onClick = {
                                columns = n; feed = false
                                preferences.edit().putInt("grid", n).putBoolean("feed", false).apply()
                                displayMenu = false
                            },leading={GridModeGlyph(n)})
                    }
                    ArcanumMenuRow(stringResource(R.string.library_feed),feed,
                        onClick = { feed = true; preferences.edit().putBoolean("feed", true).apply(); displayMenu = false },leading={GridModeGlyph(1)})
                    HorizontalDivider(Modifier.padding(horizontal=8.dp))
                    DropdownMenuItem(text = { Text(if(feed)"Названия и размер в ленте" else stringResource(R.string.library_labels)) },
                        trailingIcon = { ArcanumSwitch(checked = if(feed)feedLabels else labels, onCheckedChange = null) },
                        onClick = { if(feed){feedLabels=!feedLabels;preferences.edit().putBoolean("feedLabels",feedLabels).apply()} else {labels=!labels;preferences.edit().putBoolean("labels", labels).apply()} })
                }
            }
        }
        }
        if(section==LibraryScope.CONTINUE && !selecting && !annotationResults)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
            TextButton(enabled=!busy && isAuthorized(),onClick={clearContinue=true}){Icon(Icons.Outlined.ClearAll,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text("Очистить список")}
        }
        if (error) {
            ErrorNotice(stringResource(R.string.catalog_error))
            TextButton(onClick = { error = false; media.retry() }) { Text(stringResource(R.string.import_retry)) }
        }
        if (undo.isNotEmpty()) {
            val stamps=undo
            val epoch=undoEpoch
            TimedTrashNotice(stringResource(R.string.library_trashed),epoch,!busy,
                onUndo={action {catalog.trashDao().restore(stamps);if(undoEpoch==epoch)undo=emptyList()}},
                onDismiss={if(undoEpoch==epoch)undo=emptyList()})
        }
        if(bulkNotice && bulkUndo.count>0 && section!=LibraryScope.TRASH) {
            val epoch=bulkUndoEpoch
            TimedTrashNotice("В корзине: "+bulkUndo.count,epoch,!busy,
                onUndo={action {BulkCatalog(catalog,isAuthorized).restore(session.selectionId,true);if(bulkUndoEpoch==epoch)bulkNotice=false}},
                onDismiss={if(bulkUndoEpoch==epoch){
                    bulkNotice=false
                    action {if(bulkUndoEpoch==epoch)catalog.selectionDao().clear(bulkUndoSession(session.selectionId))}
                }})
        }
        if(selecting) {
            BulkActions(catalog,session.selectionId,query,isAuthorized,onClose=::closeSelection,onExportSelection=onExportSelection,
                seriesId=collectionId.takeIf {seriesContext},rangeMode=rangeMode,
                onRange={rangeMode=!rangeMode;rangeAnchor=null},trashAction=trashAction,onTrashActionConsumed={trashAction=null},
                onTrashCommitted={bulkUndoEpoch++;bulkNotice=true},
                onSelectionProcessed={empty,message->
                    rangeMode=false;rangeAnchor=null;trashAction=null
                    if(empty){selecting=false;selectedVisible=emptySet()}
                    if(message!=null && !message.startsWith("В корзину: "))notices?.show(message)
                })
            if(rangeMode)Text(if(rangeAnchor==null)"Выберите начало диапазона" else "Выберите конец диапазона",style=MaterialTheme.typography.bodySmall)
        }
        else if(seriesContext && collectionId!=null) Row {
            Button(enabled=!busy,onClick={
                action {
                    val ordered=query.copy(kind=LibraryKind.VIDEO,sort=LibrarySort.SEASON,ascending=true,unwatched=true,seasonNumber=null)
                    val inProgress=catalog.mediaDao().libraryRows(ordered.copy(scope=LibraryScope.CONTINUE,includeHiddenContinue=true).page(1,0)).firstOrNull()
                    val target=inProgress ?: catalog.mediaDao().libraryRows(ordered.page(1,0)).firstOrNull()
                    if(target!=null && isAuthorized()) {autoPlay=true;viewing=target}
                    else if(isAuthorized()) notices?.show("Все серии просмотрены или нет подходящих видео")
                }
            },modifier=Modifier.fillMaxWidth()) {Text("Продолжить просмотр")}
        }
        if(fixedContextId==null && !selecting && !mainLibrary && !visualOnly && section!=LibraryScope.TRASH && !compactAnnotationToggle) TabRow(selectedTabIndex=if(annotationResults)1 else 0,containerColor=MaterialTheme.colorScheme.background) {
            Tab(selected=!annotationResults,onClick={annotationResults=false},text={Text("Материалы",maxLines=1)})
            Tab(selected=annotationResults,onClick={annotationResults=true},text={Text("Закладки",maxLines=1)})
        }
        if(!selecting && annotationResults && section!=LibraryScope.TRASH) {
            AnnotationHub(catalog,isAuthorized,Modifier.weight(1f),context=query.copy(text=""),externalText=applied,onShare=onShare)
        } else {
        if(!initialResolved)CatalogLoadingSkeleton(if(seriesContext)1 else effectiveColumns,feed || seriesContext,Modifier.fillMaxWidth().weight(1f))
        else when (media.loadState.refresh) {
            is LoadState.Loading -> if(media.itemCount==0)CatalogLoadingSkeleton(if(seriesContext)1 else effectiveColumns,feed || seriesContext,Modifier.fillMaxWidth().weight(1f)) else Unit
            is LoadState.Error -> TextButton(onClick = { media.retry() }) {
                Text(stringResource(R.string.import_retry))
            }
            is LoadState.NotLoading -> if (media.itemCount == 0) Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.Center) { ArcanumEmptyState(
                title=if(!hasSearchConstraints && nestedContext) "Нет связанных материалов" else stringResource(if(hasSearchConstraints) R.string.library_no_matches else if(section==LibraryScope.ALL) R.string.empty_library else R.string.empty_section),
                description="",
                icon=when(section){
                    LibraryScope.FAVORITES->Icons.Outlined.FavoriteBorder
                    LibraryScope.CONTINUE->Icons.Outlined.PlayCircleOutline
                    LibraryScope.TRASH->Icons.Outlined.DeleteOutline
                    else->Icons.Outlined.GridView
                }) }
        }
        if(initialResolved && media.itemCount>0) Row(Modifier.fillMaxWidth().weight(1f)) {
        LazyVerticalGrid(columns = GridCells.Fixed(if (feed || seriesContext) 1 else effectiveColumns), state=gridState, modifier = Modifier.weight(1f).fillMaxHeight().testTag("library_grid"),
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(media.itemCount, key = media.itemKey { it.id }) { index ->
                val item = media[index]
                if (item != null) {
                    val hasWarning = warningRows[item.id]?.isNotEmpty() == true
                    val showWarning = { if (isAuthorized()) warningMaterial = item.id }
                    val marked=selecting && (item.id in selectedVisible || rangeAnchor?.id==item.id)
                    val cardShape=RoundedCornerShape(14.dp)
                    Card(shape=cardShape,border=if(marked)androidx.compose.foundation.BorderStroke(2.dp,MaterialTheme.colorScheme.primary) else null,modifier=Modifier.testTag("library_item_${item.id}").clip(cardShape).combinedClickable(onClick={if(isAuthorized()) {
                        keyboard?.hide()
                        if (previewId == item.id) previewId = null
                        else if(selecting)selectItem(item)
                        else if(item.kind in setOf("IMAGE","VIDEO","PDF")){autoPlay=false;viewing=item} else selected=item
                    }},onLongClick={if(isAuthorized()) {selecting=true;selectItem(item)}})) {
                        if(seriesContext && collectionId!=null) Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
                            Box(Modifier.width(112.dp).aspectRatio(16f/9f).clip(RoundedCornerShape(8.dp)).videoPreviewGesture(canPreview(item)){togglePreview(item)},contentAlignment=Alignment.Center) {
                                PrivateMediaThumbnail(item,photos,ContentScale.Crop,decodeEnabled=viewing==null){}
                                if(previewId==item.id && canPreview(item))key(previewRevision){VideoPreviewTile(item,catalog,isAuthorized,false){if(previewId==item.id)previewId=null}}
                                MaterialCardBadges(hasWarning, item.favorite && !selecting, showWarning,
                                    Modifier.align(Alignment.TopStart))
                                item.durationMs?.let {duration->
                                    Text(galleryVideoClock(duration),color=Color.White,style=MaterialTheme.typography.labelSmall,
                                        modifier=Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                            .background(Color.Black.copy(alpha=.75f),RoundedCornerShape(4.dp)).padding(horizontal=4.dp,vertical=2.dp))
                                }
                            }
                            Column(Modifier.weight(1f).padding(start=8.dp)) {
                                Text(item.title,maxLines=2,overflow=TextOverflow.Ellipsis)
                                val episodeFlow=remember(catalog,collectionId,item.id) {catalog.relationsDao().observeEpisode(collectionId,item.id)}
                                val info by episodeFlow.collectAsState(null)
                                val episode=info
                                if(episode!=null) {
                                    Text(if(sequentialCycle)"Часть ${episode.episode?.toString() ?: "—"}" else
                                        "Сезон ${episode.season?.toString() ?: "—"} · Серия ${episode.episode?.toString() ?: "—"}",style=MaterialTheme.typography.bodySmall)
                                    val duration=item.durationMs ?: 0L
                                    val fraction=if(duration>0)(episode.viewedMillis.toDouble()/duration).toFloat().coerceIn(0f,1f) else 0f
                                    if(episode.watched) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                        Icon(Icons.Outlined.CheckCircle,"Просмотрено",Modifier.size(15.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("Просмотрено",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else if(fraction>0f) {
                                        Spacer(Modifier.height(6.dp))
                                        LinearProgressIndicator(progress={fraction},modifier=Modifier.fillMaxWidth().height(3.dp))
                                    }
                                }
                            }
                            if(selecting)MaterialSelectionMark(marked,onClick={selectItem(item)})
                            if(!selecting) IconButton(onClick={if(isAuthorized())selected=item}) {Icon(Icons.Default.MoreVert,"Действия")}
                        } else Column(Modifier.fillMaxWidth()) {
                            var aspect by remember(item.id, item.sha256) { mutableFloatStateOf(1f) }
                            Box(Modifier.fillMaxWidth().aspectRatio(if (feed) aspect.coerceIn(.35f, 4f) else 1.6f).videoPreviewGesture(canPreview(item)){togglePreview(item)},
                                contentAlignment = Alignment.Center) {
                                PrivateMediaThumbnail(item, photos, if (feed) ContentScale.Fit else ContentScale.Crop,decodeEnabled=viewing==null) { aspect = it }
                                if(previewId==item.id && canPreview(item))key(previewRevision){VideoPreviewTile(item,catalog,isAuthorized,feed){if(previewId==item.id)previewId=null}}
                                MaterialCardBadges(hasWarning, item.favorite && !selecting, showWarning,
                                    Modifier.align(Alignment.TopStart)) {
                                    if (selecting) MaterialSelectionMark(marked, modifier = Modifier.padding(6.dp),
                                        onClick = { selectItem(item) })
                                }
                                if (item.kind == "VIDEO") {
                                    Text(item.durationMs?.let{galleryVideoClock(it)} ?: "—",color=Color.White,
                                        style=MaterialTheme.typography.labelSmall,
                                        modifier=Modifier.align(Alignment.BottomEnd).padding(5.dp)
                                            .background(Color.Black.copy(alpha=.75f),RoundedCornerShape(4.dp)).padding(horizontal=5.dp,vertical=3.dp))
                                }
                                if (item.kind == "PDF") Text("PDF", color = androidx.compose.ui.graphics.Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                                        .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = .75f), RoundedCornerShape(4.dp)).padding(4.dp))
                                if(!selecting) IconButton(onClick = { if (isAuthorized()) selected = item },
                                    modifier = Modifier.align(Alignment.TopEnd).size(48.dp)) {
                                    Box(Modifier.size(24.dp).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = .6f), CircleShape),
                                        contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.MoreVert, stringResource(R.string.photo_actions, item.title),
                                            modifier = Modifier.size(18.dp), tint = androidx.compose.ui.graphics.Color.White)
                                    }
                                }
                            }
                            if(section==LibraryScope.TRASH) item.trashedAt?.let { stamp ->
                                val warning=trashDeadlineLabel(retention,stamp,System.currentTimeMillis())
                                if(warning!=null)ErrorNotice(warning,modifier=Modifier.padding(horizontal=8.dp,vertical=4.dp))
                            }
                            if (if(feed)feedLabels else labels) {
                                Text(item.title, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), maxLines = 2,
                                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                if(feed)Text(Formatter.formatFileSize(context, item.sizeBytes),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }else{
                    // Nonzero geometry prevents composing the entire unloaded
                    // catalog while Paging resolves the visible rows.
                    Card(shape=RoundedCornerShape(14.dp)){
                        if(seriesContext)Box(Modifier.fillMaxWidth().height(80.dp))
                        else Column(Modifier.fillMaxWidth()){
                            Box(Modifier.fillMaxWidth().aspectRatio(if(feed)1f else 1.6f))
                            if(if(feed)feedLabels else labels)Spacer(Modifier.height(if(feed)48.dp else 28.dp))
                        }
                    }
                }
            }
        }
        GalleryFastScrollLane(navTotal,galleryRank(navProgress,navTotal),gridState.isScrollInProgress,!selecting && !restoring && isAuthorized(),
            labelFor={i->gridNavigator.at(query,i)?.let{galleryDateText(navDate(it))}},onCommit=::dragToRank,
            liveProgress=navProgress,pendingRank=anchor?.first,onDragRank=::dragToRank)
        }
    }
        if(section==LibraryScope.TRASH) {
            val totals by catalog.selectionDao().totals(session.selectionId).collectAsState(SelectionTotals(0,0))
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(vertical=4.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
                TextButton(enabled=selecting && totals.count>0 && !busy,onClick={trashAction="RESTORE"}) {
                    Icon(Icons.Outlined.Restore,null);Spacer(Modifier.width(6.dp));Text("Восстановить")
                }
                if(TransferAcceptance.PERMANENT_TRASH_PURGE)TextButton(enabled=selecting && totals.count>0 && !busy,onClick={trashAction="PURGE"}) {
                    val tint=if(selecting && totals.count>0 && !busy)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    Icon(Icons.Outlined.DeleteForever,null,tint=tint);Spacer(Modifier.width(6.dp));Text("Удалить навсегда",color=tint)
                }
            }
        }
    }
    calendarBounds?.takeIf{isAuthorized()}?.let{(first,last)->GalleryCalendar(first,last,{calendarBounds=null}){day->calendarBounds=null;scope.launch{try{val (start,end)=galleryDayBounds(day);requireCatalogAccess(isAuthorized);val target=catalog.mediaDao().libraryRows(query.nearestDate(start,end)).firstOrNull() ?: return@launch;val pos=gridNavigator.position(query,target);requireCatalogAccess(isAuthorized);if(latestQuery==query && pos.first>0){anchor=(pos.first-1) to target.id;jumpRevision++;notices?.show(galleryDateText(navDate(target)))}}catch(c:CancellationException){throw c}catch(_:Exception){error=true}}}}
    warningMaterial?.let { id ->
        val tags = warningRows[id].orEmpty()
        if (isAuthorized() && tags.isNotEmpty()) {
            MaterialWarningDialog(tags, onDismiss = { warningMaterial = null })
        }
    }
    if (personId != null && showActorTags && isAuthorized()) {
        ActorTagFilter(catalog, personId, personLinks, kind, actorTags, actorTagMatch, isAuthorized,
            onDismiss = { showActorTags = false },
            onApply = { tags, match -> actorTags = tags; actorTagMatch = match; showActorTags = false })
    }
    if(showFilters && isAuthorized()) LibraryFiltersSheet(catalog,query,isAuthorized,categoryId,collectionId,personId,tagId,
        onClose={showFilters=false},onApply={advanced=it;showFilters=false},fixedWithoutCategory=withoutCategory)
    viewing?.takeIf { restoredViewerReady && isAuthorized() }?.let { item ->
        val active = section != LibraryScope.TRASH && item.trashedAt == null
        val onFavorite: (() -> Unit)? = if (!active) null else ({
            action {
                if (catalog.mediaDao().setActiveFavorite(item.id, !item.favorite) == 1)
                    if(viewing?.id == item.id) viewing = viewing?.copy(favorite = !item.favorite)
            }
        })
        val onTrash: (() -> Unit)? = if (!active) null else ({ trashTarget = item })
        val onMetadata: ((ViewerMetadataField) -> Unit)? = if (!active) null else ({ field ->
            editingField = field; editing = item
        })
        val navigationQuery=query.copy(kind=when(item.kind) {"IMAGE"->LibraryKind.IMAGE;"VIDEO"->LibraryKind.VIDEO;else->LibraryKind.PDF},
            sort=if(seriesContext && item.kind=="VIDEO")LibrarySort.SEASON else query.sort,
            ascending=if(seriesContext && item.kind=="VIDEO")true else query.ascending,
            seasonNumber=if(seriesContext)null else query.seasonNumber)
        val navigator=remember(catalog,isAuthorized) {LibraryNavigator(catalog,isAuthorized)}
        var contextRows by remember(item.id,navigationQuery) {mutableStateOf<List<MediaEntity>?>(null)}
        var series by remember(collectionId) {mutableStateOf(false)}
        LaunchedEffect(collectionId) {try {series=collectionId!=null && catalog.relationsDao().collection(collectionId)?.kind=="SERIES"}catch(c: CancellationException){throw c}catch(_: Exception){error=true}}
        var previous by remember(item.id,navigationQuery) {mutableStateOf<MediaEntity?>(null)}
        var next by remember(item.id,navigationQuery) {mutableStateOf<MediaEntity?>(null)}
        LaunchedEffect(item.id,navigationQuery) {
            try {
                contextRows=navigator.window(navigationQuery,item)
                previous=navigator.neighbor(navigationQuery,item,-1);next=navigator.neighbor(navigationQuery,item,1)
            } catch(c: CancellationException) {throw c} catch(_: Exception) {if(contextRows==null)contextRows=listOf(item);error=true}
        }
        fun navigate(delta: Int,play: Boolean=false) {
            if(!isAuthorized())return
            scope.launch {session.navigation.withLock {
                try {
                    val anchor=viewing ?: return@withLock
                    val target=navigator.neighbor(navigationQuery,anchor,delta)
                    if(isAuthorized() && target!=null){autoPlay=play;viewing=target}
                } catch(c: CancellationException) {throw c} catch(_: Exception) {error=true}
            }}
        }
        fun jumpTo(index: Int) {
            if(!isAuthorized() || index<1)return
            scope.launch {session.navigation.withLock {
                try {val target=navigator.at(navigationQuery,index-1);if(isAuthorized() && target!=null)viewing=target}
                catch(c: CancellationException){throw c}catch(_: Exception){error=true}
            }}
        }
        when (item.kind) {
            "IMAGE", "VIDEO" -> RootViewerPortal { key(item.id) {
                ArcanumMediaViewer(item, contextRows.orEmpty(), photos, catalog, isAuthorized,
                    onBack = { viewing = null },
                    onShare = if(onShare!=null && active) ({onShare(listOf(item.id))}) else null,
                    onFavorite = onFavorite, onTrash = onTrash, onMetadata = onMetadata,
                    onCover=if(active && item.kind=="VIDEO"){{time,frame->coverTarget=Triple(item,time,frame)}}else null,
                    onSelect = { target -> if(isAuthorized()) {autoPlay=false;viewing=target} },
                    onPosition = { position, duration ->
                        if (section != LibraryScope.TRASH && isAuthorized()) {
                            if(viewing?.id==item.id) viewing=viewing?.copy(positionMs=position,durationMs=duration)
                            scope.launch {if(isAuthorized())catalog.mediaDao().saveVideoPosition(item.id,position,duration)}
                        }
                    },
                    playOnOpen = autoPlay,
                    onAutoNext = if(series && next!=null) ({navigate(1,true)}) else null,
                    onVideoNeighbor={delta,playing->navigate(delta,playing)},
                    hasPreviousVideo=previous?.kind=="VIDEO",hasNextVideo=next?.kind=="VIDEO",
                    mediaReady=contextRows!=null)
            } }
            "PDF" -> PrivatePdfViewer(item, isAuthorized, onClose = { viewing = null },
                onInfo = { selected = item }, catalog=catalog)
        }
    }
    if(clearContinue && isAuthorized())ArcanumAlertDialog(onDismissRequest={if(!busy)clearContinue=false},title={Text("Очистить список просмотра?")},
        text={Text("Все материалы будут убраны из раздела. Файлы, закладки и позиции просмотра сохранятся.")},
        confirmButton={PrimaryAction(enabled=!busy,onClick={action{val removed=catalog.mediaDao().clearContinueList();clearContinue=false;notices?.show("Убрано: $removed")}}){Text("Очистить")}},
        dismissButton={SecondaryAction(enabled=!busy,onClick={clearContinue=false}){Text("Отмена")}})
    trashTarget?.takeIf { isAuthorized() }?.let { target ->
        ArcanumAlertDialog(destructive=true,onDismissRequest = { trashTarget = null }, title = { Text("Переместить в корзину?") },
            text = { Text("Материал можно восстановить. Файл не будет удалён с устройства.") },
            confirmButton = { PrimaryAction(destructive=true,enabled = !busy, onClick = {
                action {
                    val result = catalog.trashDao().moveToTrash(listOf(target.id), System.currentTimeMillis())
                    if (result.changed.isEmpty()) error = true
                    else { undo = result.changed; undoEpoch++; if (viewing?.id == target.id) viewing = null }
                    trashTarget = null
                }
            }) { Text("В корзину") } },
            dismissButton = { SecondaryAction(onClick = { trashTarget = null }) { Text("Отмена") } })
    }
    purgeTarget?.takeIf { isAuthorized() }?.let { target ->
        ArcanumAlertDialog(destructive=true,onDismissRequest={if(!busy)purgeTarget=null},title={Text("Удалить навсегда?")},
            text={Text("${target.title}\n\nФайл и его связи будут удалены из Арканума без возможности восстановления.")},
            confirmButton={PrimaryAction(destructive=true,enabled=!busy,onClick={
                action {
                    check(PrivateRemovalCoordinator(context,catalog,isAuthorized).purge(target.id,requireNotNull(target.trashedAt)))
                    purgeTarget=null;selected=null
                    if(viewing?.id==target.id)viewing=null
                }
            }) {Text("Удалить")}},
            dismissButton={SecondaryAction(enabled=!busy,onClick={purgeTarget=null}) {Text("Отмена")}})
    }
    coverTarget?.takeIf{isAuthorized()}?.let{(target,time,frame)->VideoCoverEditor(target,time,catalog,isAuthorized,initialFrame=frame,onClose={coverTarget=null},onSaved={updated->if(viewing?.id==updated.id)viewing=updated;coverTarget=null})}
    editing?.takeIf { isAuthorized() }?.let { target ->
        MetadataEditor(target, catalog, isAuthorized, onClose = { editing = null }, onSaved = { updated ->
            if (viewing?.id == updated.id) viewing = updated
            editing = null
        }, field = editingField)
    }
    fileInfo?.takeIf{isAuthorized()}?.let{target->MlCatalogInfo(target,catalog,isAuthorized,onClose={fileInfo=null},onMetadata=null,onLeaveViewer={viewing=null},
        onOpenMedia={current->if(isAuthorized()){fileInfo=null;selected=null;autoPlay=current.kind=="VIDEO";viewing=current}})}
    val item = selected
    if (item != null && isAuthorized()) ModalBottomSheet(onDismissRequest={selected=null},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),containerColor=MaterialTheme.colorScheme.surface,dragHandle=null) {
            Column(Modifier.fillMaxWidth().testTag("material_actions").padding(top=12.dp).padding(horizontal=16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(52.dp),contentAlignment=Alignment.Center) {PrivateMediaThumbnail(item,photos,ContentScale.Crop){}}
                    Column(Modifier.weight(1f)) {
                        Text(item.title,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleMedium)
                        Text(Formatter.formatFileSize(context,item.sizeBytes),style=MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
                if (item.kind !in setOf("IMAGE", "VIDEO", "PDF")) Text(stringResource(R.string.library_viewer_pending), style = MaterialTheme.typography.bodySmall)
                if (section != LibraryScope.TRASH) {
                    if(section==LibraryScope.CONTINUE)MaterialAction(Icons.Outlined.Close,"Убрать из списка",enabled=!busy,onClick={action{catalog.mediaDao().setContinueHidden(item.id,true);selected=null;notices?.show("Убрано из списка")}})
                    if(seriesContext && item.kind=="VIDEO") {
                        val episodeFlow=remember(catalog,collectionId,item.id) {catalog.relationsDao().observeEpisode(requireNotNull(collectionId),item.id)}
                        val info by episodeFlow.collectAsState(null)
                        TextButton(enabled=!busy,onClick={
                            action {catalog.annotationDao().setWatched(item.id,info?.watched!=true,isAuthorized);selected=null}
                        }) {Text(if(info?.watched==true)"Отметить непросмотренным" else "Отметить просмотренным")}
                    }
                    if (onShare != null) MaterialAction(Icons.Outlined.Share,"Поделиться",enabled = !busy, onClick = {
                        if (isAuthorized()) { selected = null; onShare(listOf(item.id)) }
                    })
                    if (onExport != null) MaterialAction(Icons.Outlined.FileDownload,"Экспорт",enabled = !busy, onClick = {
                        if (isAuthorized()) { selected = null; onExport(listOf(item.id)) }
                    })
                    MaterialAction(ArcanumTagIcon,"Теги",enabled=!busy,onClick={selected=null;editingField=ViewerMetadataField.TAGS;editing=item})
                    if(item.kind!="PDF") {
                        MaterialAction(Icons.Outlined.People,"Люди",enabled=!busy,onClick={selected=null;editingField=ViewerMetadataField.PEOPLE;editing=item})
                        MaterialAction(Icons.Outlined.Folder,"Категория",enabled=!busy,onClick={selected=null;editingField=ViewerMetadataField.CATEGORY;editing=item})
                        MaterialAction(Icons.Outlined.Collections,"Коллекции",enabled=!busy,onClick={selected=null;editingField=ViewerMetadataField.COLLECTIONS;editing=item})
                    }
                    if(item.kind=="VIDEO")MaterialAction(Icons.Outlined.Image,"Изменить миниатюру",enabled=!busy,onClick={selected=null;coverTarget=Triple(item,null,null)})
                    MaterialAction(Icons.Outlined.Edit,"Изменить сведения",enabled=!busy,onClick={selected=null;editingField=ViewerMetadataField.ALL;editing=item})
                    MaterialAction(Icons.Outlined.FavoriteBorder,stringResource(if(item.favorite)R.string.library_unfavorite else R.string.library_favorite),enabled=!busy,onClick={
                        action {
                            catalog.mediaDao().setActiveFavorite(item.id, !item.favorite)
                            selected = null
                        }
                    })
                    MaterialAction(Icons.Outlined.Info,"О файле",enabled=!busy,onClick={if(isAuthorized()){selected=null;fileInfo=item}})
                    HorizontalDivider()
                    MaterialAction(Icons.Outlined.DeleteOutline,stringResource(R.string.library_to_trash),enabled=!busy,danger=true,onClick={
                        action {
                            val result = catalog.trashDao().moveToTrash(listOf(item.id), System.currentTimeMillis())
                            if (result.changed.isEmpty()) error = true
                            undo = result.changed;undoEpoch++
                            viewing = null
                            selected = null
                        }
                    })
                } else {
                    val stamp = item.trashedAt
                    if (stamp != null) MaterialAction(Icons.Outlined.Restore,stringResource(R.string.library_restore),enabled=!busy,onClick={
                        action {
                            if (catalog.trashDao().restore(listOf(TrashStamp(item.id, stamp))).changed.isEmpty()) error = true
                            selected = null
                        }
                    })
                    if(stamp!=null && TransferAcceptance.PERMANENT_TRASH_PURGE)
                        MaterialAction(Icons.Outlined.DeleteForever,"Удалить навсегда",enabled=!busy,danger=true,onClick={selected=null;purgeTarget=item})
                }
                Spacer(Modifier.navigationBarsPadding().height(8.dp))
            }
    }
}

@Composable
private fun MaterialAction(icon: ImageVector,label: String,enabled: Boolean=true,danger: Boolean=false,onClick: ()->Unit) {
    val tint=if(danger)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(enabled=enabled,onClick=onClick).padding(horizontal=8.dp,vertical=10.dp),
        horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(icon,null,tint=if(enabled)tint else tint.copy(alpha=.38f),modifier=Modifier.size(22.dp))
        Text(label,style=MaterialTheme.typography.bodyMedium,color=if(enabled)tint else tint.copy(alpha=.38f))
    }
}

private fun libraryKindIcon(value:LibraryKind):ImageVector = when(value){LibraryKind.ALL->Icons.Outlined.GridView;LibraryKind.IMAGE->Icons.Outlined.Image;LibraryKind.VIDEO->Icons.Outlined.VideoLibrary;LibraryKind.PDF->Icons.Outlined.PictureAsPdf}

@Composable
private fun libraryKindLabel(value: LibraryKind): String = stringResource(when(value) {
    LibraryKind.ALL -> R.string.import_all_type
    LibraryKind.IMAGE -> R.string.import_images
    LibraryKind.VIDEO -> R.string.import_videos
    LibraryKind.PDF -> R.string.library_pdf
})

private fun sortLabel(sort: LibrarySort): Int = when (sort) {
    LibrarySort.NEWEST -> R.string.library_newest
    LibrarySort.OLDEST -> R.string.library_oldest
    LibrarySort.TITLE -> R.string.library_by_title
    LibrarySort.SIZE -> R.string.library_by_size
    LibrarySort.CREATED -> R.string.library_by_created
    LibrarySort.DURATION -> R.string.library_by_duration
    LibrarySort.LAST_VIEWED -> R.string.library_by_last_viewed
    LibrarySort.MODIFIED -> R.string.library_by_modified
    LibrarySort.SEASON -> R.string.library_by_season
    LibrarySort.EPISODE -> R.string.library_by_episode
}

/** Async owned-file decode; no resolver or original-file mutation from a lazy card. */
@Composable
internal fun PrivateMediaThumbnail(item: MediaEntity, photos: PrivatePhotos, scale: ContentScale,
                                  decodeEnabled:Boolean=true,onAspect: (Float) -> Unit) {
    var measured by remember { mutableStateOf(IntSize.Zero) }
    var bitmap by remember(item.id, item.sha256,item.coverRevision, photos) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failed by remember(item.id, item.sha256,item.coverRevision, photos) { mutableStateOf(false) }
    val maxSide = thumbnailBucket(measured.width, measured.height, item.width, item.height, scale == ContentScale.Crop)
    LaunchedEffect(item.id, item.sha256,item.coverRevision, photos, maxSide,decodeEnabled) {
        if (maxSide == 0 || !decodeEnabled) return@LaunchedEffect
        failed = false
        try { bitmap = photos.thumbnail(item, maxSide) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true }
        catch (_: OutOfMemoryError) { failed = true }
    }
    val ready = bitmap
    LaunchedEffect(ready) { if (ready != null) onAspect(ready.width.toFloat() / ready.height) }
    Box(Modifier.fillMaxSize().onSizeChanged { measured = it },contentAlignment=Alignment.Center) {
        if (ready != null) Image(ready.asImageBitmap(), stringResource(R.string.photo_thumbnail, item.title),
            modifier = Modifier.fillMaxSize().testTag("photo_thumbnail_${item.id}"), contentScale = scale)
        else Icon(when (item.kind) { "VIDEO" -> Icons.Default.VideoLibrary; "PDF" -> Icons.Default.PictureAsPdf; else -> Icons.Default.Image },
            contentDescription = if (failed) stringResource(R.string.photo_thumbnail_failed) else null,
            modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MaterialCardBadges(
    warning: Boolean,
    favorite: Boolean,
    onWarning: () -> Unit,
    modifier: Modifier = Modifier,
    selection: @Composable () -> Unit = {},
) {
    Row(modifier.zIndex(1f), verticalAlignment = Alignment.CenterVertically) {
        if (warning) MaterialWarningBadge(onClick = onWarning)
        if (favorite) Icon(Icons.Default.Favorite, "В избранном", tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(6.dp).background(Color.Black.copy(alpha = .65f), CircleShape)
                .padding(4.dp).size(16.dp))
        selection()
    }
}

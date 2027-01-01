package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.LibraryScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class Destination(val title: Int) {
    LIBRARY(R.string.library), FAVORITES(R.string.favorites), CONTINUE(R.string.continue_watching),
    CATEGORIES(R.string.categories), COLLECTIONS(R.string.collections), TAGS(R.string.tags),
    PEOPLE(R.string.people), MARKERS(R.string.markers), ORGANIZATION_HUB(R.string.organization_hub), TRASH(R.string.trash),
    JOURNAL(R.string.operations_journal), SETTINGS(R.string.settings), ABOUT(R.string.about)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArcanumRoot(
    catalog: CatalogDatabase,
    securitySettings: (@Composable () -> Unit)? = null,
    onLock: (() -> Unit)? = null,
    onImportFiles: (() -> Unit)? = null,
    onExport: ((List<String>) -> Unit)? = null,
    onShare: ((List<String>) -> Unit)? = null,
    onExportSelection: ((String,Boolean)->Unit)?=null,
    importNotice: Int? = null,
    importPanel: (@Composable () -> Unit)? = null,
    libraryAuthorized: (() -> Boolean)? = null,
    onOpenImportBatch: ((String)->Unit)?=null,
    onOpenExportBatch: ((String)->Unit)?=null,
    onOpenImportQueue: (() -> Unit)? = null,
    onDiagnosticExport: ((DiagnosticFormat)->Unit)? = null,
    onImportGallery: (() -> Unit)? = null,
    onImportDocuments: (() -> Unit)? = null,
    onCatalogPermissions: (() -> Unit)? = null
) {
    val compactLandscape=compactLandscapeViewport()
    val navMemory:NavigationMemory=androidx.lifecycle.viewmodel.compose.viewModel()
    val rootContext=androidx.compose.ui.platform.LocalContext.current
    var destination by remember(navMemory){navMemory.state("root:destination"){
        if(libraryAuthorized?.invoke()==true && BulkLinkDraftStore(rootContext).hasDraft())Destination.ORGANIZATION_HUB
        else Destination.LIBRARY
    }}
    var mainTab by remember(navMemory){navMemory.state("root:mainTab"){Destination.LIBRARY}}
    LaunchedEffect(destination){if(destination==Destination.LIBRARY || destination==Destination.COLLECTIONS)mainTab=destination}
    var importExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(destination) { importExpanded=false }
    androidx.activity.compose.BackHandler(importExpanded) { importExpanded=false }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val mainLibrary = destination == Destination.LIBRARY || destination == Destination.COLLECTIONS
    var searchRequest by remember { mutableIntStateOf(0) }
    var createRequest by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    androidx.activity.compose.BackHandler(destination!=Destination.LIBRARY || drawer.isOpen || importExpanded) {
        when { drawer.isOpen -> scope.launch { drawer.close() }; importExpanded -> importExpanded=false; else -> destination=Destination.LIBRARY }
    }
    val context=androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(destination) {
        if(libraryAuthorized?.invoke()==true)(context.applicationContext as? ArcanumApplication)?.diagnostics?.record(
            DiagnosticArea.UI,DiagnosticEvent.UI_DESTINATION,value=destination.ordinal.toLong())
    }
    val chrome = remember { RootChrome() }
    var relationRequest by remember{mutableStateOf<FileRelationTarget?>(null)}
    val navigateRelation:(FileRelationTarget)->Unit={target->
        if(libraryAuthorized?.invoke()==true){
            relationRequest=target
            chrome.viewer=null
            destination=when(target.kind){
                "PERSON"->Destination.PEOPLE
                "TAG"->Destination.TAGS
                "CATEGORY"->Destination.CATEGORIES
                else->Destination.COLLECTIONS
            }
        }
    }
    val viewingMedia=chrome.viewer!=null
    LaunchedEffect(catalog,libraryAuthorized,viewingMedia) {
        val gate=libraryAuthorized ?: return@LaunchedEffect
        if(gate() && !viewingMedia)refreshCatalogMetadata(context,catalog,gate)
    }
    var count by remember { mutableStateOf<Int?>(null) }
    var catalogError by remember { mutableStateOf(false) }
    LaunchedEffect(catalog) {
        try { catalog.mediaDao().observeActiveCount().collect { count = it } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { catalogError = true;(context.applicationContext as? ArcanumApplication)?.diagnostics?.record(DiagnosticArea.UI,DiagnosticEvent.CATALOG_FAILED) }
    }
    val exitGate=remember{DoubleBackExitGate()}
    val notices=LocalArcanumNotices.current
    val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val rootExitEnabled=destination==Destination.LIBRARY && !drawer.isOpen && !importExpanded && !chrome.hidden && libraryAuthorized?.invoke()==true
    LaunchedEffect(rootExitEnabled){if(!rootExitEnabled)exitGate.reset()}
    DisposableEffect(lifecycle){
        val observer=androidx.lifecycle.LifecycleEventObserver{_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_PAUSE)exitGate.reset()}
        lifecycle.addObserver(observer);onDispose{lifecycle.removeObserver(observer);exitGate.reset()}
    }
    androidx.activity.compose.BackHandler(rootExitEnabled){
        if(libraryAuthorized?.invoke()==true){
            if(exitGate.press(android.os.SystemClock.elapsedRealtime()))context.findMlViewerActivity()?.finish()
            else if(notices!=null)notices.show("Для выхода нажмите «Назад» ещё раз")
            else android.widget.Toast.makeText(context,"Для выхода нажмите «Назад» ещё раз",android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    CompositionLocalProvider(LocalRootChrome provides chrome,LocalFileRelationNavigation provides navigateRelation) {
    Box(Modifier.fillMaxSize().stopVideoPreviewOnTap(chrome.stopVideoPreview != null) {
        chrome.stopVideoPreview?.invoke()
    }) {
    Box(Modifier.fillMaxSize().then(if(chrome.viewer!=null)Modifier.clearAndSetSemantics{} else Modifier)) {
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !chrome.hidden,
        drawerContent = {
            val panel = MaterialTheme.colorScheme.surface
            val foreground = MaterialTheme.colorScheme.onSurface
            val accent = MaterialTheme.colorScheme.primary
            ModalDrawerSheet(Modifier.widthIn(max = 360.dp).fillMaxWidth(.85f),
                drawerShape = RoundedCornerShape(0.dp), drawerContainerColor = panel,
                drawerContentColor = foreground) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.arcanum_logo), stringResource(R.string.personal_library), Modifier.size(44.dp).then(Modifier.clip(androidx.compose.foundation.shape.CircleShape)))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.app_name), modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium, color = foreground)
                        if (onLock != null) FilledIconButton(onClick = {
                            scope.launch { drawer.close() }; onLock()
                        }, shape = RoundedCornerShape(12.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent,
                                contentColor = MaterialTheme.colorScheme.onPrimary)) {
                            Icon(Icons.Default.Lock, stringResource(R.string.security_lock_now))
                        }
                    }
                    val sections = listOf(
                        "Медиатека" to listOf(Destination.LIBRARY,Destination.CONTINUE,Destination.FAVORITES),
                        "Организация" to listOf(Destination.ORGANIZATION_HUB,Destination.CATEGORIES,Destination.TAGS,Destination.PEOPLE,Destination.MARKERS),
                        "Управление" to listOf(Destination.TRASH,Destination.JOURNAL,Destination.SETTINGS,Destination.ABOUT)
                    )
                    sections.forEachIndexed { index, (label, destinations) ->
                        if(index>0)HorizontalDivider(Modifier.padding(horizontal=12.dp,vertical=6.dp),color=foreground.copy(alpha=.09f))
                        Text(label,style=MaterialTheme.typography.labelMedium,color=foreground.copy(alpha=.62f),
                            modifier=Modifier.padding(start=16.dp,top=6.dp,bottom=3.dp))
                        if (index == 2 && onOpenImportQueue != null) {
                            NavigationDrawerItem(label={Text("Импорт")}, selected=false,
                                onClick={scope.launch { drawer.close() }; onOpenImportQueue()},
                                icon={Icon(Icons.Outlined.FileDownload,null)}, shape=RoundedCornerShape(12.dp),
                                colors=NavigationDrawerItemDefaults.colors(unselectedContainerColor=Color.Transparent, unselectedTextColor=foreground, unselectedIconColor=foreground),
                                modifier=Modifier.height(48.dp))
                        }
                        destinations.forEach { item ->
                        NavigationDrawerItem(
                            label = { Text(if(item == Destination.MARKERS) "Закладки PDF" else stringResource(item.title)) },
                            selected = destination == item || (item == Destination.LIBRARY && mainLibrary),
                            onClick = { destination = if(item==Destination.LIBRARY)mainTab else item; scope.launch { drawer.close() } },
                            icon = { Icon(when (item) {
                                Destination.LIBRARY -> Icons.Outlined.GridView
                                Destination.FAVORITES -> Icons.Outlined.FavoriteBorder
                                Destination.CONTINUE -> Icons.Outlined.PlayCircleOutline
                                Destination.CATEGORIES -> Icons.Outlined.Folder
                                Destination.COLLECTIONS -> Icons.Outlined.Collections
                                Destination.TAGS -> ArcanumTagIcon
                                Destination.PEOPLE -> Icons.Outlined.People
                                Destination.MARKERS -> Icons.Outlined.BookmarkBorder
                                Destination.ORGANIZATION_HUB -> Icons.Outlined.FilterList
                                Destination.TRASH -> Icons.Outlined.DeleteOutline
                                Destination.JOURNAL -> Icons.Outlined.History
                                Destination.SETTINGS -> Icons.Outlined.Settings
                                Destination.ABOUT -> Icons.Outlined.Info
                            }, null) },
                            shape = RoundedCornerShape(12.dp),
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                unselectedContainerColor = Color.Transparent,
                                selectedTextColor = accent, selectedIconColor = accent,
                                unselectedTextColor = foreground, unselectedIconColor = foreground),
                            modifier = Modifier.height(48.dp)
                        )
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                if(!chrome.hidden && compactLandscape) {
                    Row(Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets).height(48.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        IconButton(onClick={scope.launch{drawer.open()}}) {
                            Icon(Icons.Default.Menu,stringResource(R.string.menu),Modifier.size(24.dp))
                        }
                        if(mainLibrary) {
                            Text(stringResource(R.string.app_name),style=MaterialTheme.typography.titleMedium,
                                maxLines=1,modifier=Modifier.padding(end=8.dp))
                            TabRow(selectedTabIndex=if(destination==Destination.LIBRARY)0 else 1,
                                modifier=Modifier.weight(1f),containerColor=MaterialTheme.colorScheme.background) {
                                Tab(selected=destination==Destination.LIBRARY,onClick={destination=Destination.LIBRARY},modifier=Modifier.height(48.dp)){
                                    Text("Материалы",maxLines=1,style=MaterialTheme.typography.labelLarge)
                                }
                                Tab(selected=destination==Destination.COLLECTIONS,onClick={destination=Destination.COLLECTIONS},modifier=Modifier.height(48.dp)){
                                    Text("Коллекции",maxLines=1,style=MaterialTheme.typography.labelLarge)
                                }
                            }
                            chrome.shuffle?.takeIf { destination==Destination.LIBRARY }?.let { action ->
                                LibraryShuffleButton(action)
                            }
                            IconButton(onClick={searchRequest++}){Icon(Icons.Outlined.Search,"Поиск")}
                        } else Text(stringResource(destination.title),Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,
                            maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                } else if(!chrome.hidden) TopAppBar(
                    title = { Text(stringResource(if (mainLibrary) R.string.app_name else destination.title),fontWeight=FontWeight.Medium,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onClick = { scope.launch { drawer.open() } }) {
                        Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.menu),modifier=Modifier.size(24.dp))
                    } },
                    actions = {
                        chrome.shuffle?.takeIf { destination==Destination.LIBRARY }?.let { LibraryShuffleButton(it) }
                        if(mainLibrary) IconButton(onClick={searchRequest++}) { Icon(Icons.Outlined.Search,"Поиск") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
            },
            floatingActionButton = {
                if (!chrome.hidden && !chrome.selecting && mainLibrary && !catalogError &&
                    (destination == Destination.COLLECTIONS || onImportFiles != null || (onImportGallery!=null && onImportDocuments!=null))) {
                    val direct=destination==Destination.LIBRARY && onImportGallery!=null && onImportDocuments!=null
                    Column(horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        androidx.compose.animation.AnimatedVisibility(importExpanded && direct) {
                            Column(Modifier.width(IntrinsicSize.Max),horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                ExtendedFloatingActionButton(onClick={importExpanded=false;onImportGallery?.invoke()},
                                    icon={Icon(Icons.Outlined.PhotoLibrary,null)},text={Text("Галерея")},modifier=Modifier.fillMaxWidth().testTag("import_source_gallery"),
                                    containerColor=MaterialTheme.colorScheme.surface,contentColor=MaterialTheme.colorScheme.primary)
                                ExtendedFloatingActionButton(onClick={importExpanded=false;onImportDocuments?.invoke()},
                                    icon={Icon(Icons.Outlined.FolderOpen,null)},text={Text("Файлы")},
                                    modifier=Modifier.fillMaxWidth().testTag("import_source_files"),
                                    containerColor=MaterialTheme.colorScheme.surface,contentColor=MaterialTheme.colorScheme.primary)
                            }
                        }
                        FloatingActionButton(onClick = {
                            if(destination == Destination.COLLECTIONS) createRequest++
                            else if(direct)importExpanded=!importExpanded else onImportFiles?.invoke()
                        }, shape=RoundedCornerShape(15.dp), containerColor=MaterialTheme.colorScheme.primary,
                            contentColor=MaterialTheme.colorScheme.onPrimary) {
                            Icon(if(importExpanded && direct)Icons.Default.Close else Icons.Default.Add,
                                contentDescription = if(destination == Destination.COLLECTIONS) "Создать коллекцию" else stringResource(R.string.import_files))
                        }
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { insets ->
            Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 12.dp, vertical = if(compactLandscape) 0.dp else 4.dp),
                verticalArrangement = Arrangement.spacedBy(if(compactLandscape) 2.dp else 6.dp)) {
                if (mainLibrary && !chrome.hidden && !compactLandscape) {
                    TabRow(selectedTabIndex=if(destination==Destination.LIBRARY) 0 else 1,
                        containerColor=MaterialTheme.colorScheme.background) {
                        Tab(selected=destination==Destination.LIBRARY,onClick={destination=Destination.LIBRARY},text={Text("Материалы",maxLines=1)})
                        Tab(selected=destination==Destination.COLLECTIONS,onClick={destination=Destination.COLLECTIONS},text={Text("Коллекции",maxLines=1)})
                    }
                }
                CompositionLocalProvider(LocalNavigationMemory provides navMemory,LocalNavigationPrefix provides destination.name) {
                key(destination) { when (destination) {
                    Destination.LIBRARY -> {
                        if(!chrome.selecting) {
                            importNotice?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
                            importPanel?.invoke()
                        }
                        if (catalogError) ErrorNotice(stringResource(R.string.catalog_error))
                        else if (count == null) {
                            StartupBrandLoading(Modifier.fillMaxWidth().weight(1f))
                        }
                        else {
                            val gate = libraryAuthorized
                            if (gate != null && gate()) {
                                LibraryBrowser(catalog, LibraryScope.ALL, gate, Modifier.weight(1f), onExport = onExport,onShare=onShare,onExportSelection=onExportSelection,mainLibrary=true,searchRequest=searchRequest)
                            } else if (count == 0) EmptyState(stringResource(R.string.empty_library))
                        }
                    }
                    Destination.FAVORITES, Destination.CONTINUE, Destination.TRASH -> {
                        val gate = libraryAuthorized
                        if (gate != null && gate()) {
                            val section = when (destination) {
                                Destination.FAVORITES -> LibraryScope.FAVORITES
                                Destination.CONTINUE -> LibraryScope.CONTINUE
                                else -> LibraryScope.TRASH
                            }
                            LibraryBrowser(catalog, section, gate, Modifier.weight(1f), onExport = onExport,onShare=onShare,onExportSelection=onExportSelection)
                        } else EmptyState(stringResource(R.string.empty_section))
                    }
                    Destination.CATEGORIES, Destination.TAGS, Destination.COLLECTIONS, Destination.PEOPLE -> {
                        val gate=libraryAuthorized
                        if(gate!=null && gate()) CatalogDirectoryScreen(catalog,when(destination) {
                            Destination.CATEGORIES -> "CATEGORY";Destination.TAGS -> "TAG"
                            Destination.PEOPLE -> "PERSON";else -> "COLLECTION"
                        },gate,Modifier.weight(1f),onExport,onShare,onExportSelection,
                            mainCollections=destination==Destination.COLLECTIONS,searchRequest=searchRequest,createRequest=createRequest,
                            relationRequest=relationRequest?.takeIf{it.kind==when(destination){
                                Destination.CATEGORIES->"CATEGORY";Destination.TAGS->"TAG";Destination.PEOPLE->"PERSON";else->"COLLECTION"
                            }},onRelationConsumed={relationRequest=null})
                    }
                    Destination.ORGANIZATION_HUB -> {
                        val gate=libraryAuthorized
                        if(gate!=null && gate()) OrganizationHub(catalog,gate,Modifier.weight(1f),onExport,onShare,onExportSelection)
                    }
                    Destination.MARKERS -> {
                        val gate=libraryAuthorized
                        if(gate!=null && gate())AnnotationHub(catalog,gate,Modifier.weight(1f),onShare=onShare)
                    }
                    Destination.JOURNAL -> {
                        val gate=libraryAuthorized
                        if(gate!=null && gate())OperationJournal(catalog,gate,onOpenImportBatch,onOpenExportBatch,onExport,
                            Modifier.weight(1f))
                    }
                    Destination.SETTINGS -> {
                        val gate=libraryAuthorized
                        if(gate!=null && gate())CatalogSettings(catalog,gate,securitySettings,onCatalogPermissions)
                        else if(securitySettings!=null)securitySettings()
                        else EmptyState(stringResource(R.string.empty_section))
                    }
                    Destination.ABOUT -> {
                        val gate=libraryAuthorized
                        val journal=(context.applicationContext as? ArcanumApplication)?.diagnostics
                        if(gate!=null && gate())AboutScreen(gate,journal,onDiagnosticExport)
                        else EmptyState(stringResource(R.string.empty_section))
                    }
                } }
                }
            }
        }
    }
    }
    if(libraryAuthorized?.invoke()==true) chrome.viewer?.let { slot ->
        Box(Modifier.matchParentSize().background(Color.Black).pointerInput(slot.token) {
            // Keep empty letterbox space in this hit path, never pass taps to the catalog.
            awaitPointerEventScope { while(true) awaitPointerEvent(PointerEventPass.Final) }
        }) {
            CompositionLocalProvider(LocalViewerInActivity provides true) {slot.content()}
        }
    }
    }
    }
}

@Composable
private fun ColumnScope.EmptyState(text: String) {
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.LibraryScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class Destination(val title: Int) {
    LIBRARY(R.string.library), FAVORITES(R.string.favorites), CONTINUE(R.string.continue_watching),
    CATEGORIES(R.string.categories), COLLECTIONS(R.string.collections), TAGS(R.string.tags),
    PEOPLE(R.string.people), MARKERS(R.string.markers), TRASH(R.string.trash),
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
    onOpenExportBatch: ((String)->Unit)?=null
) {
    var destination by rememberSaveable { mutableStateOf(Destination.LIBRARY) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context=androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(catalog,libraryAuthorized) {
        val gate=libraryAuthorized ?: return@LaunchedEffect
        if(gate())refreshCatalogMetadata(context,catalog,gate)
    }
    var count by remember { mutableStateOf<Int?>(null) }
    var catalogError by remember { mutableStateOf(false) }
    LaunchedEffect(catalog) {
        try { catalog.mediaDao().observeActiveCount().collect { count = it } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { catalogError = true }
    }
    val chrome = remember { RootChrome() }
    CompositionLocalProvider(LocalRootChrome provides chrome) {
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !chrome.hidden,
        drawerContent = {
            val dark = MaterialTheme.colorScheme.background.luminance() < .5f
            val panel = if (dark) Color(0xFF191A1F) else MaterialTheme.colorScheme.surface
            val foreground = if (dark) Color(0xFFF0EFF4) else MaterialTheme.colorScheme.onSurface
            val accent = if (dark) Color(0xFFE8BC65) else MaterialTheme.colorScheme.primary
            ModalDrawerSheet(Modifier.fillMaxWidth(.85f).widthIn(max = 360.dp),
                drawerShape = RoundedCornerShape(0.dp), drawerContainerColor = panel,
                drawerContentColor = foreground) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.arcanum_logo), stringResource(R.string.personal_library), Modifier.size(44.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.app_name), modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium, color = foreground)
                        if (onLock != null) FilledIconButton(onClick = {
                            scope.launch { drawer.close() }; onLock()
                        }, shape = RoundedCornerShape(12.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent,
                                contentColor = if (dark) Color.Black else MaterialTheme.colorScheme.onPrimary)) {
                            Icon(Icons.Default.Lock, stringResource(R.string.security_lock_now))
                        }
                    }
                    val sections = listOf(
                        "Медиатека" to listOf(Destination.LIBRARY,Destination.FAVORITES,Destination.CONTINUE,Destination.MARKERS),
                        "Организация" to listOf(Destination.CATEGORIES,Destination.COLLECTIONS,Destination.PEOPLE,Destination.TAGS),
                        "Управление" to listOf(Destination.TRASH,Destination.JOURNAL,Destination.SETTINGS,Destination.ABOUT)
                    )
                    sections.forEachIndexed { index, (label, destinations) ->
                        if(index>0)HorizontalDivider(Modifier.padding(horizontal=12.dp,vertical=6.dp),color=foreground.copy(alpha=.09f))
                        Text(label,style=MaterialTheme.typography.labelMedium,color=foreground.copy(alpha=.62f),
                            modifier=Modifier.padding(start=16.dp,top=6.dp,bottom=3.dp))
                        destinations.forEach { item ->
                        NavigationDrawerItem(
                            label = { Text(stringResource(item.title)) },
                            selected = destination == item,
                            onClick = { destination = item; scope.launch { drawer.close() } },
                            icon = { Icon(when (item) {
                                Destination.LIBRARY -> Icons.Outlined.GridView
                                Destination.FAVORITES -> Icons.Outlined.FavoriteBorder
                                Destination.CONTINUE -> Icons.Outlined.PlayCircleOutline
                                Destination.CATEGORIES -> Icons.Outlined.Folder
                                Destination.COLLECTIONS -> Icons.Outlined.Collections
                                Destination.TAGS -> ArcanumTagIcon
                                Destination.PEOPLE -> Icons.Outlined.People
                                Destination.MARKERS -> Icons.Outlined.BookmarkBorder
                                Destination.TRASH -> Icons.Outlined.DeleteOutline
                                Destination.JOURNAL -> Icons.Outlined.History
                                Destination.SETTINGS -> Icons.Outlined.Settings
                                Destination.ABOUT -> Icons.Outlined.Info
                            }, null) },
                            shape = RoundedCornerShape(12.dp),
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = accent.copy(alpha = .14f),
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
                if(!chrome.hidden) TopAppBar(
                    title = { Text(stringResource(if (destination == Destination.LIBRARY) R.string.app_name else destination.title),fontWeight=FontWeight.Medium,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onClick = { scope.launch { drawer.open() } }) {
                        Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.menu),modifier=Modifier.size(24.dp))
                    } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
            },
            floatingActionButton = {
                if (!chrome.selecting && destination == Destination.LIBRARY && onImportFiles != null && !catalogError) {
                    FloatingActionButton(onClick = onImportFiles, shape=RoundedCornerShape(15.dp), containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.import_files))
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { insets ->
            Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (destination) {
                    Destination.LIBRARY -> {
                        if(!chrome.selecting) {
                            importNotice?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
                            importPanel?.invoke()
                        }
                        if (catalogError) Text(stringResource(R.string.catalog_error), color = MaterialTheme.colorScheme.error)
                        else if (count == null) {
                            CircularProgressIndicator()
                            Text(stringResource(R.string.loading))
                        }
                        else {
                            if(!chrome.selecting) Text(pluralStringResource(R.plurals.material_count, count!!, count!!),
                                style = MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            val gate = libraryAuthorized
                            if (gate != null && gate()) {
                                LibraryBrowser(catalog, LibraryScope.ALL, gate, Modifier.weight(1f), onExport = onExport,onShare=onShare,onExportSelection=onExportSelection)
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
                        },gate,Modifier.weight(1f),onExport,onShare,onExportSelection)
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
                        if(gate!=null && gate())CatalogSettings(catalog,gate,securitySettings)
                        else if(securitySettings!=null)securitySettings()
                        else EmptyState(stringResource(R.string.empty_section))
                    }
                    Destination.ABOUT -> {
                        Text(stringResource(R.string.version, BuildConfig.VERSION_NAME))
                        Text(stringResource(R.string.offline_description))
                        Text(stringResource(R.string.development_status), style = MaterialTheme.typography.bodySmall)
                        ComponentVersions()
                    }
                }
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

package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.*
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
    SETTINGS(R.string.settings), ABOUT(R.string.about)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArcanumRoot(
    catalog: CatalogDatabase,
    securitySettings: (@Composable () -> Unit)? = null,
    onLock: (() -> Unit)? = null,
    onImportFiles: (() -> Unit)? = null,
    importNotice: Int? = null,
    importPanel: (@Composable () -> Unit)? = null,
    libraryAuthorized: (() -> Boolean)? = null
) {
    var destination by rememberSaveable { mutableStateOf(Destination.LIBRARY) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var count by remember { mutableStateOf<Int?>(null) }
    var catalogError by remember { mutableStateOf(false) }
    LaunchedEffect(catalog) {
        try { catalog.mediaDao().observeActiveCount().collect { count = it } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { catalogError = true }
    }
    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(Modifier.fillMaxWidth(.85f).widthIn(max = 360.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 16.dp))
                    Text(stringResource(R.string.personal_library), style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    Destination.entries.forEach { item ->
                        if (item in listOf(Destination.CATEGORIES, Destination.TRASH, Destination.SETTINGS)) {
                            HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        }
                        if (item == Destination.SETTINGS && onLock != null) {
                            NavigationDrawerItem(
                                label = { Text(stringResource(R.string.security_lock_now)) },
                                selected = false,
                                onClick = { scope.launch { drawer.close() }; onLock() },
                                icon = { Icon(Icons.Default.Lock, null) },
                                modifier = Modifier.padding(horizontal = 12.dp).height(48.dp)
                            )
                        }
                        NavigationDrawerItem(
                            label = { Text(stringResource(item.title)) },
                            selected = destination == item,
                            onClick = { destination = item; scope.launch { drawer.close() } },
                            icon = { Icon(when (item) {
                                Destination.LIBRARY -> Icons.Default.GridView
                                Destination.FAVORITES -> Icons.Default.FavoriteBorder
                                Destination.CONTINUE -> Icons.Default.PlayCircle
                                Destination.CATEGORIES -> Icons.Default.Folder
                                Destination.COLLECTIONS -> Icons.Default.Collections
                                Destination.TAGS -> Icons.Default.Label
                                Destination.PEOPLE -> Icons.Default.People
                                Destination.MARKERS -> Icons.Default.BookmarkBorder
                                Destination.TRASH -> Icons.Default.DeleteOutline
                                Destination.SETTINGS -> Icons.Default.Settings
                                Destination.ABOUT -> Icons.Default.Info
                            }, null) },
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                selectedIconColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier.padding(horizontal = 12.dp).height(48.dp)
                        )
                    }
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(if (destination == Destination.LIBRARY) R.string.app_name else destination.title)) },
                    navigationIcon = { IconButton(onClick = { scope.launch { drawer.open() } }) {
                        Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.menu))
                    } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
            },
            floatingActionButton = {
                if (destination == Destination.LIBRARY && onImportFiles != null && !catalogError) {
                    FloatingActionButton(onClick = onImportFiles, containerColor = MaterialTheme.colorScheme.primary,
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
                        importNotice?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
                        importPanel?.invoke()
                        if (catalogError) Text(stringResource(R.string.catalog_error), color = MaterialTheme.colorScheme.error)
                        else if (count == null) {
                            CircularProgressIndicator()
                            Text(stringResource(R.string.loading))
                        }
                        else {
                            Text(pluralStringResource(R.plurals.material_count, count!!, count!!),
                                style = MaterialTheme.typography.bodySmall)
                            val gate = libraryAuthorized
                            if (gate != null && gate()) {
                                LibraryBrowser(catalog, LibraryScope.ALL, gate, Modifier.weight(1f))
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
                            LibraryBrowser(catalog, section, gate, Modifier.weight(1f))
                        } else EmptyState(stringResource(R.string.empty_section))
                    }
                    Destination.ABOUT -> {
                        Text(stringResource(R.string.version, BuildConfig.VERSION_NAME))
                        Text(stringResource(R.string.offline_description))
                        Text(stringResource(R.string.development_status), style = MaterialTheme.typography.bodySmall)
                    }
                    Destination.SETTINGS -> if (securitySettings != null) securitySettings()
                        else EmptyState(stringResource(R.string.empty_section))
                    else -> EmptyState(stringResource(R.string.empty_section))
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

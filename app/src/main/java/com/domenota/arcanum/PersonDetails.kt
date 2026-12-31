package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Collections
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException

/** All derived links are read from the catalog, never materialized as duplicate files or direct links. */
@Composable
internal fun PersonDetails(catalog: CatalogDatabase,person: DirectoryRow,authorized: ()->Boolean,
    modifier: Modifier=Modifier,onExport: ((List<String>)->Unit)?=null,onShare: ((List<String>)->Unit)?=null,
    onExportSelection: ((String,Boolean)->Unit)?=null) {
    var tab by rememberNavigationState("person:${person.id}:tab"){"MEDIA"}
    var links by rememberNavigationState("person:${person.id}:links"){"ALL"}
    var collectionValidated by remember(person.id){mutableStateOf(false)}
    var collection by rememberNavigationState<DirectoryRow?>("person:${person.id}:collection"){null}
    var offset by rememberNavigationState("person:${person.id}:offset"){0}
    var rows by remember(person.id) {mutableStateOf(emptyList<DirectoryRow>())}
    var failed by remember(person.id) {mutableStateOf(false)}
    LaunchedEffect(person.id,tab,offset) {
        if(tab=="COLLECTIONS") {
            try {
                requireCatalogAccess(authorized);failed=false
                catalog.relationsDao().personCollections(person.id,100,offset).collect {
                    requireCatalogAccess(authorized);rows=it
                }
            }catch(c: CancellationException){throw c}catch(_: Exception){failed=true}
        }
    }
    LaunchedEffect(person.id){
        val saved=collection
        if(saved!=null)try{
            requireCatalogAccess(authorized)
            val current=catalog.relationsDao().collection(saved.id)
            requireCatalogAccess(authorized)
            collection=if(current==null)null else saved.copy(name=current.name)
        }catch(e:CancellationException){throw e}catch(_:Exception){collection=null;failed=true}
        collectionValidated=true
    }
    val listState=rememberedListPosition("person:${person.id}:collections:$offset",rows.isNotEmpty() && collection==null && tab=="COLLECTIONS",rows.map{it.id})
    val selecting=LocalRootChrome.current?.selecting==true
    val compact = compactLandscapeViewport()
    val narrowLandscape = compact && measuredViewport().first < 620
    val currentCatalog by rememberUpdatedState(catalog)
    val currentAuthorization by rememberUpdatedState(authorized)
    val extras = remember(person.id) {
        movableContentOf<Boolean> { compactActions ->
            PersonExtrasActions(currentCatalog, person.id, currentAuthorization, compactActions)
        }
    }
    val tabs = listOf("MEDIA" to "Материалы", "COLLECTIONS" to "Коллекции")
    val linkOptions = listOf("ALL" to "Все связи", "DIRECT" to "Прямые связи", "DERIVED" to "Через метки и сериалы")
    var linkMenu by remember { mutableStateOf(false) }
    val tabBar: @Composable (Modifier) -> Unit = { tabModifier ->
        TabRow(selectedTabIndex = tabs.indexOfFirst { it.first == tab }.coerceAtLeast(0),
            modifier = tabModifier, containerColor = MaterialTheme.colorScheme.background) {
            tabs.forEach { (value, label) ->
                Tab(selected = tab == value, onClick = { tab = value; collection = null },
                    text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) })
            }
        }
    }
    val linkFilter: @Composable () -> Unit = {
        Box {
            val linkLabel = linkOptions.first { it.first == links }.second
            if (narrowLandscape) {
                IconButton(onClick = { linkMenu = true }, modifier = Modifier.semantics { stateDescription = linkLabel }) {
                    Icon(Icons.Outlined.Link, "Связи", tint = MaterialTheme.colorScheme.primary)
                }
            } else {
                TextButton(onClick = { linkMenu = true }, modifier = if (compact) Modifier.widthIn(max = 172.dp) else Modifier) {
                    Text(linkLabel, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Default.ExpandMore, null)
                }
            }
            ArcanumMenu(expanded = linkMenu, onDismissRequest = { linkMenu = false }) {
                linkOptions.forEach { (value, label) ->
                    ArcanumMenuRow(label, links == value, { links = value; linkMenu = false }, { Icon(Icons.Outlined.Link, null) })
                }
            }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)) {
        if (!selecting) {
            if (compact) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    tabBar(Modifier.weight(1f))
                    if (tab == "MEDIA") linkFilter()
                    extras(true)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PersonPortrait(catalog, person.id, authorized, Modifier.size(48.dp))
                    PersonSummary(catalog, person, authorized, Modifier.weight(1f).padding(start = 12.dp))
                }
                extras(false)
                tabBar(Modifier.fillMaxWidth())
                if (tab == "MEDIA") linkFilter()
            }
        }
        when(tab) {
            "MEDIA" -> {
                key(links) {LibraryBrowser(catalog,LibraryScope.ALL,authorized,Modifier.weight(1f),personId=person.id,personLinks=links,
                    onExport=onExport,onShare=onShare,onExportSelection=onExportSelection,compactAnnotationToggle=true)}
            }
            else -> {
                val group=collection.takeIf{collectionValidated}
                if(group!=null) {
                    BackHandler {collection=null}
                    if(!selecting) Row(verticalAlignment=Alignment.CenterVertically) {
                        IconButton(onClick={collection=null}) {Icon(androidx.compose.material.icons.Icons.Filled.ArrowBack,"Назад")}
                        Text(group.name,style=MaterialTheme.typography.titleMedium)
                    }
                    key(group.id) {LibraryBrowser(catalog,LibraryScope.ALL,authorized,Modifier.weight(1f),collectionId=group.id,
                        onExport=onExport,onShare=onShare,onExportSelection=onExportSelection,compactAnnotationToggle=compact)}
                }else {
                    if(failed)ErrorNotice("Не удалось загрузить коллекции")
                    else if(rows.isEmpty())ArcanumEmptyState("Нет связанных коллекций","",Icons.Default.Collections)
                    if(rows.isNotEmpty())LazyColumn(Modifier.weight(1f),state=listState) {
                        items(rows,key={it.id}) {row->
                            OutlinedCard(onClick={if(authorized())collection=row},modifier=Modifier.fillMaxWidth().padding(vertical=3.dp)) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(row.name)
                                    Text(pluralStringResource(R.plurals.material_count,row.count,row.count),style=MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    if(offset>0 || rows.size==100) Row {
                        CatalogAction(Icons.Outlined.ChevronLeft,"Предыдущие",enabled=offset>0){offset=(offset-100).coerceAtLeast(0)}
                        CatalogAction(Icons.Outlined.ChevronRight,"Следующие",enabled=rows.size==100){offset+=100}
                    }
                }
            }
        }
    }
}


@Composable
internal fun PersonSummary(
    catalog: CatalogDatabase,
    person: DirectoryRow,
    authorized: () -> Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    var aliases by remember(person.id) { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(catalog, person.id) {
        try {
            requireCatalogAccess(authorized)
            val names = catalog.relationsDao().personAliases(person.id).map { it.name }
            requireCatalogAccess(authorized)
            aliases = names
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            aliases = emptyList()
        }
    }
    val count = pluralStringResource(R.plurals.material_count, person.count, person.count)
    Column(modifier) {
        if (compact) {
            Text(person.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (compact && aliases.isNotEmpty()) "$count · ${aliases.joinToString(", ")}" else count,
            style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!compact && aliases.isNotEmpty()) {
            Text(aliases.joinToString(", "), style = MaterialTheme.typography.bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

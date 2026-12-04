package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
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
    var tab by remember(person.id) {mutableStateOf("MEDIA")}
    var links by remember(person.id) {mutableStateOf("ALL")}
    var collection by remember(person.id) {mutableStateOf<DirectoryRow?>(null)}
    var offset by remember(person.id) {mutableIntStateOf(0)}
    var rows by remember(person.id) {mutableStateOf(emptyList<DirectoryRow>())}
    var failed by remember(person.id) {mutableStateOf(false)}
    var aliases by remember(person.id) {mutableStateOf(emptyList<String>())}
    LaunchedEffect(person.id) {
        try {
            requireCatalogAccess(authorized)
            aliases=catalog.relationsDao().personAliases(person.id).map {it.name}
            requireCatalogAccess(authorized)
        }catch(c: CancellationException){throw c}catch(_: Exception){failed=true}
    }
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
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            PersonPortrait(catalog,person.id,authorized,Modifier.size(68.dp))
            Column(Modifier.weight(1f).padding(start=12.dp)) {
                Text(person.name,style=MaterialTheme.typography.titleMedium)
                Text(pluralStringResource(R.plurals.material_count,person.count,person.count))
                if(aliases.isNotEmpty())Text(aliases.joinToString(", "),style=MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf("MEDIA" to "Материалы","MARKERS" to "Метки","COLLECTIONS" to "Коллекции").forEach {(value,label)->
                FilterChip(selected=tab==value,onClick={tab=value;collection=null},label={Text(label)})
            }
        }
        when(tab) {
            "MEDIA" -> {
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("ALL" to "Все связи","DIRECT" to "Прямые","DERIVED" to "Через метки и сериалы").forEach {(value,label)->
                        FilterChip(selected=links==value,onClick={links=value},label={Text(label)})
                    }
                }
                key(links) {LibraryBrowser(catalog,LibraryScope.ALL,authorized,Modifier.weight(1f),personId=person.id,personLinks=links,
                    onExport=onExport,onShare=onShare,onExportSelection=onExportSelection)}
            }
            "MARKERS" -> AnnotationHub(catalog,authorized,Modifier.weight(1f),personId=person.id,onShare=onShare)
            else -> {
                val group=collection
                if(group!=null) {
                    BackHandler {collection=null}
                    TextButton(onClick={collection=null}) {Text("Назад · ${group.name}")}
                    key(group.id) {LibraryBrowser(catalog,LibraryScope.ALL,authorized,Modifier.weight(1f),collectionId=group.id,
                        onExport=onExport,onShare=onShare,onExportSelection=onExportSelection)}
                }else {
                    if(failed)Text("Не удалось загрузить коллекции",color=MaterialTheme.colorScheme.error)
                    else if(rows.isEmpty())Text("Связанных коллекций пока нет")
                    LazyColumn(Modifier.weight(1f)) {
                        items(rows,key={it.id}) {row->
                            OutlinedCard(onClick={if(authorized())collection=row},modifier=Modifier.fillMaxWidth().padding(vertical=3.dp)) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(row.name)
                                    Text(pluralStringResource(R.plurals.material_count,row.count,row.count),style=MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    Row {
                        TextButton(enabled=offset>0,onClick={offset=(offset-100).coerceAtLeast(0)}) {Text("Предыдущие")}
                        TextButton(enabled=rows.size==100,onClick={offset+=100}) {Text("Следующие")}
                    }
                }
            }
        }
    }
}

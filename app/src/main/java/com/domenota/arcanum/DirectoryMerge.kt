package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.*

@Composable
internal fun DirectoryMerge(catalog: CatalogDatabase,kind: String,source: DirectoryRow,authorized: ()->Boolean,
    onClose: ()->Unit,onMerged: ()->Unit) {
    val dao=catalog.relationsDao();val scope=rememberCoroutineScope()
    var term by remember {mutableStateOf("")};var rows by remember {mutableStateOf(emptyList<DirectoryRow>())}
    var target by remember {mutableStateOf<DirectoryRow?>(null)}
    var inspectedTargetId by remember { mutableStateOf<String?>(null) }
    var detailsOpen by remember { mutableStateOf(false) }
    var aliases by remember {mutableStateOf(emptyList<String>())}
    var counts by remember {mutableStateOf<MergeCounts?>(null)}
    var descriptions by remember {mutableStateOf("")};var portraitConflict by remember {mutableStateOf(false)}
    var confirmed by remember {mutableStateOf(false)};var busy by remember {mutableStateOf(false)};var error by remember {mutableStateOf(false)}
    LaunchedEffect(kind,term) {try {
        val flow=if(kind=="PERSON")dao.people(catalogKey(term),200,0)else dao.tagDirectory(catalogKey(term),200,0)
        flow.collect {requireCatalogAccess(authorized);rows=it.filter {row->row.id!=source.id}}
    }catch(c: CancellationException){throw c}catch(_: Exception){error=true}}
    LaunchedEffect(target?.id) {
        counts=null;confirmed=false;inspectedTargetId=null;detailsOpen=false
        aliases=emptyList();descriptions="";portraitConflict=false
        target?.let {chosen->try {
            requireCatalogAccess(authorized)
            counts=dao.mergeCounts(kind,source.id,chosen.id)
            aliases=if(kind=="PERSON") {
                val from=requireNotNull(dao.person(source.id));val to=requireNotNull(dao.person(chosen.id))
                descriptions=listOf(to.description,from.description).filter {it.isNotBlank()}.distinct().joinToString("\n\n")
                portraitConflict=from.portraitStorageName!=null && to.portraitStorageName!=null && from.portraitStorageName!=to.portraitStorageName
                (dao.personAliases(from.id).map {it.name}+dao.personAliases(to.id).map {it.name}+from.name).distinctBy(::catalogKey)
            } else (dao.tagAliases(source.id).map {it.name}+dao.tagAliases(chosen.id).map {it.name}+source.name).distinctBy(::catalogKey)
            requireCatalogAccess(authorized)
            inspectedTargetId=chosen.id
        }catch(c: CancellationException){throw c}catch(_: Exception){error=true}}
    }
    AssignmentDialog(
        onDismissRequest={if(!busy)onClose()},expanded=true,fullEditor=true,
        title={Text("Объединить записи",style=MaterialTheme.typography.titleMedium)},
        text={
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val short = maxHeight < 250.dp
                Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        MergeRecordCaption("Исходная",source.name,Modifier.weight(1f))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward,null,tint=MaterialTheme.colorScheme.primary)
                        MergeRecordCaption("Основная",target?.name ?: "Выберите запись",Modifier.weight(1f))
                    }
                    if(!short) Text("ID и имя основной записи сохранятся. Исходная запись удалится после переноса связей.",
                        style=MaterialTheme.typography.bodySmall)
                    OutlinedTextField(term,{term=it.take(120)},label={Text("Поиск основной записи")},
                        singleLine=true,enabled=!busy,modifier=Modifier.fillMaxWidth().testTag("directory_merge_search"),
                        trailingIcon={SearchClear(term,!busy){term=""}})
                    LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("directory_merge_results"),
                        verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        items(rows,key={it.id}) {row ->
                            val chosen=target?.id==row.id
                            Surface(shape=MaterialTheme.shapes.small,border=warningTagBorder(row.warning),
                                color=if(chosen)MaterialTheme.colorScheme.primary.copy(alpha=.10f)
                                    else MaterialTheme.colorScheme.surface,
                                modifier=Modifier.fillMaxWidth().warningTagIdentity(row.id,row.warning)) {
                                Row(Modifier.fillMaxWidth().heightIn(min=48.dp)
                                    .selectable(chosen,enabled=!busy && authorized(),role=Role.RadioButton,onClick={
                                        if(authorized() && target?.id!=row.id) {
                                            confirmed=false;inspectedTargetId=null;target=row
                                        }
                                    }).padding(horizontal=8.dp,vertical=4.dp),
                                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    if(kind=="PERSON")PersonPortrait(catalog,row.id,authorized,Modifier.size(30.dp))
                                    else Icon(directoryIcon(kind),null,Modifier.size(20.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(row.name,maxLines=1,overflow=TextOverflow.Ellipsis)
                                        Text(pluralStringResource(R.plurals.material_count,row.count,row.count),
                                            style=MaterialTheme.typography.labelSmall)
                                    }
                                    RadioButton(selected=chosen,onClick=null,enabled=!busy)
                                }
                            }
                        }
                    }
                    val chosen=target
                    if(chosen!=null && inspectedTargetId==chosen.id) {
                        if(detailsOpen && !short) Column(Modifier.heightIn(max=96.dp).verticalScroll(rememberScrollState())) {
                            Text("ID и имя основной записи сохранятся. Исходная запись удалится после переноса связей.")
                            counts?.let {Text("Материалов: ${it.mediaCount}, меток: ${it.markerCount}, закладок: ${it.bookmarkCount}. Включая корзину.")}
                            Text("Псевдонимов: ${aliases.size}. " + aliases.take(20).joinToString(", ") +
                                if(aliases.size>20)"…" else "")
                            if(descriptions.isNotEmpty()) Text("Описания сохранятся вместе (${descriptions.length} символов).")
                            if(portraitConflict) Text("Сохранится фото основной записи.")
                        }
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            TextButton(onClick={detailsOpen=!detailsOpen},enabled=!short && !busy) {
                                Text(if(detailsOpen)"Свернуть" else "Последствия")
                            }
                            Checkbox(confirmed,{confirmed=it},enabled=!busy)
                            Text("Подтверждаю объединение",style=MaterialTheme.typography.bodySmall)
                        }
                    }
                    if(error)ErrorNotice("Не удалось подготовить или выполнить объединение. Данные не изменены.")
                    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton={PrimaryAction(enabled=target!=null && inspectedTargetId==target?.id && counts!=null &&
            confirmed && !busy && descriptions.length<=16000,onClick={
            val chosen=target ?: return@PrimaryAction
            if(!authorized() || inspectedTargetId!=chosen.id || !confirmed || busy)return@PrimaryAction
            busy=true;scope.launch {try {
                if(kind=="PERSON")dao.mergePeople(source.id,chosen.id,authorized)else dao.mergeTags(source.id,chosen.id,authorized)
                requireCatalogAccess(authorized);onMerged()
            }catch(c: CancellationException){throw c}catch(_: Exception){error=true}finally{busy=false}}
        }) {Text("Объединить")}},
        dismissButton={SecondaryAction(enabled=!busy,onClick=onClose) {Text("Отмена")}})
}

@Composable
private fun MergeRecordCaption(label:String,name:String,modifier:Modifier) {
    Column(modifier) {
        Text(label,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(name,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyMedium)
    }
}

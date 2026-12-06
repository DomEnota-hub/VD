package com.domenota.arcanum

import androidx.compose.foundation.layout.*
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
    var aliases by remember {mutableStateOf(emptyList<String>())}
    var counts by remember {mutableStateOf<MergeCounts?>(null)}
    var descriptions by remember {mutableStateOf("")};var portraitConflict by remember {mutableStateOf(false)}
    var confirmed by remember {mutableStateOf(false)};var busy by remember {mutableStateOf(false)};var error by remember {mutableStateOf(false)}
    LaunchedEffect(kind,term) {try {
        val flow=if(kind=="PERSON")dao.people(catalogKey(term),200,0)else dao.tagDirectory(catalogKey(term),200,0)
        flow.collect {requireCatalogAccess(authorized);rows=it.filter {row->row.id!=source.id}}
    }catch(c: CancellationException){throw c}catch(_: Exception){error=true}}
    LaunchedEffect(target?.id) {
        counts=null;confirmed=false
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
        }catch(c: CancellationException){throw c}catch(_: Exception){error=true}}
    }
    ArcanumAlertDialog(onDismissRequest={if(!busy)onClose()},title={Text("Объединить «${source.name}»")},text={Column {
        Text("Выберите основную запись. Её ID и имя сохранятся; запись «${source.name}» после переноса связей будет удалена.",style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(term,{term=it.take(120)},label={Text("Поиск основной записи")},singleLine=true,enabled=!busy,trailingIcon={SearchClear(term,!busy){term=""}})
        LazyColumn(Modifier.heightIn(max=160.dp)) {items(rows,key={it.id}) {row->
            TextButton(enabled=!busy,onClick={target=row}) {Text((if(target?.id==row.id)"✓ " else "")+row.name)}
        }}
        target?.let {chosen->
            Text("Основная запись: ${chosen.name}",style=MaterialTheme.typography.titleSmall)
            counts?.let {Text("Уникальных материалов: ${it.mediaCount}; меток: ${it.markerCount}; закладок: ${it.bookmarkCount}. Включая корзину.")}
            Text("Псевдонимов после объединения: ${aliases.size}. Равные после нормализации варианты объединяются.",style=MaterialTheme.typography.bodySmall)
            Text(aliases.take(20).joinToString(", ")+(if(aliases.size>20)"…" else ""),maxLines=4)
            if(descriptions.isNotEmpty())Text("Описания сохраняются вместе (${descriptions.length} символов).",style=MaterialTheme.typography.bodySmall)
            if(portraitConflict)Text("Сохранится фото основной записи. Байты обоих производных фото не удаляются.",style=MaterialTheme.typography.bodySmall)
            Row {Checkbox(confirmed,{confirmed=it},enabled=!busy);Text("Подтверждаю объединение связей и записей")}
        }
        if(error)ErrorNotice("Не удалось подготовить или выполнить объединение. Данные не изменены.")
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    }},confirmButton={PrimaryAction(enabled=target!=null && counts!=null && confirmed && !busy && descriptions.length<=16000,onClick={
        val chosen=target ?: return@PrimaryAction
        busy=true;scope.launch {try {
            if(kind=="PERSON")dao.mergePeople(source.id,chosen.id,authorized)else dao.mergeTags(source.id,chosen.id,authorized)
            requireCatalogAccess(authorized);onMerged()
        }catch(c: CancellationException){throw c}catch(_: Exception){error=true}finally{busy=false}}
    }) {Text("Объединить")}},dismissButton={SecondaryAction(enabled=!busy,onClick=onClose) {Text("Отмена")}})
}

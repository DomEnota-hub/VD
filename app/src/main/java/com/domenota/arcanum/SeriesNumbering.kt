package com.domenota.arcanum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Explicit ordered preview; only catalog labels and membership are modified. */
@Composable
internal fun SeriesNumberingDialog(catalog: CatalogDatabase,series: String,session: String,
    authorized: ()->Boolean,onClose: ()->Unit,onApplied: (() -> Unit)?=null) {
    var rows by remember {mutableStateOf<List<MediaEntity>?>(null)}
    var season by remember {mutableStateOf("1")}
    var start by remember {mutableStateOf("1")}
    var digits by remember {mutableStateOf("2")}
    var prefix by remember {mutableStateOf("Серия ")}
    var sequence by remember(series) {mutableStateOf(false)}
    var rename by remember {mutableStateOf(false)}
    var busy by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf<String?>(null)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(series,session) {
        try {
            requireCatalogAccess(authorized)
            sequence=catalog.relationsDao().collection(series)?.cycleLayout=="SEQUENCE"
            if(sequence) {season="0";prefix="Часть "}
            val selected=catalog.relationsDao().selectedEpisodes(session)
            requireCatalogAccess(authorized)
            if(selected.size>500)error="За один раз можно пронумеровать до 500 видео."
            else rows=selected.sortedWith(compareBy<MediaEntity> {naturalEpisodeKey(it.originalName)}.thenBy {it.id})
        }catch(c: CancellationException){throw c}
        catch(_: Exception){error="Не удалось загрузить выбранные видео."}
    }
    val videos=rows
    val s=if(sequence)0 else season.toIntOrNull();val n=start.toIntOrNull();val d=digits.toIntOrNull()
    val valid=videos!=null && videos.isNotEmpty() && s!=null && s>=0 && n!=null && n>=0 &&
        n.toLong()+videos.size-1<=Int.MAX_VALUE && d!=null && d in 1..6 && (!rename || prefix.isNotBlank())
    fun move(index: Int,delta: Int) {
        val list=rows?.toMutableList() ?: return
        val target=index+delta
        if(target !in list.indices)return
        val value=list.removeAt(index);list.add(target,value);rows=list
    }
    ArcanumAlertDialog(onDismissRequest={if(!busy)onClose()},title={Text(if(sequence)"Порядок частей" else "Нумерация серий")},
        text={Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                if(!sequence)OutlinedTextField(season,{season=it.filter(Char::isDigit).take(10)},label={Text("Сезон")},singleLine=true,modifier=Modifier.weight(1f),enabled=!busy)
                OutlinedTextField(start,{start=it.filter(Char::isDigit).take(10)},label={Text("Начать с")},singleLine=true,modifier=Modifier.weight(1f),enabled=!busy)
            }
            Row {Checkbox(rename,{rename=it},enabled=!busy);Text("Переименовать",modifier=Modifier.padding(top=12.dp))}
            if(rename)Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(prefix,{prefix=it.take(110)},label={Text("Префикс")},singleLine=true,enabled=!busy,modifier=Modifier.weight(2f))
                OutlinedTextField(digits,{digits=it.filter(Char::isDigit).take(1)},label={Text("Цифр")},singleLine=true,modifier=Modifier.weight(1f),enabled=!busy)
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text("${videos?.size ?: 0} видео",style=MaterialTheme.typography.bodySmall)
                TextButton(enabled=!busy,onClick={rows=rows?.reversed()}){Text("Обратный порядок")}
            }
            if(videos==null && error==null)CircularProgressIndicator()
            if(videos?.isEmpty()==true)Text("Нет выбранных видео")
            LazyColumn(Modifier.fillMaxWidth().heightIn(max=230.dp)) {
                itemsIndexed(videos.orEmpty(),key={_,row->row.id}) {index,row->
                    Row {
                        Column(Modifier.weight(1f)) {
                            val number=if(valid)(requireNotNull(n)+index).toString().padStart(requireNotNull(d),'0') else "—"
                            Text(if(rename && valid)prefix+number else (if(sequence)"Часть " else "Серия ")+number+" · "+row.title,maxLines=2)
                            Text(row.originalName,style=MaterialTheme.typography.bodySmall,maxLines=1)
                        }
                        CatalogAction(Icons.Outlined.KeyboardArrowUp,"Выше",enabled=!busy && index>0){move(index,-1)}
                        CatalogAction(Icons.Outlined.KeyboardArrowDown,"Ниже",enabled=!busy && index<videos.orEmpty().lastIndex){move(index,1)}
                    }
                    HorizontalDivider()
                }
            }
            error?.let {ErrorNotice(it)}
        }},
        confirmButton={PrimaryAction(enabled=valid && !busy,onClick={
            busy=true;error=null
            scope.launch {
                try {
                    catalog.relationsDao().applyEpisodeNumbering(series,requireNotNull(rows).map {it.id},
                        requireNotNull(s),requireNotNull(n),prefix,requireNotNull(d),rename,authorized)
                    if(onApplied!=null)onApplied() else onClose()
                }catch(c: CancellationException){throw c}
                catch(_: Exception){error="Не удалось назначить номера материалов цикла."}
                finally{busy=false}
            }
        }) {Text("Применить")}},
        dismissButton={SecondaryAction(enabled=!busy,onClick=onClose) {Text("Отмена")}})
}

/** Existing cycles plus exact-name creation, with a stable results viewport. */
@Composable
internal fun SeriesPickerDialog(catalog: CatalogDatabase,authorized: ()->Boolean,
    onClose: ()->Unit,onSelect: (String)->Unit) {
    val dao=catalog.relationsDao()
    val scope=rememberCoroutineScope()
    var term by remember {mutableStateOf("")}
    var limit by remember(term){mutableIntStateOf(50)}
    var rows by remember(term) {mutableStateOf(emptyList<DirectoryRow>())}
    var ready by remember(term) {mutableStateOf(false)}
    var failed by remember {mutableStateOf(false)}
    var creating by remember {mutableStateOf(false)}
    var layout by remember {mutableStateOf("SEASONS")}
    val normalized=catalogKey(term)
    LaunchedEffect(catalog,term,limit) {
        try {
            failed=false
            dao.seriesDirectory(normalized,limit,0).collect {
                requireCatalogAccess(authorized);rows=it;ready=true
            }
        }catch(c: CancellationException){throw c}
        catch(_: Exception){failed=true}
    }
    val canCreate=ready && !failed && catalogName(term).isNotBlank() &&
        rows.none {catalogKey(it.name)==normalized}
    AssignmentDialog(onDismissRequest={if(!creating)onClose()},title={Text("Выбрать цикл")},
        text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(term,{term=it.take(120);ready=false},
                label={Text("Поиск цикла")},singleLine=true,enabled=!creating,modifier=Modifier.fillMaxWidth(),trailingIcon={SearchClear(term,!creating){term="";ready=false}})
            val listState=androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(term){listState.scrollToItem(0)}
            AutoLoadAssignmentTail(listState,rows.size,ready && !creating && !failed && authorized(),
                if(rows.size==limit && limit<Int.MAX_VALUE){{limit=(limit.toLong()+50).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}} else null,term)
            Box(Modifier.fillMaxWidth().height(180.dp)) {
                if(!ready && !failed)CircularProgressIndicator(Modifier.align(androidx.compose.ui.Alignment.Center))
                if(failed)ErrorNotice("Не удалось загрузить или сохранить цикл")
                if(ready)LazyColumn(Modifier.fillMaxSize(),state=listState) {
                    itemsIndexed(rows,key={_,row->row.id}) {_,row->
                        TextButton(onClick={if(authorized() && !creating)onSelect(row.id)},
                            modifier=Modifier.fillMaxWidth(),enabled=!creating) {Text(row.name,maxLines=2)}
                    }
                }
            }

            if(canCreate) {
                SettingsChoiceRow("Структура",layout,listOf("SEASONS" to "По сезонам",
                    "SEQUENCE" to "Последовательный список"),!creating){layout=it}
                Button(enabled=!creating && authorized(),modifier=Modifier.fillMaxWidth(),onClick={
                    creating=true
                    val name=catalogName(term)
                    scope.launch {
                        try {
                            requireCatalogAccess(authorized)
                            val id=dao.createOrSelectCycle(java.util.UUID.randomUUID().toString(),name,layout,authorized)
                            requireCatalogAccess(authorized);onSelect(id)
                        }catch(c:CancellationException){throw c}
                        catch(_:Exception){failed=true}
                        finally{creating=false}
                    }
                }) {Text("Создать «"+catalogName(term)+"»",maxLines=2)}
            }
        }},confirmButton={TextButton(enabled=!creating,onClick=onClose){Text("Отмена")}})
}

internal fun naturalEpisodeKey(name:String):String=Regex("[0-9]+").replace(name.lowercase(java.util.Locale.ROOT)){match->
    val digits=match.value.trimStart('0').ifEmpty{"0"}
    digits.length.toString().padStart(6,'0')+":"+digits
}

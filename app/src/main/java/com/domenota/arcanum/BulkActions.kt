package com.domenota.arcanum

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.*

@Composable
internal fun BulkActions(catalog: CatalogDatabase,session: String,query: LibraryQuery,authorized: ()->Boolean,
    onClose: ()->Unit,onExportSelection: ((String,Boolean)->Unit)?,seriesId: String?=null) {
    val totals by catalog.selectionDao().totals(session).collectAsState(SelectionTotals(0,0))
    val context=LocalContext.current
    var removalResult by remember {mutableStateOf<String?>(null)}
    var numbering by remember {mutableStateOf(false)}
    var numberSeries by remember {mutableStateOf<String?>(null)}
    var chooseSeries by remember {mutableStateOf(false)}
    val scope=rememberCoroutineScope();val bulk=remember(catalog,session) {BulkCatalog(catalog,authorized)}
    var busy by remember {mutableStateOf(false)};var error by remember {mutableStateOf(false)}
    var confirmation by remember {mutableStateOf<String?>(null)};var links by remember {mutableStateOf<String?>(null)}
    var chosen by remember {mutableStateOf(emptySet<String>())};var removing by remember {mutableStateOf(false)}
    var undo by remember {mutableStateOf(false)};var menu by remember {mutableStateOf(false)}
    var categoryPicker by remember {mutableStateOf(false)};var categoryId by remember {mutableStateOf<String?>(null)}
    fun action(block: suspend ()->Unit) {
        if(busy || !authorized())return
        busy=true;scope.launch {try {requireCatalogAccess(authorized);block();requireCatalogAccess(authorized)}
            catch(c: CancellationException){throw c}catch(_: Exception){error=true}finally{busy=false}}
    }
    Column(verticalArrangement=Arrangement.spacedBy(2.dp)) {
        Row {
            Text("Выбрано: ${totals.count} · ${Formatter.formatFileSize(LocalContext.current,totals.bytes)}",modifier=Modifier.weight(1f))
            TextButton(enabled=!busy,onClick=onClose) {Text("Готово")}
        }
        Row {
            TextButton(enabled=!busy,onClick={action {bulk.selectAll(session,query)}}) {Text("Все по фильтру")}
            TextButton(enabled=!busy,onClick={action {catalog.selectionDao().clear(session);undo=false}}) {Text("Снять все")}
            Box {
                TextButton(enabled=!busy && totals.count>0,onClick={menu=true}) {Text("Действия")}
                DropdownMenu(menu,{menu=false}) {
                    fun choose(value: String){menu=false;confirmation=value}
                    if(query.scope==LibraryScope.TRASH) {
                        DropdownMenuItem(text={Text("Восстановить")},onClick={choose("RESTORE")})
                        if(TransferAcceptance.PERMANENT_TRASH_PURGE)
                            DropdownMenuItem(text={Text("Удалить навсегда",color=MaterialTheme.colorScheme.error)},onClick={choose("PURGE")})
                    } else {
                        DropdownMenuItem(text={Text(if(seriesId!=null)"Нумерация серий" else "Добавить сезон / серии")},onClick={
                            menu=false
                            if(seriesId!=null){numberSeries=seriesId;numbering=true}else chooseSeries=true
                        })
                        DropdownMenuItem(text={Text("В избранное")},onClick={choose("FAVORITE")})
                        DropdownMenuItem(text={Text("Убрать из избранного")},onClick={choose("UNFAVORITE")})
                        listOf("TAG" to "Теги","PERSON" to "Люди","COLLECTION" to "Подборки").forEach {(kind,label)->
                            DropdownMenuItem(text={Text(label)},onClick={menu=false;links=kind;chosen=emptySet();removing=false})
                        }
                        DropdownMenuItem(text={Text("Назначить категорию")},onClick={menu=false;categoryId=null;categoryPicker=true})
                        DropdownMenuItem(text={Text("Убрать категорию")},onClick={choose("NO_CATEGORY")})
                        if(onExportSelection!=null) {
                            DropdownMenuItem(text={Text("Экспорт")},onClick={menu=false;onExportSelection(session,false)})
                            DropdownMenuItem(text={Text("Поделиться через копию")},onClick={menu=false;onExportSelection(session,true)})
                        }
                        DropdownMenuItem(text={Text("В корзину")},onClick={choose("TRASH")})
                    }
                }
            }
            if(undo)TextButton(enabled=!busy,onClick={action {bulk.restore(session,true);undo=false}}) {Text("Отменить корзину")}
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error)Text("Операция завершена не полностью. Проверьте оставшиеся материалы.",color=MaterialTheme.colorScheme.error)
        removalResult?.let {Text(it,style=MaterialTheme.typography.bodySmall)}
    }
    if(chooseSeries)SeriesPickerDialog(catalog,authorized,onClose={chooseSeries=false},onSelect={
        chooseSeries=false;numberSeries=it;numbering=true
    })
    val targetSeries=numberSeries
    if(numbering && targetSeries!=null)SeriesNumberingDialog(catalog,targetSeries,session,authorized,onClose={numbering=false;numberSeries=null})
    if(categoryPicker)AlertDialog(onDismissRequest={if(!busy)categoryPicker=false},title={Text("Назначить категорию")},
        text={Column {FilterDirectoryChoice(catalog,"CATEGORY",categoryId,authorized) {categoryId=it}
            Text("Категория изменится у выбранных материалов. Файлы останутся без изменений.")}},
        confirmButton={TextButton(enabled=!busy && categoryId!=null,onClick={action {bulk.category(session,requireNotNull(categoryId));categoryPicker=false}}) {Text("Применить")}},
        dismissButton={TextButton(enabled=!busy,onClick={categoryPicker=false}) {Text("Отмена")}})
    confirmation?.let {choice->AlertDialog(onDismissRequest={if(!busy)confirmation=null},title={Text("Применить к ${totals.count} материалам?")},
        text={Text(when(choice) {
            "TRASH"->"Материалы переместятся в корзину с возможностью восстановления. Физические файлы останутся."
            "PURGE"->"Выбранные материалы будут удалены с устройства без возможности восстановления. Внешние файлы не затрагиваются."
            else->"Изменятся только записи и связи каталога. Исходные файлы останутся без изменений."
        })},
        confirmButton={TextButton(enabled=!busy,onClick={action {
            when(choice){"TRASH"->{bulk.trash(session);undo=true};"RESTORE"->bulk.restore(session,false)
                "FAVORITE"->bulk.favorite(session,true);"UNFAVORITE"->bulk.favorite(session,false);"NO_CATEGORY"->bulk.category(session,null)
                "PURGE"->{
                    val result=PrivateRemovalCoordinator(context,catalog,authorized).purgeSelection(session)
                    removalResult="Удалено: ${result.first}, не завершено: ${result.second}"
                }}
            confirmation=null
        }}) {Text("Применить")}},dismissButton={TextButton(enabled=!busy,onClick={confirmation=null}) {Text("Отмена")}})}
    links?.let {kind->AlertDialog(onDismissRequest={if(!busy)links=null},title={Text("Связи выбранных материалов")},text={Column {
        Row {FilterChip(!removing,{removing=false},{Text("Добавить")});Spacer(Modifier.width(8.dp));FilterChip(removing,{removing=true},{Text("Снять")})}
        MaterialLinkChoices(catalog,kind,chosen,authorized,!busy) {chosen=it}
        Text(if(removing)"Будут сняты только выбранные прямые связи. Метки и закладки сохранят свои связи." else "Существующие связи сохранятся.",style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton(enabled=!busy && chosen.isNotEmpty(),onClick={action {bulk.links(session,kind,chosen,removing);links=null}}) {Text("Применить")}},
        dismissButton={TextButton(enabled=!busy,onClick={links=null}) {Text("Отмена")}})}
}

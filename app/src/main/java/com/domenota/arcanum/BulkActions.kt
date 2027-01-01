package com.domenota.arcanum

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.*

private data class BulkTile(val label:String,val icon:ImageVector,val run:()->Unit,val danger:Boolean=false)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BulkActions(catalog: CatalogDatabase,session: String,query: LibraryQuery,authorized: ()->Boolean,
    onClose: ()->Unit,onExportSelection: ((String,Boolean)->Unit)?,seriesId: String?=null,rangeMode:Boolean=false,onRange:()->Unit={},trashAction:String?=null,onTrashActionConsumed:()->Unit={},onSelectionProcessed:(Boolean,String?)->Unit={_,_->},onTrashCommitted:()->Unit={}) {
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
    var creatingGroupLink by remember {mutableStateOf(false)}
    var menu by remember {mutableStateOf(false)}
    var categoryPicker by remember {mutableStateOf(false)};var categoryId by remember {mutableStateOf<String?>(null)}
    LaunchedEffect(trashAction) { if(trashAction!=null) { if(!busy && totals.count>0 && query.scope==LibraryScope.TRASH && authorized())confirmation=trashAction;onTrashActionConsumed() } }
    fun action(block: suspend ()->Unit) {
        if(busy || !authorized())return
        busy=true;scope.launch {try {requireCatalogAccess(authorized);block();requireCatalogAccess(authorized)}
            catch(c: CancellationException){throw c}catch(_: Exception){error=true}finally{busy=false}}
    }
    androidx.activity.compose.BackHandler {if(!busy)onClose()}
    var all by remember(query) { mutableStateOf(false) }
    LaunchedEffect(query,totals.count,busy) {
        if(authorized()) all=try { bulk.allSelected(session,query) }
        catch(c:CancellationException){throw c}catch(_:Exception){false}
    }
    Column(verticalArrangement=Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            IconButton(enabled=!busy,onClick=onClose) {Icon(Icons.Outlined.Close,"Выйти из выбора")}
            Column(Modifier.weight(1f)) {
                Text("${totals.count}",style=MaterialTheme.typography.titleMedium)
                Text(Formatter.formatFileSize(context,totals.bytes),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(enabled=!busy,onClick={action {
                if(all){catalog.selectionDao().clear(session)}else bulk.selectAll(session,query)
            }}) {Icon(if(all)Icons.Outlined.CheckBox else Icons.Outlined.SelectAll,if(all)"Снять все" else "Выбрать все по фильтру")}
            IconButton(enabled=!busy,onClick=onRange) {Icon(Icons.Outlined.CropFree,"Выбрать диапазон",tint=if(rangeMode)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)}
            IconButton(enabled=!busy && totals.count>0,onClick={menu=true}) {Icon(Icons.Outlined.MoreVert,"Действия")}
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error)ErrorNotice("Операция завершена не полностью. Проверьте оставшиеся материалы.")
        removalResult?.let {Text(it,style=MaterialTheme.typography.bodySmall)}
    }
    if(menu) ModalBottomSheet(onDismissRequest={menu=false},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),dragHandle=null) {
        fun choose(value:String){menu=false;confirmation=value}
        val tiles=buildList {
            if(!all)add(BulkTile("Снять все",Icons.Outlined.Clear,{menu=false;action {catalog.selectionDao().clear(session)}}))
            if(query.scope==LibraryScope.TRASH) {
                // Main trash actions are persistent in LibraryBrowser's footer.
            } else {
                if(seriesId!=null) {
                    add(BulkTile("Просмотрено",Icons.Outlined.CheckCircle,{menu=false;action{bulk.markWatched(session,true)}}))
                    add(BulkTile("Не просмотрено",Icons.Outlined.RadioButtonUnchecked,{menu=false;action{bulk.markWatched(session,false)}}))
                }
                add(BulkTile("Циклы",Icons.Outlined.VideoLibrary,{menu=false;if(seriesId!=null){numberSeries=seriesId;numbering=true}else chooseSeries=true}))
                add(BulkTile("В избранное",Icons.Outlined.FavoriteBorder,{choose("FAVORITE")}))
                add(BulkTile("Из избранного",Icons.Outlined.HeartBroken,{choose("UNFAVORITE")}))
                listOf("TAG" to "Теги","PERSON" to "Люди","COLLECTION" to "Коллекции").forEach {(kind,label)->
                    add(BulkTile(label,directoryIcon(kind),{menu=false;links=kind;chosen=emptySet();removing=false}))
                }
                add(BulkTile("Категория",Icons.Outlined.Folder,{menu=false;categoryId=null;categoryPicker=true}))
                add(BulkTile("Без категории",Icons.Outlined.FolderOff,{choose("NO_CATEGORY")}))
                if(onExportSelection!=null){
                    add(BulkTile("Экспорт",Icons.Outlined.FileDownload,{menu=false;onExportSelection(session,false)}))
                    add(BulkTile("Поделиться",Icons.Outlined.Share,{menu=false;onExportSelection(session,true)}))
                }
                add(BulkTile("В корзину",Icons.Outlined.DeleteOutline,{choose("TRASH")},true))
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal=16.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            tiles.chunked(3).forEach {row->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach {tile->
                        Column(Modifier.weight(1f).clickable(enabled=!busy && authorized(),onClick=tile.run).padding(vertical=12.dp,horizontal=3.dp),
                            horizontalAlignment=Alignment.CenterHorizontally) {
                            val tint=if(tile.danger)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            Icon(tile.icon,null,tint=tint,modifier=Modifier.size(24.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(tile.label,style=MaterialTheme.typography.labelSmall,textAlign=TextAlign.Center,color=tint)
                        }
                    }
                    repeat(3-row.size){Spacer(Modifier.weight(1f))}
                }
            }
        }
    }
    if(chooseSeries)SeriesPickerDialog(catalog,authorized,onClose={chooseSeries=false},onSelect={
        chooseSeries=false;numberSeries=it;numbering=true
    })
    val targetSeries=numberSeries
    if(numbering && targetSeries!=null)SeriesNumberingDialog(catalog,targetSeries,session,authorized,onClose={numbering=false;numberSeries=null})
    if(categoryPicker)AssignmentDialog(onDismissRequest={if(!busy)categoryPicker=false},expanded=true,fullEditor=true,
        title={GroupAssignmentTitle("Назначить категорию",if(categoryId==null)0 else 1)},
        text={
            Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                MaterialLinkChoices(catalog,"CATEGORY",setOfNotNull(categoryId),authorized,!busy,single=true,
                    expandedModifier=Modifier.weight(1f)) { categoryId=it.firstOrNull() }
            }
        },
        confirmButton={PrimaryAction(enabled=!busy && categoryId!=null,onClick={action {bulk.category(session,requireNotNull(categoryId));categoryPicker=false}}) {Text("Применить")}},
        dismissButton={SecondaryAction(enabled=!busy,onClick={categoryPicker=false}) {Text("Отмена")}})
    confirmation?.let {choice->ArcanumAlertDialog(onDismissRequest={if(!busy)confirmation=null},title={Text("Применить к ${totals.count} материалам?")},
        text={Text(when(choice) {
            "TRASH"->"Материалы переместятся в корзину с возможностью восстановления. Физические файлы останутся."
            "PURGE"->"Выбранные материалы будут удалены с устройства без возможности восстановления. Внешние файлы не затрагиваются."
            else->"Изменятся только записи и связи каталога. Исходные файлы останутся без изменений."
        })},
        confirmButton={PrimaryAction(enabled=!busy,destructive=choice in setOf("TRASH","PURGE"),onClick={action {
            val before=catalog.selectionDao().count(session)
            var message:String?=null
            when(choice){
                "TRASH"->{val moved=bulk.trash(session);if(moved>0)onTrashCommitted();message="В корзину: $moved из $before"}
                "RESTORE"->{val restored=bulk.restore(session,false);message="Восстановлено: $restored из $before"}
                "FAVORITE"->bulk.favorite(session,true);"UNFAVORITE"->bulk.favorite(session,false);"NO_CATEGORY"->bulk.category(session,null)
                "PURGE"->{
                    val result=PrivateRemovalCoordinator(context,catalog,authorized).purgeSelection(session)
                    message="Удалено: ${result.first}, не завершено: ${result.second}"
                }}
            requireCatalogAccess(authorized)
            confirmation=null
            if(choice in setOf("TRASH","RESTORE","PURGE")) {
                val remaining=catalog.selectionDao().count(session)
                removalResult=if(remaining>0)message else null
                onSelectionProcessed(remaining==0L,message)
            }
        }}) {Text("Применить")}},dismissButton={SecondaryAction(enabled=!busy,onClick={confirmation=null}) {Text("Отмена")}})}
    links?.let {kind->
        val linkEnabled=!busy && !creatingGroupLink && authorized()
        AssignmentDialog(onDismissRequest={if(!busy && !creatingGroupLink)links=null},expanded=true,fullEditor=true,
            title={GroupAssignmentTitle(when(kind){"TAG"->"Теги";"PERSON"->"Люди";else->"Коллекции"},chosen.size)},
            text={
                val controls:@Composable ()->Unit={
                    Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
                        Text("${totals.count} материалов",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            FilterChip(!removing,{if(removing && linkEnabled){removing=false;chosen=emptySet()}},{Text("Добавить")},enabled=linkEnabled)
                            FilterChip(removing,{if(!removing && linkEnabled){removing=true;chosen=emptySet()}},{Text("Убрать")},enabled=linkEnabled)
                        }
                    }
                }
                key(kind,removing){
                    GroupAssignmentBody(catalog,kind,chosen,authorized,!busy,allowCreate=!removing,
                        header=controls,onCreatingChanged={creatingGroupLink=it}){chosen=it}
                }
            },confirmButton={PrimaryAction(enabled=linkEnabled && chosen.isNotEmpty(),onClick={
                if(linkEnabled)action {bulk.links(session,kind,chosen,removing);links=null}
            }){Text("Применить")}},dismissButton={SecondaryAction(enabled=!busy && !creatingGroupLink,onClick={links=null}){Text("Отмена")}})
    }
}

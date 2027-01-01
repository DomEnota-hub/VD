package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Explicit selection session; linking never opens the original for writing. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
internal fun DirectoryMaterialPicker(catalog:CatalogDatabase,kind:String,group:DirectoryRow,authorized:()->Boolean,onClose:()->Unit) {
    if(!authorized())return
    val session=remember{java.util.UUID.randomUUID().toString()}
    val scope=rememberCoroutineScope()
    val serial=kind=="COLLECTION" && group.kind=="SERIES"
    var term by remember{mutableStateOf("")}
    var searchOpen by remember{mutableStateOf(false)}
    var mediaKind by remember{mutableStateOf(if(serial)LibraryKind.VIDEO else LibraryKind.ALL)}
    var busy by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    var numbering by remember{mutableStateOf(false)}
    val query=remember(term,mediaKind){LibraryQuery(kind=mediaKind,text=term,visualOnly=kind!="TAG")}
    val paged=remember(catalog,query){Pager(PagingConfig(60,12,enablePlaceholders=false,maxSize=240)){
        catalog.mediaDao().libraryPages(query.build())
    }.flow}.collectAsLazyPagingItems()
    val totals by catalog.selectionDao().totals(session).collectAsState(SelectionTotals(0,0))
    val context=LocalContext.current
    val notices=LocalArcanumNotices.current
    val diagnostics=(context.applicationContext as? ArcanumApplication)?.diagnostics
    val photos=remember(catalog,context){PrivatePhotos(context,authorized)}
    DisposableEffect(photos){onDispose{photos.clearMemory()}}
    var selected by remember{mutableStateOf(emptySet<String>())}
    LaunchedEffect(paged,session){
        snapshotFlow{paged.itemSnapshotList.items.map{it.id}}.distinctUntilChanged().flatMapLatest{
            catalog.selectionDao().visible(session,it)
        }.collect{requireCatalogAccess(authorized);selected=it.toSet()}
    }
    fun action(block:suspend ()->Unit){
        if(busy || !authorized())return
        busy=true;scope.launch{
            try{requireCatalogAccess(authorized);diagnostics?.record(DiagnosticArea.UI,DiagnosticEvent.DIRECTORY_ACTION);block()}catch(c:CancellationException){throw c}catch(_:Exception){failed=true;diagnostics?.record(DiagnosticArea.UI,DiagnosticEvent.UI_ACTION_FAILED)}finally{busy=false}
        }
    }
    fun close(){action{catalog.selectionDao().clear(session);onClose()}}
    ProtectedFullscreenWindow(onDismissRequest=::close,fullEditor=true){
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
            BoxWithConstraints(Modifier.fillMaxSize().testTag("directory_material_picker").padding(horizontal=12.dp,vertical=6.dp)) {
            val compactHeader=if(maxHeight<400.dp)Modifier.heightIn(max=maxHeight*.44f).verticalScroll(rememberScrollState()) else Modifier
            Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick=::close,enabled=!busy){Icon(Icons.Outlined.Close,"Закрыть")}
                    Column(Modifier.weight(1f)){
                        Text("Добавить материалы",style=MaterialTheme.typography.titleMedium)
                    }
                    IconButton(onClick={searchOpen=!searchOpen},enabled=!busy){Icon(Icons.Outlined.Search,"Поиск")}
                    IconButton(enabled=!busy,onClick={action{BulkCatalog(catalog,authorized).selectAll(session,query)}}){Icon(Icons.Outlined.SelectAll,"Выбрать все по фильтру")}
                }
                Column(Modifier.fillMaxWidth().then(compactHeader),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceVariant) {
                        Row(Modifier.padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Icon(directoryIcon(kind),null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(18.dp))
                            Text(group.name,color=MaterialTheme.colorScheme.primary,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
                if(searchOpen || term.isNotBlank()) OutlinedTextField(term,{term=it.take(200)},singleLine=true,placeholder={Text("Поиск")},modifier=Modifier.fillMaxWidth(),enabled=!busy,trailingIcon={SearchClear(term,!busy){term=""}})
                if(!serial)Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    LibraryKind.entries.filter{kind=="TAG" || it!=LibraryKind.PDF}.forEach{option->
                        FilterChip(mediaKind==option,{mediaKind=option},{Text(when(option){LibraryKind.ALL->"Все";LibraryKind.IMAGE->"Фото";LibraryKind.VIDEO->"Видео";LibraryKind.PDF->"PDF"})},enabled=!busy)
                    }
                }
                if(failed)ErrorNotice("Не удалось выполнить операцию")
                }
                LazyVerticalGrid(GridCells.Adaptive(104.dp),Modifier.weight(1f).testTag("directory_material_grid"),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    items(paged.itemCount,key=paged.itemKey{it.id}){index->
                        paged[index]?.let{item->
                            val marked=item.id in selected
                            Card(Modifier.clickable(enabled=!busy){action{catalog.selectionDao().toggle(session,item.id,authorized)}},shape=androidx.compose.foundation.shape.RoundedCornerShape(14.dp),border=if(marked)androidx.compose.foundation.BorderStroke(2.dp,MaterialTheme.colorScheme.primary) else null){
                                Box(Modifier.fillMaxWidth().aspectRatio(1f)){
                                    PrivateMediaThumbnail(item,photos,ContentScale.Crop){}
                                    MaterialSelectionMark(marked,Modifier.align(Alignment.TopStart).padding(4.dp),enabled=!busy,onClick={action{catalog.selectionDao().toggle(session,item.id,authorized)}})
                                }
                            }
                        }
                    }
                }
                Row(Modifier.testTag("directory_material_footer"),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){Text("${totals.count} материалов");Text(android.text.format.Formatter.formatFileSize(LocalContext.current,totals.bytes),style=MaterialTheme.typography.bodySmall)}
                    PrimaryAction(enabled=!busy && totals.count>0,onClick={
                        if(serial)numbering=true else action{
                            val bulk=BulkCatalog(catalog,authorized)
                            if(kind=="CATEGORY")bulk.category(session,group.id) else bulk.links(session,kind,setOf(group.id),false)
                            catalog.selectionDao().clear(session);diagnostics?.record(DiagnosticArea.UI,DiagnosticEvent.DIRECTORY_APPLIED);notices?.show("Материалы добавлены");onClose()
                        }
                    }){Text(if(serial)"Далее" else "Добавить")}
                }
            }
        }
        }
        if(numbering)SeriesNumberingDialog(catalog,group.id,session,authorized,onClose={numbering=false},onApplied={numbering=false;close()})
    }
}

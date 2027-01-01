package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CatalogDirectoryScreen(catalog: CatalogDatabase,kind: String,authorized: () -> Boolean,
    modifier: Modifier=Modifier,onExport: ((List<String>)->Unit)?=null,onShare: ((List<String>)->Unit)?=null,onExportSelection: ((String,Boolean)->Unit)?=null,
    mainCollections: Boolean=false,searchRequest: Int=0,createRequest: Int=0,
    relationRequest:FileRelationTarget?=null,onRelationConsumed:()->Unit={}) {
    val compactLandscape=compactLandscapeViewport()
    val dao=catalog.relationsDao()
    var smartOpen by remember(kind){mutableStateOf(false)}
    var smartCreate by remember(kind){mutableStateOf(false)}
    if(kind=="COLLECTION" && smartOpen && relationRequest==null) {
        SmartCollectionsScreen(catalog,authorized,modifier,smartCreate,
            onClose={smartOpen=false;smartCreate=false},onExport=onExport,onShare=onShare,onExportSelection=onExportSelection)
        return
    }
    var term by rememberNavigationState("directory:$kind:term"){""}
    var offset by rememberNavigationState("directory:$kind:offset"){0}
    var rows by remember(kind) { mutableStateOf(emptyList<DirectoryRow>()) }
    var loadedKey by remember(kind){mutableStateOf<String?>(null)}
    var selected by rememberNavigationState<DirectoryRow?>("directory:$kind:selected"){null}
    var selectionValidated by remember(kind){mutableStateOf(selected==null)}
    var editor by remember(kind) { mutableStateOf<String?>(null) }
    var adding by remember(kind) {mutableStateOf<DirectoryRow?>(null)}
    var choosingCover by remember(kind) {mutableStateOf<DirectoryRow?>(null)}
    val context=androidx.compose.ui.platform.LocalContext.current
    val displayPrefs=remember(context){DirectoryDisplayPreferences(context)}
    var collectionGrid by remember(displayPrefs){mutableStateOf(displayPrefs.grid("COLLECTION"))}
    val sortPrefs=remember(context,kind){context.getSharedPreferences(if(kind=="PERSON")"people_sort" else "tag_sort",android.content.Context.MODE_PRIVATE)}
    var tagSort by remember(kind){mutableStateOf(sortPrefs.getString("key","NAME")?.takeIf{it in setOf("NAME","DATE","COUNT")} ?: "NAME")}
    var tagReverse by remember(kind){mutableStateOf(sortPrefs.getBoolean("reverse",false))}
    var sortMenu by remember(kind){mutableStateOf(false)}
    val photos=remember(catalog,context){PrivatePhotos(context,authorized)}
    DisposableEffect(photos){onDispose{photos.clearMemory()}}
    var createType by remember(kind) {mutableStateOf(false)}
    var initialSeries by remember(kind) {mutableStateOf(false)}
    var seasonNumber by rememberNavigationState<Int?>("directory:$kind:season"){null}
    var searchOpen by rememberNavigationState("directory:$kind:searchOpen"){!mainCollections || term.isNotBlank()}
    var handledSearch by remember(kind) {mutableIntStateOf(searchRequest)}
    var handledCreate by remember(kind) {mutableIntStateOf(createRequest)}
    LaunchedEffect(searchRequest,mainCollections) {
        if(mainCollections && handledSearch!=searchRequest) {handledSearch=searchRequest;searchOpen=!searchOpen}
    }
    LaunchedEffect(createRequest,mainCollections) {
        if(mainCollections && handledCreate!=createRequest) {handledCreate=createRequest;if(authorized())createType=true}
    }
    var merge by remember(kind) {mutableStateOf<DirectoryRow?>(null)}
    var deletion by remember(kind) { mutableStateOf<DirectoryRow?>(null) }
    var failure by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var unused by rememberNavigationState("directory:$kind:unused"){false}
    var peopleGrid by remember(displayPrefs){mutableStateOf(displayPrefs.grid("PERSON"))}
    val scope=rememberCoroutineScope()
    fun action(block: suspend ()->Unit) {
        if(!authorized()) return
        scope.launch { try { requireCatalogAccess(authorized);block() }
            catch(c: CancellationException) { throw c }
            catch(_: Exception) { failure=true } }
    }
    val viewportKey="$kind:$term:$offset:$unused:$tagSort:$tagReverse"
    LaunchedEffect(kind,term,offset,revision,unused,tagSort,tagReverse) {
        failure=false;loadedKey=null;rows=emptyList()
        try {
            requireCatalogAccess(authorized)
            val flow=when(kind) {
                "CATEGORY"->dao.categoryDirectory(catalogKey(term),200,offset)
                "TAG"->dao.tagDirectory(catalogKey(term),200,offset,unused,tagSort,tagReverse)
                "PERSON"->dao.people(catalogKey(term),200,offset,unused,tagSort,tagReverse)
                else->dao.collections(catalogKey(term),200,offset)
            }
            flow.collect { requireCatalogAccess(authorized);rows=it;loadedKey=viewportKey }
        } catch(c: CancellationException) {throw c} catch(_: Exception) {failure=true}
    }
    LaunchedEffect(kind){
        if(relationRequest!=null)return@LaunchedEffect
        val saved=selected
        if(saved!=null)try{
            requireCatalogAccess(authorized)
            val name=when(kind){
                "TAG"->dao.tag(saved.id)?.name
                "PERSON"->dao.person(saved.id)?.name
                "COLLECTION"->dao.collection(saved.id)?.name
                else->if(saved.id=="__uncategorized")saved.name else dao.category(saved.id)?.name
            }
            requireCatalogAccess(authorized)
            if(name==null){selected=null;seasonNumber=null}else selected=saved.copy(name=name)
        }catch(e:CancellationException){throw e}catch(_:Exception){selected=null;seasonNumber=null}
        selectionValidated=true
    }
    val navMemory=LocalNavigationMemory.current
    val navPrefix=LocalNavigationPrefix.current
    LaunchedEffect(relationRequest){
        val request=relationRequest ?: return@LaunchedEffect
        if(request.kind!=kind || !authorized())return@LaunchedEffect
        try{
            val row=resolveFileRelation(catalog,request,authorized)
            if(row!=null && authorized()){
                smartOpen=false;smartCreate=false;seasonNumber=null
                if(kind=="PERSON"){
                    navMemory?.state("$navPrefix/person:${row.id}:tab"){"MEDIA"}?.value="MEDIA"
                    navMemory?.state("$navPrefix/person:${row.id}:links"){"ALL"}?.value="ALL"
                    navMemory?.state<DirectoryRow?>("$navPrefix/person:${row.id}:collection"){null}?.value=null
                }
                selected=row;selectionValidated=true
            }else failure=true
        }catch(c:CancellationException){throw c}catch(_:Exception){failure=true}
        finally{onRelationConsumed()}
    }
    fun openGroup(row:DirectoryRow){if(authorized()){if(selected?.id!=row.id)seasonNumber=null;selected=row}}
    val group=selected?.takeIf{selectionValidated}?.let {current->rows.firstOrNull{it.id==current.id} ?: current}
    val tagScroll=rememberedScrollPosition(viewportKey,loadedKey==viewportKey && rows.isNotEmpty() && group==null)
    val directoryList=rememberedListPosition(viewportKey,loadedKey==viewportKey && rows.isNotEmpty() && group==null && kind!="TAG" && !(kind=="COLLECTION" && collectionGrid) && !(kind=="PERSON" && peopleGrid),rows.map{it.id})
    val directoryGrid=rememberedGridPosition(viewportKey,loadedKey==viewportKey && rows.isNotEmpty() && group==null && ((kind=="COLLECTION" && collectionGrid) || (kind=="PERSON" && peopleGrid)),rows.map{it.id})
    HideRootChrome(group!=null)
    val selecting=LocalRootChrome.current?.selecting==true
    if(group!=null) {
        BackHandler {selected=null}
        Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)) {
            if(!selecting) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick={selected=null}) {Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад")}
                if (kind == "PERSON" && compactLandscape) {
                    PersonPortrait(catalog, group.id, authorized, Modifier.size(32.dp), revision)
                    PersonSummary(catalog, group, authorized, Modifier.weight(1f).padding(start = 8.dp), compact = true)
                } else Column(Modifier.weight(1f)) {
                    Text(group.name,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                    if(kind!="PERSON" && group.id!="__uncategorized" && !(kind=="COLLECTION" && group.kind=="SERIES")) Text(pluralStringResource(R.plurals.material_count,group.count,group.count),
                        style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if(group.id!="__uncategorized") IconButton(onClick={if(authorized())adding=group}) {Icon(Icons.Outlined.Add,"Добавить материалы")}
                if(group.id!="__uncategorized") {
                    if(kind=="COLLECTION") {
                        var menu by remember(group.id){mutableStateOf(false)}
                        Box {
                            IconButton(onClick={if(authorized())menu=true}){Icon(Icons.Default.MoreVert,"Действия")}
                            ArcanumMenu(menu,{menu=false}) {
                                ArcanumMenuAction("Изменить",{menu=false;if(authorized())editor=group.id},{Icon(Icons.Outlined.Edit,null)})
                                ArcanumMenuAction("Обложка",{menu=false;if(authorized())choosingCover=group},{Icon(Icons.Outlined.Image,null)})
                                ArcanumMenuAction("Удалить запись",{menu=false;if(authorized())deletion=group},{Icon(Icons.Outlined.DeleteOutline,null,tint=MaterialTheme.colorScheme.error)})
                            }
                        }
                    } else IconButton(onClick={if(authorized())editor=group.id}) {Icon(Icons.Outlined.Edit,"Изменить")}
                }
            }
            if(!selecting && kind=="COLLECTION" && group.kind=="SERIES") SeriesSeasonHeader(catalog,group,authorized,seasonNumber,{seasonNumber=it})
            if(kind=="PERSON") key(group.id) {
                PersonDetails(catalog,group,authorized,Modifier.weight(1f),onExport,onShare,onExportSelection)
            } else LibraryBrowser(catalog,LibraryScope.ALL,authorized,Modifier.weight(1f),
                categoryId=if(kind=="CATEGORY" && group.id!="__uncategorized") group.id else null,
                tagId=if(kind=="TAG") group.id else null,
                collectionId=if(kind=="COLLECTION") group.id else null,
                withoutCategory=group.id=="__uncategorized",onExport=onExport,onShare=onShare,onExportSelection=onExportSelection,
                seriesContext=kind=="COLLECTION" && group.kind=="SERIES",seriesSeason=seasonNumber,
                compactAnnotationToggle=compactLandscape)
        }
    } else Column(modifier,verticalArrangement=Arrangement.spacedBy(if(compactLandscape) 2.dp else 6.dp)) {
        val searchControls: @Composable (Modifier)->Unit = { controls ->
        if(searchOpen || term.isNotBlank() || !mainCollections) Row(controls,verticalAlignment=Alignment.CenterVertically) {
            OutlinedTextField(term,{term=it.take(120);offset=0},singleLine=true,placeholder={Text("Поиск")},leadingIcon={Icon(Icons.Default.Search,null)},trailingIcon={SearchClear(term){term="";offset=0}},shape=RoundedCornerShape(13.dp),modifier=Modifier.weight(1f))
            if(!mainCollections) IconButton(onClick={if(authorized()){if(kind=="COLLECTION")createType=true else editor=""}}) {Icon(Icons.Default.Add,"Создать")}
            if(kind=="PERSON") IconButton(onClick={if(authorized()){peopleGrid=!peopleGrid;displayPrefs.setGrid("PERSON",peopleGrid)}}) {Icon(if(peopleGrid) Icons.Default.ViewList else Icons.Default.GridView,"Вид")}
        }
        }
        if(!compactLandscape || kind !in setOf("TAG","PERSON"))searchControls(Modifier.fillMaxWidth())
        if(kind=="COLLECTION") OutlinedButton(onClick={if(authorized()){smartCreate=false;smartOpen=true}},modifier=Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.AutoAwesome,null,Modifier.size(20.dp));Spacer(Modifier.width(8.dp));Text("Умные коллекции",Modifier.weight(1f));Icon(Icons.Outlined.ChevronRight,null)
        }
        if(kind=="COLLECTION")Row(verticalAlignment=Alignment.CenterVertically){
            Text("${rows.size} коллекций",style=MaterialTheme.typography.bodySmall,modifier=Modifier.weight(1f))
            IconButton(onClick={if(authorized()){collectionGrid=!collectionGrid;displayPrefs.setGrid("COLLECTION",collectionGrid)}}){Icon(if(collectionGrid)Icons.Default.ViewList else Icons.Default.GridView,"Вид")}
        }

        if(kind in setOf("TAG","PERSON")) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            if(compactLandscape)searchControls(Modifier.weight(1f))
            FilterChip(unused,{unused=!unused;offset=0;rows=emptyList()},{Text("Неиспользуемые")},
                leadingIcon={Icon(if(unused)Icons.Default.Check else Icons.Outlined.FilterList,null,Modifier.size(18.dp))},
                colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Color(0xFF39331F),
                    selectedLabelColor=MaterialTheme.colorScheme.primary,selectedLeadingIconColor=MaterialTheme.colorScheme.primary))
            if(kind=="TAG" || kind=="PERSON"){
                if(!compactLandscape)Spacer(Modifier.weight(1f))
                fun updateSort(value:String,reverse:Boolean){
                    if(!authorized())return
                    if(tagSort!=value || tagReverse!=reverse){tagSort=value;tagReverse=reverse;offset=0;rows=emptyList()}
                    sortPrefs.edit().putString("key",value).putBoolean("reverse",reverse).apply()
                }
                Box {
                    OutlinedButton(onClick={sortMenu=true},contentPadding=PaddingValues(horizontal=12.dp),
                        shape=RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.Sort,if(kind=="PERSON")"Сортировка людей" else "Сортировка тегов",tint=MaterialTheme.colorScheme.primary)
                        Icon(if(tagReverse)Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,null)
                    }
                    ArcanumMenu(sortMenu,{sortMenu=false}){
                        listOf("NAME" to "По алфавиту","DATE" to "По дате добавления","COUNT" to "По количеству файлов").forEach{(value,label)->
                            ArcanumMenuRow(label,tagSort==value,{updateSort(value,if(tagSort==value)tagReverse else false)},{Icon(Icons.Outlined.Sort,null)})
                        }
                        HorizontalDivider()
                        ArcanumMenuAction(when(tagSort){"DATE"->if(tagReverse)"Сначала старые" else "Сначала новые";"COUNT"->if(tagReverse)"Сначала меньше" else "Сначала больше";else->if(tagReverse)"Я → А" else "А → Я"},
                            {updateSort(tagSort,!tagReverse);sortMenu=false},{Icon(Icons.Default.SwapVert,null)})
                    }
                }
            }
        }
        if(kind=="CATEGORY") OutlinedButton(onClick={openGroup(DirectoryRow("__uncategorized","Без категории",0))}) {Text("Без категории")}
        if(failure) TextButton(onClick={revision++}) {Text("Не удалось загрузить. Повторить")}
        val visible=if(loadedKey==viewportKey)rows else emptyList()
        if(loadedKey==viewportKey && visible.isEmpty() && !failure) ArcanumEmptyState(
            title=if(term.isNotBlank()) "Ничего не найдено" else if(unused) {if(kind=="TAG")"Нет неиспользуемых тегов" else "Нет людей без материалов"} else when(kind) {
                "TAG" -> "Нет тегов"; "PERSON" -> "Нет людей"; "COLLECTION" -> "Нет коллекций"; else -> "Нет категорий"
            },
            description="",
            icon=directoryIcon(kind),
            actionLabel=if(term.isBlank() && !unused) when(kind) {
                "TAG" -> "Новый тег"; "PERSON" -> "Добавить человека"; "COLLECTION" -> "Новая коллекция"; else -> "Новая категория"
            } else null,
            onAction={if(authorized()){if(kind=="COLLECTION")createType=true else editor=""}})
        if(visible.isNotEmpty()) { if(kind=="TAG") Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(tagScroll)) {
            // The database page is capped at 200; wrapping never loads an unbounded directory.
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                visible.forEach {row->key(row.id) {
                    Card(onClick={if(authorized())openGroup(row)},shape=RoundedCornerShape(12.dp),
                        border=warningTagBorder(row.warning), modifier=Modifier.warningTagIdentity(row.id, row.warning)) {
                        Row(Modifier.widthIn(max=300.dp).padding(start=10.dp,top=4.dp,bottom=4.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Icon(directoryIcon(kind),null,tint=MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f,fill=false)) {
                                Text(row.name,maxLines=2,overflow=TextOverflow.Ellipsis)
                                Text(pluralStringResource(R.plurals.material_count,row.count,row.count),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            var menu by remember(row.id){mutableStateOf(false)}
                            Box {
                                IconButton(onClick={if(authorized())menu=true}){Icon(Icons.Default.MoreVert,"Действия")}
                                ArcanumMenu(menu,{menu=false}) {
                                    ArcanumMenuAction("Изменить",{menu=false;editor=row.id},{Icon(Icons.Outlined.Edit,null)})
                                    ArcanumMenuAction("Добавить материалы",{menu=false;adding=row},{Icon(Icons.Outlined.Add,null)})
                                    ArcanumMenuAction("Объединить с другой записью",{menu=false;merge=row},{Icon(Icons.Outlined.MergeType,null)})
                                    ArcanumMenuAction("Удалить запись",{menu=false;deletion=row},{Icon(Icons.Outlined.DeleteOutline,null,tint=MaterialTheme.colorScheme.error)})
                                }
                            }
                        }
                    }
                }}
            }
        } else if(kind=="COLLECTION" && collectionGrid) LazyVerticalGrid(if(compactLandscape)GridCells.Adaptive(144.dp) else GridCells.Fixed(2),Modifier.weight(1f),state=directoryGrid,
            horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(visible,key={it.id}) {row ->
                Card(onClick={if(authorized())openGroup(row)},shape=RoundedCornerShape(14.dp)) {
                    Column {
                        Box(Modifier.fillMaxWidth().aspectRatio(.75f),contentAlignment=Alignment.Center) {
                            CollectionCover(catalog,row,photos,authorized)
                            var menu by remember(row.id){mutableStateOf(false)}
                            Box(Modifier.align(Alignment.TopEnd)) {
                                IconButton(onClick={menu=true}){
                                    Surface(shape=androidx.compose.foundation.shape.CircleShape,color=androidx.compose.ui.graphics.Color.Black.copy(alpha=.6f)){
                                        Icon(Icons.Default.MoreVert,"Действия",Modifier.padding(4.dp),tint=androidx.compose.ui.graphics.Color.White)
                                    }
                                }
                                ArcanumMenu(menu,{menu=false}){
                                    ArcanumMenuAction("Изменить",{menu=false;editor=row.id},{Icon(Icons.Outlined.Edit,null)})
                                    ArcanumMenuAction("Обложка",{menu=false;choosingCover=row},{Icon(Icons.Outlined.Image,null)})
                                    ArcanumMenuAction("В начало",{menu=false;action{dao.moveToFirst(kind,row.id,authorized)}},{Icon(Icons.Outlined.VerticalAlignTop,null)})
                                    ArcanumMenuAction("Удалить запись",{menu=false;deletion=row},{Icon(Icons.Outlined.DeleteOutline,null,tint=MaterialTheme.colorScheme.error)})
                                }
                            }
                        }
                        Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                            Text(row.name,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Text(pluralStringResource(R.plurals.material_count,row.count,row.count),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        } else if(kind=="PERSON" && peopleGrid) LazyVerticalGrid(GridCells.Adaptive(144.dp),Modifier.weight(1f),state=directoryGrid,
            horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            items(visible,key={it.id}) {row ->
                Card(onClick={if(authorized()) openGroup(row)}) {
                    Box(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=if(compactLandscape)6.dp else 14.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                            PersonPortrait(catalog,row.id,authorized,Modifier.size(if(compactLandscape)64.dp else 88.dp),revision)
                            Spacer(Modifier.height(6.dp))
                            Text(row.name,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(pluralStringResource(R.plurals.material_count,row.count,row.count),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        var menu by remember(row.id){mutableStateOf(false)}
                        Box(Modifier.align(Alignment.TopEnd)) {
                            IconButton(onClick={menu=true},modifier=Modifier.size(40.dp)){Icon(Icons.Default.MoreVert,"Действия")}
                            ArcanumMenu(menu,{menu=false}) {
                                ArcanumMenuAction("Изменить",{menu=false;editor=row.id},{Icon(Icons.Outlined.Edit,null)})
                                ArcanumMenuAction("Добавить материалы",{menu=false;adding=row},{Icon(Icons.Outlined.Add,null)})
                                ArcanumMenuAction("Объединить с другой записью",{menu=false;merge=row},{Icon(Icons.Outlined.MergeType,null)})
                                ArcanumMenuAction("Удалить запись",{menu=false;deletion=row},{Icon(Icons.Outlined.DeleteOutline,null,tint=MaterialTheme.colorScheme.error)})
                            }
                        }
                    }
                }
            }
        } else LazyColumn(Modifier.weight(1f),state=directoryList,verticalArrangement=Arrangement.spacedBy(4.dp)) {
            items(visible,key={it.id}) {row ->
                Card(onClick={if(authorized()) openGroup(row)},shape=RoundedCornerShape(12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(kind=="PERSON")PersonPortrait(catalog,row.id,authorized,Modifier.size(52.dp),revision)
                        else if(kind=="COLLECTION")Box(Modifier.size(48.dp),contentAlignment=Alignment.Center){CollectionCover(catalog,row,photos,authorized)}
                        else Icon(directoryIcon(kind),null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f).padding(start=8.dp)) {
                            Text(row.name);Text(pluralStringResource(R.plurals.material_count,row.count,row.count),style=MaterialTheme.typography.bodySmall)
                        }
                        var menu by remember(row.id) {mutableStateOf(false)}
                        Box {
                            IconButton(onClick={menu=true}) {Icon(Icons.Default.MoreVert,"Действия")}
                            ArcanumMenu(menu,{menu=false}) {
                                ArcanumMenuAction("Изменить",{menu=false;editor=row.id},{Icon(Icons.Outlined.Edit,null)})
                                if(kind=="COLLECTION")ArcanumMenuAction("Обложка",{menu=false;choosingCover=row},{Icon(Icons.Outlined.Image,null)})
                                if(kind in setOf("CATEGORY","COLLECTION")) ArcanumMenuAction("Переместить в начало",{menu=false;action {dao.moveToFirst(kind,row.id,authorized)}},{Icon(Icons.Outlined.VerticalAlignTop,null)})
                                if(kind in setOf("TAG","PERSON"))ArcanumMenuAction("Объединить с другой записью",{menu=false;merge=row},{Icon(Icons.Outlined.MergeType,null)})
                                ArcanumMenuAction("Удалить запись",{menu=false;deletion=row},{Icon(Icons.Outlined.DeleteOutline,null,tint=MaterialTheme.colorScheme.error)})
                            }
                        }
                    }
                }
            }
        }
        }
        if(loadedKey==viewportKey && (offset>0 || rows.size==200)) Row {
            CatalogAction(Icons.Outlined.ChevronLeft,"Предыдущие",enabled=offset>0){offset=(offset-200).coerceAtLeast(0)}
            CatalogAction(Icons.Outlined.ChevronRight,"Следующие",enabled=rows.size==200){offset+=200}
        }
    }
    choosingCover?.let {row->CollectionCoverPicker(catalog,row,photos,authorized,onClose={choosingCover=null})}
    adding?.let {row->DirectoryMaterialPicker(catalog,kind,row,authorized,onClose={adding=null;revision++})}
    if(createType)ArcanumAlertDialog(onDismissRequest={createType=false},title={Text("Новая коллекция")},text={Column {
        listOf(false to "Обычная коллекция",true to "Цикл").forEach {(serial,label)->
            TextButton(onClick={initialSeries=serial;createType=false;editor=""},modifier=Modifier.fillMaxWidth()) {
                Icon(if(serial)Icons.Outlined.VideoLibrary else Icons.Outlined.Collections,null);Spacer(Modifier.width(10.dp));Text(label)
            }
        }
        TextButton(onClick={createType=false;smartCreate=true;smartOpen=true},modifier=Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.AutoAwesome,null);Spacer(Modifier.width(10.dp));Text("Умная коллекция")
        }
    }},confirmButton={SecondaryAction(onClick={createType=false}){Text("Отмена")}})
    merge?.let {row->DirectoryMerge(catalog,kind,row,authorized,onClose={merge=null},onMerged={merge=null;selected=null;revision++})}
    editor?.let { id -> DirectoryEditor(catalog,kind,id,authorized,onClose={editor=null},onSaved={savedName->selected=selected?.let{if(it.id==id)it.copy(name=savedName)else it};editor=null;revision++},initialSeries=initialSeries) }
    deletion?.let {row -> ArcanumAlertDialog(destructive=true,onDismissRequest={deletion=null},title={Text("Удалить «${row.name}»?")},
        text={Text("Файлы не удаляются. Убираются запись и её связи; дочерние подборки сохранятся отдельно.")},
        confirmButton={PrimaryAction(destructive=true,onClick={action {dao.deleteDirectory(kind,row.id,authorized);deletion=null}}) {Text("Удалить запись")}},
        dismissButton={SecondaryAction(onClick={deletion=null}) {Text("Отмена")}}) }
}

@Composable
private fun DirectoryEditor(catalog: CatalogDatabase,kind: String,id: String,authorized: ()->Boolean,
    onClose: ()->Unit,onSaved: (String)->Unit,initialSeries:Boolean=false) {
    val dao=catalog.relationsDao();val scope=rememberCoroutineScope()
    val notices=LocalArcanumNotices.current
    val actualId=remember(id) {id.ifEmpty {UUID.randomUUID().toString()}}
    var name by remember {mutableStateOf("")};var description by remember {mutableStateOf("")}
    var aliases by remember {mutableStateOf("")};var originalAliases by remember {mutableStateOf(emptySet<String>())}
    var series by remember {mutableStateOf(initialSeries)};var parent by remember {mutableStateOf<String?>(null)}
    var cycleLayout by remember {mutableStateOf("SEASONS")}
    var cast by remember {mutableStateOf(emptySet<String>())};var oldCast by remember {mutableStateOf(emptySet<String>())}
    var parents by remember {mutableStateOf(emptyList<DirectoryRow>())}
    var parentTerm by remember {mutableStateOf("")};var parentLabel by remember {mutableStateOf("")}
    var icon by remember {mutableStateOf("Folder")}
    var warningTag by remember(actualId) { mutableStateOf(false) }
    var portrait by remember {mutableStateOf<String?>(null)};var choosePortrait by remember {mutableStateOf(false)}
    var ready by remember {mutableStateOf(id.isEmpty())};var saving by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf<String?>(null)};var dirty by remember {mutableStateOf(false)}
    var discard by remember {mutableStateOf(false)}
    var closing by remember {mutableStateOf(false)}
    val sameNames by remember(dao,kind,name,actualId) {
        if(kind=="PERSON" && name.isNotBlank())dao.matchingPersonNames(catalogKey(name),actualId)
        else kotlinx.coroutines.flow.flowOf(0)
    }.collectAsState(0)
    fun close() {if(!saving && !closing) {if(dirty) discard=true else {closing=true;onClose()}}}
    LaunchedEffect(id,kind) {
        try {
            requireCatalogAccess(authorized)
            if(id.isNotEmpty()) when(kind) {
                "CATEGORY"->requireNotNull(dao.category(id)).let {name=it.name;icon=it.icon}
                "TAG" -> {
                    val current = requireNotNull(dao.tag(id))
                    name = current.name
                    warningTag = current.warning
                    originalAliases = dao.tagAliases(id).map { it.name }.toSet()
                    aliases = originalAliases.joinToString("\n")
                }
                "PERSON"->requireNotNull(dao.person(id)).let {name=it.name;description=it.description;portrait=it.portraitStorageName;originalAliases=dao.personAliases(id).map {a->a.name}.toSet();aliases=originalAliases.joinToString("\n")}
                else->requireNotNull(dao.collection(id)).let {name=it.name;description=it.description;series=it.kind=="SERIES";cycleLayout=it.cycleLayout;parent=it.parentId;parentLabel=it.parentId?.let {key->dao.collection(key)?.name}.orEmpty();oldCast=dao.collectionPeople(id).toSet();cast=oldCast}
            }
            ready=true
        } catch(c: CancellationException) {throw c} catch(_: Exception) {error="Не удалось прочитать запись"}
    }
    if(kind=="COLLECTION") LaunchedEffect(dao,parentTerm) {dao.collections(catalogKey(parentTerm),200,0).collect {if(authorized()) parents=it.filter {r->r.id!=actualId && r.kind=="PLAIN"}}}
    if(!closing && !discard && !choosePortrait)AssignmentDialog(onDismissRequest=::close,compact=kind in setOf("TAG","PERSON","CATEGORY"),title={Text(if(id.isEmpty()) when(kind) {
        "TAG" -> "Новый тег"; "PERSON" -> "Новый человек"; "COLLECTION" -> "Новая коллекция"; else -> "Новая категория"
    } else when(kind) {
        "TAG" -> "Изменить тег"; "PERSON" -> "Изменить сведения"; "COLLECTION" -> "Изменить коллекцию"; else -> "Изменить категорию"
    })},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name,{name=it.take(120);dirty=true},label={Text(if(kind=="PERSON")"Имя" else "Название")},enabled=ready && !saving,singleLine=true)
            if(kind in setOf("PERSON","COLLECTION")) OutlinedTextField(description,{description=it.take(if(kind=="PERSON")16000 else 8000);dirty=true},label={Text("Описание")},minLines=2,maxLines=5,enabled=!saving)
            if(kind=="PERSON") OutlinedTextField(aliases,{aliases=it.take(maxOf(32000,aliases.length));dirty=true},label={Text("Псевдонимы")},minLines=2,maxLines=5,enabled=!saving)
            if(kind=="PERSON")Row {
                OutlinedButton(enabled=!saving,onClick={choosePortrait=true}) {Text(if(portrait==null)"Выбрать фото" else "Изменить фото")}
                if(portrait!=null)CatalogAction(Icons.Outlined.DeleteOutline,"Убрать фото",enabled=!saving){portrait=null;dirty=true}
            }
            if(kind=="PERSON" && sameNames>0)ErrorNotice("Совпадений имени: $sameNames")
            if (kind == "TAG") {
                SettingsChoiceRow("Тип тега", if (warningTag) "WARNING" else "NORMAL",
                    listOf("NORMAL" to "Обычный", "WARNING" to "Красный"), ready && !saving) {
                    warningTag = it == "WARNING"
                    dirty = true
                }
            }
            if(kind=="CATEGORY") Row {listOf("Folder","Movie","Image","Book").forEach {value ->
                FilterChip(icon==value,{icon=value;dirty=true},{Icon(when(value) {"Movie"->Icons.Default.Movie;"Image"->Icons.Default.Image;"Book"->Icons.Default.MenuBook;else->Icons.Default.Folder},null)})
            }}
            if(kind=="COLLECTION") {
                Row(verticalAlignment=Alignment.CenterVertically) {ArcanumSwitch(series,{series=it;if(it)parent=null;dirty=true},enabled=!saving && (oldCast.isEmpty() || !series));Text("Цикл")}
                if(series) {
                    if(id.isEmpty())SettingsChoiceRow("Структура",cycleLayout,listOf("SEASONS" to "По сезонам",
                        "SEQUENCE" to "Последовательный список"),!saving){cycleLayout=it;dirty=true}
                    else Text(if(cycleLayout=="SEQUENCE")"Последовательный список" else "По сезонам",
                        style=MaterialTheme.typography.bodySmall)
                    MaterialLinkChoices(catalog,"PERSON",cast,authorized,ready && !saving) {cast=it;dirty=true}
                    if(oldCast.isNotEmpty())Text("У цикла есть связанные люди",style=MaterialTheme.typography.bodySmall)
                }
                if(!series) {
                    var menu by remember {mutableStateOf(false)}
                    Box {OutlinedButton(onClick={menu=true}) {Text(parentLabel.ifBlank {"Без родительской подборки"})}
                        ArcanumMenu(menu,{menu=false}) {
                            ArcanumMenuRow("Без родителя",parent==null,{parent=null;parentLabel="";menu=false;dirty=true},{Icon(Icons.Outlined.FolderOff,null)})
                            parents.forEach {row ->ArcanumMenuRow(row.name,parent==row.id,{parent=row.id;parentLabel=row.name;menu=false;dirty=true},{Icon(Icons.Outlined.Folder,null)})}
                        }
                    }
                    OutlinedTextField(parentTerm,{parentTerm=it.take(120)},label={Text("Поиск родительской подборки")},singleLine=true,trailingIcon={SearchClear(parentTerm){parentTerm=""}})
                }
            }
            error?.let {ErrorNotice(it)}
        }},
        confirmButton={PrimaryAction(enabled=ready && !saving && name.isNotBlank(),onClick={
            saving=true
            scope.launch {try {
                requireCatalogAccess(authorized)
                val names=aliases.lineSequence().map(::catalogName).filter {it.isNotEmpty()}.distinct().toList()
                val removed=originalAliases.filter {old->names.none {catalogKey(it)==catalogKey(old)}}
                when(kind) {
                    "CATEGORY"->dao.saveCategory((dao.category(actualId) ?: CategoryEntity(actualId,name)).copy(name=name,icon=icon),authorized)
                    "TAG"->dao.saveTag(actualId,name,names,removed,warningTag,authorized)
                    "PERSON"->dao.savePerson((dao.person(actualId) ?: PersonEntity(actualId,name,catalogKey(name))).copy(name=name,description=description,portraitStorageName=portrait),names,removed,authorized)
                    else->catalog.withTransaction {
                        requireCatalogAccess(authorized)
                        check(dao.collectionPeople(actualId).toSet()==oldCast) {"COLLECTION_PEOPLE_CHANGED"}
                        dao.saveCollection((dao.collection(actualId) ?: CollectionEntity(actualId,name)).copy(name=name,description=description,kind=if(series) "SERIES" else "PLAIN",parentId=parent,
                            cycleLayout=if(series)cycleLayout else "SEASONS"),authorized)
                        if(series)dao.changeCollectionPeople(actualId,cast-oldCast,oldCast-cast,authorized)
                        else check(oldCast.isEmpty()) {"SERIES_PEOPLE_MUST_BE_REMOVED_FIRST"}
                        requireCatalogAccess(authorized)
                    }
                }
                requireCatalogAccess(authorized);notices?.show("Сохранено");onSaved(catalogName(name))
            } catch(c: CancellationException) {throw c} catch(_: Exception) {error="Не удалось сохранить: проверьте имя, совпадения и вложенность."} finally {saving=false}}
        }) {Text("Сохранить")}},dismissButton={SecondaryAction(enabled=!saving,onClick=::close) {Text("Отмена")}})
    if(choosePortrait)PortraitPicker(catalog,authorized,onClose={choosePortrait=false},onChoose={portrait=it;dirty=true;choosePortrait=false})
    if(discard && !closing)DiscardChangesDialog(onDiscard={closing=true;onClose()},onContinue={if(!closing)discard=false})
}

@Composable
private fun CollectionCover(catalog:CatalogDatabase,row:DirectoryRow,photos:PrivatePhotos,authorized:()->Boolean) {
    if(!authorized())return
    val cover by remember(catalog,row.id){catalog.relationsDao().collectionCover(row.id)}.collectAsState(null)
    val media=cover
    if(media!=null)PrivateMediaThumbnail(media,photos,androidx.compose.ui.layout.ContentScale.Crop){}
    else Icon(if(row.kind=="SERIES")Icons.Outlined.VideoLibrary else Icons.Outlined.Collections,null,
        Modifier.size(36.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CollectionCoverPicker(catalog:CatalogDatabase,row:DirectoryRow,photos:PrivatePhotos,
    authorized:()->Boolean,onClose:()->Unit) {
    if(!authorized())return
    val scope=rememberCoroutineScope()
    var term by remember {mutableStateOf("")}
    var offset by remember {mutableIntStateOf(0)}
    var rows by remember {mutableStateOf(emptyList<MediaEntity>())}
    var busy by remember {mutableStateOf(false)}
    var failed by remember {mutableStateOf(false)}
    LaunchedEffect(row.id,term,offset) {
        try {
            requireCatalogAccess(authorized)
            rows=catalog.mediaDao().libraryRows(LibraryQuery(collectionId=row.id,text=term,
                kind=if(row.kind=="SERIES")LibraryKind.VIDEO else LibraryKind.ALL,visualOnly=true).page(60,offset))
            requireCatalogAccess(authorized)
        }catch(c:CancellationException){throw c}catch(_:Exception){failed=true}
    }
    fun choose(id:String?) {
        if(busy || !authorized())return
        busy=true
        scope.launch {
            try {catalog.relationsDao().setCollectionCover(row.id,id,authorized);onClose()}
            catch(c:CancellationException){throw c}catch(_:Exception){failed=true}finally{busy=false}
        }
    }
    ArcanumAlertDialog(onDismissRequest={if(!busy)onClose()},title={Text("Обложка")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedTextField(term,{term=it.take(120);offset=0},placeholder={Text("Поиск")},singleLine=true,trailingIcon={SearchClear(term){term="";offset=0}})
        LazyVerticalGrid(GridCells.Fixed(3),Modifier.fillMaxWidth().heightIn(max=300.dp),
            horizontalArrangement=Arrangement.spacedBy(4.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            items(rows,key={it.id}){media->Card(onClick={choose(media.id)},enabled=!busy){
                Box(Modifier.fillMaxWidth().aspectRatio(1f)){PrivateMediaThumbnail(media,photos,androidx.compose.ui.layout.ContentScale.Crop){}}
            }}
        }
        if(rows.isEmpty() && !failed)Text("Нет материалов")
        if(offset>0 || rows.size==60)Row{
            CatalogAction(Icons.Outlined.ChevronLeft,"Назад",enabled=offset>0 && !busy){offset=(offset-60).coerceAtLeast(0)}
            CatalogAction(Icons.Outlined.ChevronRight,"Далее",enabled=rows.size==60 && !busy){offset+=60}
        }
        if(failed)ErrorNotice("Не удалось выбрать обложку")
    }},confirmButton={PrimaryAction(enabled=!busy,onClick={choose(null)}){Text("Автоматически")}},
        dismissButton={SecondaryAction(enabled=!busy,onClick=onClose){Text("Отмена")}})
}

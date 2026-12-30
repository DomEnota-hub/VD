package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private data class LinkScanKey(val kind:String,val collection:String?,val original:Boolean,val revision:Int)
private data class LinkScan(val key:LinkScanKey,val rules:List<MaterialLinkRuleEntity>,val rows:List<MaterialLinkResult>,val counts:Map<String,Int>)
private fun MaterialLinkState.label()=when(this){
    MaterialLinkState.MATCHED->"Совпадение"
    MaterialLinkState.NO_MATCH->"Нет совпадения"
    MaterialLinkState.CONFLICT->"Конфликт правил"
    MaterialLinkState.INVALID->"Неверный шаблон"
    MaterialLinkState.EXISTING->"Уже есть ссылка"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BulkMaterialLinksScreen(catalog:CatalogDatabase,authorized:()->Boolean,modifier:Modifier=Modifier,onClose:()->Unit){
    if(!authorized())return
    val dao=catalog.materialLinks()
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    val draftStore=remember(context){BulkLinkDraftStore(context)}
    val restored=remember(draftStore){draftStore.load()}
    val photos=remember(catalog){PrivatePhotos(context,authorized)}
    DisposableEffect(photos){onDispose{photos.clearMemory()}}
    var kind by remember{mutableStateOf(restored?.kind ?: "VIDEO")}
    var collection by remember{mutableStateOf(restored?.let{session->session.collectionId?.let{DirectoryRow(it,session.collectionName,0)}})}
    var original by remember{mutableStateOf(restored?.original ?: true)}
    var revision by remember{mutableIntStateOf(0)}
    var tab by remember{mutableIntStateOf(0)}
    var snapshot by remember{mutableStateOf<LinkScan?>(null)}
    var scanError by remember{mutableStateOf<String?>(null)}
    var actionError by remember{mutableStateOf<String?>(null)}
    var notice by remember{mutableStateOf<String?>(null)}
    var busy by remember{mutableStateOf(false)}
    var chooseCollection by remember{mutableStateOf(false)}
    var editor by remember{mutableStateOf(restored?.rule)}
    var viewing by remember{mutableStateOf<MediaEntity?>(null)}
    var deleting by remember{mutableStateOf<MaterialLinkRuleEntity?>(null)}
    var manual by remember{mutableStateOf<MaterialLinkResult?>(null)}
    var confirm by remember{mutableStateOf<String?>(null)}
    var excluded by remember{mutableStateOf(emptySet<String>())}
    var term by remember{mutableStateOf("")}
    var existingOnly by remember{mutableStateOf(false)}
    var replaceUrls by remember { mutableStateOf(false) }
    val undoCount by remember(dao){dao.undoCount()}.collectAsState(0)
    val scanKey=LinkScanKey(kind,collection?.id,original,revision)
    val current=snapshot?.takeIf{it.key==scanKey}
    val rules=current?.rules.orEmpty()
    val results=current?.rows.orEmpty()
    val matched=remember(current){results.filter{it.state==MaterialLinkState.MATCHED}}
    val unresolved=remember(current){results.filter{it.state!=MaterialLinkState.MATCHED && it.state!=MaterialLinkState.EXISTING}}
    val existing=remember(current){results.filter{it.state==MaterialLinkState.EXISTING}}
    val chosen=remember(matched,excluded){matched.filter{it.candidate.id !in excluded}}
    val proposals=remember(chosen){chosen.map{MaterialLinkProposal(it.candidate,requireNotNull(it.url))}}

    LaunchedEffect(scanKey){
        snapshot=null;scanError=null;excluded=emptySet()
        try{
            requireCatalogAccess(authorized)
            val rows=dao.candidates(scanKey.kind,scanKey.collection,authorized)
            val saved=dao.rules()
            val calculated=withContext(Dispatchers.Default){
                val values=rows.map{row->currentCoroutineContext().ensureActive();evaluateMaterialLink(row,saved,scanKey.original)}
                val counts=saved.associate{rule->rule.id to values.count{it.state!=MaterialLinkState.EXISTING && rule.accepts(it.candidate.id,it.identifier)}}
                LinkScan(scanKey,saved,values,counts)
            }
            requireCatalogAccess(authorized);snapshot=calculated
        }catch(c:CancellationException){throw c}catch(e:Exception){
            scanError=if(e.message=="LINK_SCOPE_TOO_LARGE")"Более 10 000 материалов. Выберите коллекцию или тип."
                else "Не удалось проверить материалы"
        }
    }
    fun reload(){revision++;excluded=emptySet()}
    fun action(block:suspend ()->Unit){
        if(busy || !authorized())return
        busy=true;actionError=null;notice=null
        scope.launch{
            try{requireCatalogAccess(authorized);block();requireCatalogAccess(authorized)}
            catch(c:CancellationException){throw c}
            catch(e:Exception){
                actionError=if(e.message=="LINK_PREVIEW_STALE")"Материалы или правила изменились. Проверьте результат ещё раз."
                    else "Не удалось сохранить изменения"
                confirm=null
                if(e.message=="LINK_PREVIEW_STALE")manual=null
                reload()
            }finally{busy=false}
        }
    }
    fun writeDraft(next:MaterialLinkRuleEntity):Boolean{
        if(!authorized())return false
        return try{
            draftStore.save(BulkLinkDraftSession(next,kind,collection?.id,collection?.name.orEmpty(),original))
            editor=next;true
        }catch(_:Exception){actionError="Не удалось сохранить черновик";false}
    }
    fun openEditor(rule:MaterialLinkRuleEntity){writeDraft(rule.forSimpleEditor())}
    fun close(){if(!busy){if(tab!=0){tab=0;term=""}else onClose()}}
    BackHandler{close()}
    if (replaceUrls) ReplaceMaterialUrlsDialog(
        dao, kind, collection?.id, collection?.name, authorized,
        onChanged = ::reload, onClose = { replaceUrls = false },
    )
    viewing?.let{item->
        LinkMaterialPreview(item,catalog,photos,authorized){viewing=null}
        return
    }
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick=::close,enabled=!busy){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад")}
            Text("Присвоение ссылок",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
            if(undoCount>0)IconButton(onClick={confirm="UNDO"},enabled=!busy){Icon(Icons.Outlined.Undo,"Отменить последнее присвоение")}
            IconButton(onClick = { replaceUrls = true }, enabled = !busy) {
                Icon(Icons.Outlined.Edit, "Заменить часть назначенных ссылок")
            }
            IconButton(onClick={reload()},enabled=!busy){Icon(Icons.Outlined.Refresh,"Обновить")}
        }
        Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
            Column(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=4.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    listOf("ALL" to "Все","VIDEO" to "Видео","IMAGE" to "Фото","PDF" to "PDF").forEach{(value,label)->
                        FilterChip(kind==value,{kind=value},{Text(label)},enabled=!busy)
                    }
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    TextButton(onClick={chooseCollection=true},enabled=!busy,modifier=Modifier.weight(1f)){
                        Icon(Icons.Outlined.CollectionsBookmark,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp))
                        Text(collection?.name ?: "Вся библиотека",Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                        Icon(Icons.Outlined.ExpandMore,null,Modifier.size(18.dp))
                    }
                    if(collection!=null)CatalogAction(Icons.Outlined.Close,"Вся библиотека",enabled=!busy){collection=null}
                    CatalogCountBadge(current?.rows?.size)
                }
                HorizontalDivider()
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text("Имя файла",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                    FilterChip(original,{original=true},{Text("Исходное")},enabled=!busy)
                    Spacer(Modifier.width(4.dp))
                    FilterChip(!original,{original=false},{Text("Текущее")},enabled=!busy)
                }
            }
        }
        TabRow(selectedTabIndex=tab,containerColor=MaterialTheme.colorScheme.background){
            listOf("Правила","Результат","Вручную").forEachIndexed{i,label->
                Tab(selected=tab==i,onClick={if(!busy){tab=i;term="";existingOnly=false}},enabled=!busy,text={Text(label,maxLines=1)})
            }
        }
        if(busy || (current==null && scanError==null))LinearProgressIndicator(Modifier.fillMaxWidth())
        scanError?.let{ErrorNotice(it)}
        actionError?.let{ErrorNotice(it)}
        notice?.let{Text(it,color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.bodySmall)}
        if(tab==0){
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
                items(rules,key={it.id}){rule->
                    Card(onClick={if(!busy)openEditor(rule)}){
                        Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            LinkTile(Icons.Outlined.Language)
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                Text(rule.name,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                                Text(rule.forSimpleEditor().template,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Совпадений: "+(current?.counts?.get(rule.id) ?: 0),color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelMedium)
                            }
                            IconButton(enabled=!busy,onClick={deleting=rule}){Icon(Icons.Outlined.DeleteOutline,"Удалить правило")}
                        }
                    }
                }
                if(rules.isEmpty() && current!=null)item{
                    Text("Нет правил",Modifier.padding(12.dp),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item{
                    OutlinedButton(enabled=!busy && current!=null && rules.size<64,onClick={
                        openEditor(newMaterialLinkRule(UUID.randomUUID().toString()).copy(name=if(rules.isEmpty())"Основной сайт" else "Правило"))
                    },modifier=Modifier.fillMaxWidth()){
                        Icon(Icons.Outlined.Add,null);Spacer(Modifier.width(8.dp));Text("Добавить правило")
                    }
                }
            }
            PrimaryAction(enabled=!busy && current!=null,onClick={tab=1;term="";existingOnly=false},modifier=Modifier.fillMaxWidth()){
                Text("Проверить совпадения")
            }
        }else{
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                LinkStat("Совпали",matched.size,MaterialTheme.colorScheme.primary,Modifier.weight(1f))
                LinkStat("Исключения",unresolved.size,MaterialTheme.colorScheme.onSurfaceVariant,Modifier.weight(1f))
                LinkStat("Уже есть",existing.size,MaterialTheme.colorScheme.onSurfaceVariant,Modifier.weight(1f))
            }
            OutlinedTextField(term,{term=it.take(250)},singleLine=true,enabled=!busy,
                placeholder={Text("Поиск по имени")},leadingIcon={Icon(Icons.Outlined.Search,null)},trailingIcon={SearchClear(term){term=""}},modifier=Modifier.fillMaxWidth())
            if(tab==1)Row(verticalAlignment=Alignment.CenterVertically){
                FilterChip(!existingOnly,{existingOnly=false},{Text("Совпавшие")},enabled=!busy)
                Spacer(Modifier.width(4.dp))
                FilterChip(existingOnly,{existingOnly=true},{Text("Со ссылкой")},enabled=!busy)
                Spacer(Modifier.weight(1f))
                if(!existingOnly){
                    CatalogAction(Icons.Outlined.SelectAll,"Выбрать все",enabled=!busy && matched.isNotEmpty()){excluded=emptySet()}
                    CatalogAction(Icons.Outlined.Deselect,"Снять выбор",enabled=!busy && matched.isNotEmpty()){excluded=matched.map{it.candidate.id}.toSet()}
                }
            }
            val group=if(tab==2)unresolved else if(existingOnly)existing else matched
            val visible=remember(group,term){group.filter{term.isBlank() || it.candidate.title.contains(term,true) || it.candidate.originalName.contains(term,true)}}
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
                items(visible,key={it.candidate.id}){row->
                    Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
                        Row(Modifier.fillMaxWidth().then(if(tab==2)Modifier.clickable(enabled=!busy){manual=row} else Modifier).padding(10.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            LinkMaterialThumb(row.candidate,catalog,photos,authorized,enabled=!busy,onOpen={viewing=it})
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                Text(row.candidate.title,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall)
                                if(row.candidate.originalName!=row.candidate.title)Text(row.candidate.originalName,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
                                val address=row.url
                                if(address!=null)Text(address,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
                                else{
                                    Text(row.state.label(),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
                                    if(row.ruleNames.isNotEmpty())Text(row.ruleNames.joinToString(" · "),maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall)
                                }
                            }
                            if(tab==2)CatalogAction(Icons.Outlined.Edit,"Указать ссылку",enabled=!busy){manual=row}
                            else if(!existingOnly)Checkbox(row.candidate.id !in excluded,{checked->
                                excluded=if(checked)excluded-row.candidate.id else excluded+row.candidate.id
                            },enabled=!busy)
                            else Icon(Icons.Outlined.CheckCircle,null,tint=MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if(visible.isEmpty() && current!=null)item{
                    Text(if(term.isNotBlank())"Ничего не найдено" else if(tab==2)"Нет исключений" else "Нет материалов",Modifier.padding(12.dp),style=MaterialTheme.typography.bodySmall)
                }
            }
            if(tab==1){
                OutlinedButton(onClick={tab=2;term=""},enabled=!busy && current!=null,modifier=Modifier.fillMaxWidth()){
                    Icon(Icons.Outlined.Edit,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text("Исключения · "+unresolved.size)
                }
                PrimaryAction(onClick={confirm="APPLY"},enabled=!busy && current!=null && proposals.isNotEmpty(),modifier=Modifier.fillMaxWidth()){
                    Text("Присвоить ссылки · "+proposals.size)
                }
            }
        }
    }
    if(chooseCollection)LinkCollectionPicker(catalog,authorized,onClose={chooseCollection=false},onSelect={collection=it;chooseCollection=false})
    editor?.let{rule->key(rule.id){
        MaterialLinkRuleEditor(rule,results,current!=null,catalog,photos,busy,authorized,
            onDraftChanged={writeDraft(it)},
            onClose={if(!busy)try{draftStore.clear();editor=null}catch(_:Exception){actionError="Не удалось удалить черновик"}},
            onSave={saved->action{dao.saveRule(saved,authorized);draftStore.clear();editor=null;reload()}})
    }}
    deleting?.let{rule->ArcanumAlertDialog(onDismissRequest={if(!busy)deleting=null},title={Text("Удалить правило?")},
        text={Text(rule.name)},confirmButton={PrimaryAction(enabled=!busy,destructive=true,onClick={
            action{dao.deleteRule(rule.id,authorized);deleting=null;reload()}
        }){Text("Удалить")}},dismissButton={SecondaryAction(enabled=!busy,onClick={deleting=null}){Text("Отмена")}})}
    manual?.let{row->key(row.candidate.id){
        var url by remember{mutableStateOf("")}
        ArcanumAlertDialog(onDismissRequest={if(!busy)manual=null},title={Text("Ссылка")},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(row.candidate.title,maxLines=2,overflow=TextOverflow.Ellipsis)
                OutlinedTextField(url,{url=it.take(2048)},label={Text("Адрес")},placeholder={Text("Адрес сайта")},singleLine=true,
                    enabled=!busy,isError=url.isNotBlank() && validMaterialSourceUrl(url)==null,modifier=Modifier.fillMaxWidth())
                actionError?.let{ErrorNotice(it)}
            }
        },confirmButton={PrimaryAction(enabled=!busy && validMaterialSourceUrl(url)!=null,onClick={
            action{dao.saveException(row.candidate,collection?.id,url,authorized);manual=null;notice="Ссылка сохранена";reload()}
        }){Text("Сохранить")}},dismissButton={SecondaryAction(enabled=!busy,onClick={manual=null}){Text("Отмена")}})
    }}
    confirm?.let{mode->
        val undo=mode=="UNDO"
        ArcanumAlertDialog(onDismissRequest={if(!busy)confirm=null},title={Text(if(undo)"Отменить присвоение?" else "Присвоить ссылки?")},
            text={Text(if(undo)"Будут удалены неизменённые ссылки последнего массового назначения: $undoCount." else
                "Материалов: "+proposals.size+". Существующие ссылки не изменятся.")},
            confirmButton={PrimaryAction(enabled=!busy && (if(undo)undoCount>0 else current!=null && proposals.isNotEmpty()),onClick={
                val checked=current;val batch=proposals
                action{
                    val count=if(undo)dao.undoLast(authorized) else {
                        val scan=requireNotNull(checked)
                        dao.applyPreview(batch,scan.rules,scan.key.original,scan.key.collection,authorized)
                    }
                    confirm=null;notice=if(undo)"Отменено: $count" else "Присвоено: $count";reload()
                }
            }){Text(if(undo)"Отменить" else "Присвоить")}},dismissButton={SecondaryAction(enabled=!busy,onClick={confirm=null}){Text("Назад")}})
    }
}

@Composable
private fun LinkTile(icon:ImageVector){
    Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.primaryContainer){
        Box(Modifier.size(40.dp),contentAlignment=Alignment.Center){Icon(icon,null,tint=MaterialTheme.colorScheme.onPrimaryContainer)}
    }
}

@Composable
private fun LinkStat(label:String,count:Int,color:Color,modifier:Modifier){
    Surface(modifier,shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
        Column(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally){
            Text(count.toString(),style=MaterialTheme.typography.titleLarge,color=color)
            Text(label,style=MaterialTheme.typography.labelSmall,maxLines=1)
        }
    }
}

@Composable
private fun LinkCollectionPicker(catalog:CatalogDatabase,authorized:()->Boolean,onClose:()->Unit,onSelect:(DirectoryRow?)->Unit){
    var term by remember{mutableStateOf("")}
    var offset by remember(term){mutableIntStateOf(0)}
    var rows by remember{mutableStateOf(emptyList<DirectoryRow>())}
    var failed by remember{mutableStateOf(false)}
    LaunchedEffect(term,offset){
        rows=emptyList();failed=false
        try{
            requireCatalogAccess(authorized)
            val loaded=catalog.relationsDao().collections(catalogKey(term),100,offset).first()
            requireCatalogAccess(authorized);rows=loaded
        }catch(c:CancellationException){throw c}catch(_:Exception){failed=true}
    }
    AssignmentDialog(onDismissRequest=onClose,expanded=true,title={Text("Коллекция или цикл")},text={
        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)){
            AssignmentSearchField(term,{term=it.take(120)},"COLLECTION",authorized())
            OutlinedButton(onClick={if(authorized())onSelect(null)},modifier=Modifier.fillMaxWidth()){Text("Вся библиотека")}
            if(failed)ErrorNotice("Не удалось загрузить коллекции")
            LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                items(rows,key={it.id}){row->
                    Card(onClick={if(authorized())onSelect(row)}){
                        Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Icon(if(row.kind=="SERIES")Icons.Outlined.VideoLibrary else Icons.Outlined.Collections,null)
                            Text(row.name,Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis)
                            CatalogCountBadge(row.count)
                        }
                    }
                }
            }
            if(offset>0 || rows.size==100)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center){
                CatalogAction(Icons.Outlined.ChevronLeft,"Назад",enabled=offset>0){offset=(offset-100).coerceAtLeast(0)}
                CatalogAction(Icons.Outlined.ChevronRight,"Далее",enabled=rows.size==100){offset+=100}
            }
        }
    },confirmButton={PrimaryAction(onClick=onClose){Text("Закрыть")}})
}

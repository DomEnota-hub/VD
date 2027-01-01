package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
internal fun CatalogRuleCount(catalog: CatalogDatabase,query: LibraryQuery,authorized:()->Boolean): Int? {
    val flow=remember(catalog,query,authorized) {
        catalog.mediaDao().observeLibraryCount(query.build(true))
            .map<Int,Int?> { requireCatalogAccess(authorized);it }
            .catch { if(it is CancellationException)throw it else emit(null) }
    }
    val count = key(flow) { flow.collectAsState(null).value }
    return if(authorized())count else null
}

private fun newSmartCollection()=SmartCollectionEntity(UUID.randomUUID().toString(),"")

@Composable
internal fun SmartCollectionsScreen(catalog:CatalogDatabase,authorized:()->Boolean,modifier:Modifier=Modifier,
    createImmediately:Boolean=false,onClose:()->Unit,
    onExport:((List<String>)->Unit)?=null,onShare:((List<String>)->Unit)?=null,onExportSelection:((String,Boolean)->Unit)?=null) {
    if(!authorized())return
    HideRootChrome(true)
    val dao=catalog.smartCollections()
    val scope=rememberCoroutineScope()
    var term by remember{mutableStateOf("")}
    var offset by remember{mutableIntStateOf(0)}
    var selectedId by remember{mutableStateOf<String?>(null)}
    var editor by remember{mutableStateOf(if(createImmediately)newSmartCollection() else null)}
    var deleting by remember{mutableStateOf<SmartCollectionEntity?>(null)}
    var error by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    val rowsFlow=remember(dao,term,offset){
        dao.directory(catalogKey(term),100,offset).map {requireCatalogAccess(authorized);it}
            .catch{if(it is CancellationException)throw it else {error=true;emit(emptyList())}}
    }
    val rows by rowsFlow.collectAsState(emptyList())
    val selectedFlow=remember(dao,selectedId){selectedId?.let{dao.observe(it)} ?: flowOf(null)}
    val observedSelected by selectedFlow.collectAsState(null)
    val selected=observedSelected?.takeIf{it.id==selectedId}
    BackHandler { if(selectedId!=null)selectedId=null else onClose() }
    val selecting=LocalRootChrome.current?.selecting==true
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        if(!selecting)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick={if(selectedId!=null)selectedId=null else onClose()}){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад")}
            Text(selected?.name ?: "Умные коллекции",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
            if(selectedId==null)IconButton(onClick={if(authorized())editor=newSmartCollection()}){Icon(Icons.Outlined.Add,"Создать")}
            else selected?.let {row->
                IconButton(onClick={editor=row}){Icon(Icons.Outlined.Edit,"Изменить условия")}
                IconButton(onClick={deleting=row}){Icon(Icons.Outlined.DeleteOutline,"Удалить коллекцию")}
            }
        }
        if(selectedId!=null){
            val row=selected
            val rule=row?.let{runCatching{it.rule()}.getOrNull()}
            if(row!=null && rule!=null)key(row.id){
                LibraryBrowser(catalog,LibraryScope.ALL,authorized,Modifier.weight(1f),
                    onExport=onExport,onShare=onShare,onExportSelection=onExportSelection,
                    fixedContextId="smart:"+row.id,fixedRule=rule)
            } else if(row!=null)ErrorNotice("Условия повреждены. Измените коллекцию.")
            else Text("Загрузка…",style=MaterialTheme.typography.bodySmall)
        }else{
            OutlinedTextField(term,{term=it.take(120);offset=0},singleLine=true,modifier=Modifier.fillMaxWidth(),
                placeholder={Text("Поиск коллекций")},leadingIcon={Icon(Icons.Outlined.Search,null)},trailingIcon={SearchClear(term){term="";offset=0}})
            if(error)ErrorNotice("Не удалось выполнить действие")
            if(rows.isEmpty() && !error)Box(Modifier.fillMaxWidth().padding(16.dp),contentAlignment=Alignment.Center){
                Text(if(term.isBlank())"Нет коллекций" else "Ничего не найдено",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                items(rows,key={it.id}) { row->
                    val rule=remember(row){runCatching{row.rule()}.getOrNull()}
                    val count=if(rule!=null)CatalogRuleCount(catalog,LibraryQuery(smartRule=rule),authorized) else null
                    Card(onClick={if(authorized())selectedId=row.id}){
                        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.primaryContainer){
                                Box(Modifier.size(40.dp),contentAlignment=Alignment.Center){
                                    Icon(Icons.Outlined.AutoAwesome,null,tint=MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                            Text(row.name,Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                            CatalogCountBadge(count)
                            Icon(Icons.Outlined.ChevronRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(20.dp))
                        }
                    }
                }
            }
            if(offset>0 || rows.size==100)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                CatalogAction(Icons.Outlined.ChevronLeft,"Предыдущая страница",enabled=offset>0){offset=(offset-100).coerceAtLeast(0)}
                Text("${offset/100+1}",style=MaterialTheme.typography.labelLarge)
                CatalogAction(Icons.Outlined.ChevronRight,"Следующая страница",enabled=rows.size==100){offset+=100}
            }
        }
    }
    editor?.let{row->key(row.id){SmartCollectionEditor(catalog,row,authorized,{editor=null}){saved->editor=null;selectedId=saved.id}}}
    deleting?.let{row->ArcanumAlertDialog(destructive=true,onDismissRequest={if(!busy)deleting=null},title={Text("Удалить «"+row.name+"»?")},
        text={Text("Будут удалены только условия коллекции. Материалы останутся в каталоге.")},
        confirmButton={PrimaryAction(enabled=!busy,destructive=true,onClick={
            busy=true;scope.launch{
                try{dao.delete(row.id,authorized);selectedId=null;deleting=null}
                catch(c:CancellationException){throw c}catch(_:Exception){error=true;deleting=null}finally{busy=false}
            }
        }){Text("Удалить")}},dismissButton={SecondaryAction(enabled=!busy,onClick={deleting=null}){Text("Отмена")}})}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmartCollectionEditor(catalog:CatalogDatabase,initial:SmartCollectionEntity,authorized:()->Boolean,
    onClose:()->Unit,onSaved:(SmartCollectionEntity)->Unit) {
    var draft by remember(initial.id){mutableStateOf(initial)}
    var expanded by remember{mutableStateOf<String?>(null)}
    var busy by remember{mutableStateOf(false)}
    var discard by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val tags=decodeRuleIds(draft.tagIds)
    val people=decodeRuleIds(draft.personIds)
    val rule=remember(draft){runCatching{draft.rule()}.getOrNull()}
    val count=if(rule!=null)CatalogRuleCount(catalog,LibraryQuery(smartRule=rule),authorized) else null
    fun close(){if(!busy){if(draft!=initial)discard=true else onClose()}}
    if(discard)DiscardChangesDialog(onDiscard=onClose,onContinue={discard=false})
    else AssignmentDialog(onDismissRequest=::close,expanded=true,fullEditor=true,
        title={Text(if(initial.name.isEmpty())"Новая умная коллекция" else "Условия коллекции")},
        text={Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(draft.name,{draft=draft.copy(name=it.take(120))},label={Text("Название")},singleLine=true,enabled=!busy,modifier=Modifier.fillMaxWidth())
            Text("Совпадение",style=MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                listOf("ALL" to "Все условия","ANY" to "Любое условие").forEach{(value,label)->
                    FilterChip(draft.matchMode==value,{if(!busy)draft=draft.copy(matchMode=value)},{Text(label)},enabled=!busy)
                }
            }
            Text("Тип материала",style=MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf(Triple("ALL","Все",Icons.Outlined.AllInclusive),Triple("IMAGE","Фото",Icons.Outlined.PhotoLibrary),
                    Triple("VIDEO","Видео",Icons.Outlined.PlayCircleOutline),Triple("PDF","PDF",Icons.Outlined.PictureAsPdf)).forEach{(value,label,icon)->
                    FilterChip(draft.mediaKind==value,{draft=draft.copy(mediaKind=value)},{Text(label)},enabled=!busy,
                        leadingIcon={Icon(icon,null,Modifier.size(18.dp))})
                }
            }
            RuleStatePicker("Просмотрено",draft.watchedState,"Просмотрено","Не просмотрено",Icons.Outlined.Visibility,Icons.Outlined.VisibilityOff,!busy){draft=draft.copy(watchedState=it)}
            RuleStatePicker("Избранное",draft.favoriteState,"В избранном","Не в избранном",Icons.Outlined.Favorite,Icons.Outlined.FavoriteBorder,!busy){draft=draft.copy(favoriteState=it)}
            for(kind in listOf("TAG","PERSON","CATEGORY")) {
                val ids=when(kind){"TAG"->tags;"PERSON"->people;else->setOfNotNull(draft.categoryId)}
                val label=when(kind){"TAG"->"Теги";"PERSON"->"Люди";else->"Категория"}
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    OutlinedButton(onClick={expanded=if(expanded==kind)null else kind},enabled=!busy,modifier=Modifier.weight(1f)){
                        Icon(when(kind){"TAG"->ArcanumTagIcon;"PERSON"->Icons.Outlined.Person;else->Icons.Outlined.Folder},null,Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(label,Modifier.weight(1f))
                        if(ids.isNotEmpty()){
                            Text(ids.size.toString(),style=MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.width(6.dp))
                        }
                        Icon(if(expanded==kind)Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,null)
                    }
                    if(ids.isNotEmpty())IconButton(enabled=!busy,onClick={draft=when(kind){"TAG"->draft.copy(tagIds="");"PERSON"->draft.copy(personIds="");else->draft.copy(categoryId=null)}}){Icon(Icons.Outlined.Close,"Очистить "+label)}
                }
                if(expanded==kind)key(kind){
                    MaterialLinkChoices(catalog,kind,ids,authorized,!busy,allowCreate=false,single=kind=="CATEGORY",dense=true){chosen->
                        if(kind=="CATEGORY")draft=draft.copy(categoryId=chosen.firstOrNull())
                        else if(chosen.size+(if(kind=="TAG")people.size else tags.size)<=40){
                            draft=if(kind=="TAG")draft.copy(tagIds=encodeRuleIds(chosen)) else draft.copy(personIds=encodeRuleIds(chosen))
                        }
                    }
                }
            }
            if(rule==null)Text("Выберите хотя бы одно условие.",style=MaterialTheme.typography.bodySmall)
            else Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text("Материалы",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
                CatalogCountBadge(count)
            }
            if(error)ErrorNotice("Не удалось сохранить коллекцию")
        }},
        confirmButton={PrimaryAction(enabled=!busy && rule!=null && count!=null && catalogName(draft.name).isNotBlank(),onClick={
            if(authorized()){
                busy=true;scope.launch{
                    try{catalog.smartCollections().save(draft,authorized);onSaved(draft)}
                    catch(c:CancellationException){throw c}catch(_:Exception){error=true}finally{busy=false}
                }
            }
        }){Text("Сохранить")}},dismissButton={SecondaryAction(enabled=!busy,onClick=::close){Text("Отмена")}})
}

@Composable
internal fun RuleStatePicker(label:String,value:String,yes:String,no:String,yesIcon:ImageVector,noIcon:ImageVector,enabled:Boolean,onChange:(String)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text(label,Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
        listOf(Triple("ANY","Любое состояние: $label",Icons.Outlined.AllInclusive),Triple("YES",yes,yesIcon),Triple("NO",no,noIcon)).forEach{(key,description,icon)->
            val active=value==key
            val colors=MaterialTheme.colorScheme
            Box(Modifier.size(48.dp).clip(CircleShape)
                .semantics(mergeDescendants=true){contentDescription=description}
                .toggleable(value=active,enabled=enabled,role=Role.Checkbox,onValueChange={onChange(key)}),
                contentAlignment=Alignment.Center){
                // Keep the 40dp visual container and 24dp icon, but make the
                // actual toggle semantics and touch target a full 48dp square.
                Surface(modifier=Modifier.size(40.dp),shape=CircleShape,
                    color=if(active)colors.primaryContainer else androidx.compose.ui.graphics.Color.Transparent){
                    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
                        Icon(icon,null,Modifier.size(24.dp),tint=when{
                            !enabled->colors.onSurface.copy(alpha=.38f)
                            active->colors.onPrimaryContainer
                            else->colors.onSurfaceVariant
                        })
                    }
                }
            }
        }
    }
}

@Composable
internal fun CatalogCountBadge(count:Int?) {
    Surface(shape=MaterialTheme.shapes.small,color=MaterialTheme.colorScheme.surfaceVariant){
        Text(count?.toString() ?: "—",
            Modifier.clearAndSetSemantics{contentDescription=count?.let{"$it материалов"} ?: "Подсчёт материалов"}.padding(horizontal=10.dp,vertical=5.dp),
            style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

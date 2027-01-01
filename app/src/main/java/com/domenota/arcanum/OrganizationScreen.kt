package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale

@Composable
internal fun OrganizationScreen(catalog: CatalogDatabase, tags: Boolean, authorized: () -> Boolean,
                                modifier: Modifier = Modifier) {
    var selected by remember(tags) { mutableStateOf<OrganizationGroup?>(null) }
    var term by remember(tags) { mutableStateOf("") }
    var rows by remember(tags) { mutableStateOf(emptyList<OrganizationGroup>()) }
    var loading by remember(tags) { mutableStateOf(true) }
    var failed by remember(tags) { mutableStateOf(false) }
    LaunchedEffect(tags, term, catalog) {
        loading = true
        failed = false
        try {
            delay(180)
            if (!authorized()) throw ImportAccessDenied()
            val dao = catalog.organizationDao()
            val normalized = Normalizer.normalize(term.trim(), Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            val flow = if (tags) dao.tags(normalized) else dao.categories(term.trim())
            flow.collect { if (!authorized()) throw ImportAccessDenied(); rows = it; loading = false }
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { failed = true; loading = false }
    }
    val group = selected
    if (group != null) {
        BackHandler { selected = null }
        Column(modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selected = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                Text(group.name, style = MaterialTheme.typography.titleMedium)
            }
            LibraryBrowser(catalog, LibraryScope.ALL, authorized, Modifier.weight(1f),
                categoryId = if (tags) null else group.id, tagId = if (tags) group.id else null)
        }
    } else Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(term, { term = it.take(120) }, label = { Text("Поиск") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),trailingIcon={SearchClear(term){term=""}})
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (failed) ErrorNotice("Не удалось загрузить справочник")
        else if (rows.isEmpty()) Text(if (term.isNotBlank()) "Ничего не найдено"
            else if (tags) "Назначьте материалу теги в его сведениях." else "Назначьте материалу категорию в его сведениях.")
        else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(rows, key = { it.id }) { row ->
                Card(onClick = { if (authorized()) selected = row }) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (tags) ArcanumTagIcon else Icons.Default.Folder, null)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(row.name)
                            Text(pluralStringResource(R.plurals.material_count, row.count, row.count),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (rows.size == 200) item { Text("Уточните поиск для остальных записей.", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
internal fun MetadataEditor(item: MediaEntity, catalog: CatalogDatabase, authorized: () -> Boolean,
                            onClose: () -> Unit, onSaved: (MediaEntity) -> Unit,
                            field: ViewerMetadataField = ViewerMetadataField.ALL) {
    var title by remember(item.id) { mutableStateOf(item.title) }
    var description by remember(item.id) { mutableStateOf(item.description) }
    var sourceLink by remember(item.id) { mutableStateOf("") }
    var originalLink by remember(item.id) { mutableStateOf<String?>(null) }
    var categoryId by remember(item.id) { mutableStateOf(item.categoryId) }
    var tags by remember(item.id) { mutableStateOf("") }
    var tagInput by remember(item.id) { mutableStateOf("") }
    var knownTags by remember(item.id) { mutableStateOf(emptySet<String>()) }
    var collections by remember(item.id) { mutableStateOf(emptySet<String>()) }
    var people by remember(item.id) { mutableStateOf(emptySet<String>()) }
    var oldCollections by remember(item.id) { mutableStateOf(emptySet<String>()) }
    var oldPeople by remember(item.id) { mutableStateOf(emptySet<String>()) }
    var baseline by remember(item.id) { mutableStateOf<MediaEntity?>(null) }
    var ready by remember(item.id) { mutableStateOf(false) }
    var saving by remember(item.id) { mutableStateOf(false) }
    var dirty by remember(item.id) { mutableStateOf(false) }
    var discard by remember(item.id) { mutableStateOf(false) }
    var failure by remember(item.id) { mutableStateOf<String?>(null) }
    var activeTab by remember(item.id,field){mutableStateOf(ViewerMetadataField.TAGS)}
    var creatingLink by remember(item.id){mutableStateOf(false)}
    val scope = rememberCoroutineScope()
    fun close() {if(!saving && !creatingLink) {if(dirty || tagInput.isNotBlank()) discard=true else onClose()}}
    LaunchedEffect(item.id, catalog) {
        try {
            requireCatalogAccess(authorized)
            val current = catalog.mediaDao().find(item.id) ?: error("Missing material")
            check(current.trashedAt==null)
            val metadata = catalog.organizationDao().materialMetadata(current)
            knownTags=catalog.organizationDao().tagIds(item.id).toSet()
            collections=catalog.relationsDao().memberships(item.id).map {it.collectionId}.toSet()
            people=catalog.relationsDao().materialPeople(item.id).map {it.id}.toSet()
            oldCollections=collections;oldPeople=people;baseline=current
            originalLink=catalog.materialLinks().find(item.id)
            sourceLink=originalLink.orEmpty()
            requireCatalogAccess(authorized)
            title=current.title;description=current.description;categoryId=current.categoryId;tags=metadata.tags.joinToString("\n")
            if(metadata.tags.size>100) failure="Слишком много тегов: сохранение полного набора через эту форму недоступно. Связи не изменены."
            else ready=true
        } catch(c: CancellationException) {throw c} catch(_: Exception) {failure="Не удалось прочитать карточку"}
    }
    val names=tags.lineSequence().map(::catalogName).filter {it.isNotEmpty()}.toList()
    val expandedSingle=field in setOf(ViewerMetadataField.TAGS,ViewerMetadataField.PEOPLE,
        ViewerMetadataField.COLLECTIONS,ViewerMetadataField.CATEGORY)
    if(!discard)AssignmentDialog(onDismissRequest=::close,compact=field!=ViewerMetadataField.ALL && !expandedSingle,
        expanded=field==ViewerMetadataField.ALL || expandedSingle,fullEditor=field==ViewerMetadataField.ALL || expandedSingle,title={if(expandedSingle)GroupAssignmentTitle(when(field){ViewerMetadataField.TAGS->"Теги";ViewerMetadataField.PEOPLE->"Люди";ViewerMetadataField.CATEGORY->"Категория";else->"Коллекции"},when(field){ViewerMetadataField.TAGS->names.size;ViewerMetadataField.PEOPLE->people.size;ViewerMetadataField.CATEGORY->if(categoryId==null)0 else 1;else->collections.size}) else Text(when(field) {
        ViewerMetadataField.ALL->"Изменить сведения";ViewerMetadataField.CATEGORY->"Категория"
        ViewerMetadataField.TAGS->"Теги";ViewerMetadataField.COLLECTIONS->"Коллекции";ViewerMetadataField.PEOPLE->"Люди"
    })},text={
        if(field==ViewerMetadataField.ALL){
            BoxWithConstraints(Modifier.fillMaxSize()){
                val landscape = compactLandscapeViewport()
                // Choose the scroll structure once per orientation, not as the IME opens.
                // Moving a focused input between the fixed and lazy regions would lose focus.
                val scrollHeader=remember(landscape) { landscape || maxHeight < 220.dp }
                val short=scrollHeader || maxHeight<260.dp
                val editEnabled=ready && !saving && !creatingLink
                val titleField:@Composable ()->Unit={
                    OutlinedTextField(title,{title=it.take(250);dirty=true},label={Text("Название")},
                        enabled=editEnabled,singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(sourceLink,{sourceLink=it.take(2048);dirty=true},label={Text("Ссылка")},
                        placeholder={Text("Адрес сайта")},leadingIcon={Icon(Icons.Outlined.Link,null)},
                        trailingIcon={SearchClear(sourceLink){sourceLink="";dirty=true}},
                        enabled=editEnabled,singleLine=true,modifier=Modifier.fillMaxWidth(),
                        isError=sourceLink.isNotBlank() && validMaterialSourceUrl(sourceLink)==null)
                }
                val tab=if(item.kind=="PDF")ViewerMetadataField.TAGS else activeTab
                val tabs:@Composable ()->Unit={
                    if(item.kind!="PDF")MetadataTabs(activeTab,categoryId!=null,names.size,people.size,collections.size,
                        enabled=!saving && !creatingLink,short=short,onSelect={if(authorized())activeTab=it})
                }
                val status:@Composable ()->Unit={
                    if(!ready && failure==null)Text("Загрузка…",style=MaterialTheme.typography.bodySmall)
                    failure?.let{ErrorNotice(it)}
                    if(tab!=ViewerMetadataField.TAGS && tagInput.isNotBlank()){
                        TextButton(onClick={activeTab=ViewerMetadataField.TAGS},enabled=editEnabled,
                            contentPadding=PaddingValues(0.dp)){Text("Завершить поиск тегов")}
                    }
                }
                val header:(@Composable ()->Unit)?=if(scrollHeader || item.kind=="PDF") {
                    {Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                        if(scrollHeader){titleField();tabs();status()}
                        if(item.kind=="PDF")OutlinedTextField(description,{description=it.take(8000);dirty=true},
                            label={Text("Описание")},minLines=2,maxLines=5,enabled=editEnabled,modifier=Modifier.fillMaxWidth())
                    }}
                } else null
                Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    if(!scrollHeader){titleField();tabs();status()}
                    key(tab){
                        val results=Modifier.weight(1f)
                        when(tab){
                            ViewerMetadataField.CATEGORY->MaterialLinkChoices(catalog,"CATEGORY",setOfNotNull(categoryId),authorized,
                                ready && !saving,single=true,expandedModifier=results,listHeader=header,searchInList=scrollHeader,onCreatingChanged={creatingLink=it}){categoryId=it.firstOrNull();dirty=true}
                            ViewerMetadataField.TAGS->TagNameChoices(catalog,names,tagInput,{tagInput=it},ready && !saving,authorized,
                                expandedModifier=results,listHeader=header,searchInList=scrollHeader){tags=it.joinToString("\n");dirty=true}
                            ViewerMetadataField.PEOPLE->MaterialLinkChoices(catalog,"PERSON",people,authorized,
                                ready && !saving,expandedModifier=results,listHeader=header,searchInList=scrollHeader,onCreatingChanged={creatingLink=it}){people=it;dirty=true}
                            ViewerMetadataField.COLLECTIONS->MaterialLinkChoices(catalog,"COLLECTION",collections,authorized,
                                ready && !saving,expandedModifier=results,listHeader=header,searchInList=scrollHeader,onCreatingChanged={creatingLink=it}){collections=it;dirty=true}
                            else->Unit
                        }
                    }
                }
            }
        }else if(expandedSingle){
            val status:@Composable ()->Unit={if(!ready && failure==null)Text("Загрузка…");failure?.let{ErrorNotice(it)}}
            if(field==ViewerMetadataField.TAGS){
                BoxWithConstraints(Modifier.fillMaxSize()){
                    val landscape = compactLandscapeViewport()
                    val scrollHeader=remember(landscape) { landscape || maxHeight < 220.dp }
                    Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        if(!scrollHeader)status()
                        TagNameChoices(catalog,names,tagInput,{tagInput=it},ready && !saving,authorized,expandedModifier=Modifier.weight(1f),
                            listHeader=if(scrollHeader)status else null,searchInList=scrollHeader){tags=it.joinToString("\n");dirty=true}
                    }
                }
            }else if(field==ViewerMetadataField.CATEGORY && item.kind!="PDF") {
                Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    status()
                    MaterialLinkChoices(catalog,"CATEGORY",setOfNotNull(categoryId),authorized,ready && !saving,
                        single=true,expandedModifier=Modifier.weight(1f)){categoryId=it.firstOrNull();dirty=true}
                }
            }else if(item.kind!="PDF"){
                val person=field==ViewerMetadataField.PEOPLE
                GroupAssignmentBody(catalog,if(person)"PERSON" else "COLLECTION",if(person)people else collections,authorized,ready && !saving,
                    allowCreate=true,header=status,onCreatingChanged={creatingLink=it}){if(person)people=it else collections=it;dirty=true}
            }
        }else Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(!ready && failure==null)Text("Загрузка…")
            when(field){
                ViewerMetadataField.CATEGORY->if(item.kind!="PDF")MaterialLinkChoices(catalog,"CATEGORY",setOfNotNull(categoryId),authorized,ready && !saving,single=true){categoryId=it.firstOrNull();dirty=true}
                ViewerMetadataField.TAGS->TagNameChoices(catalog,names,tagInput,{tagInput=it},ready && !saving,authorized){tags=it.joinToString("\n");dirty=true}
                ViewerMetadataField.COLLECTIONS->if(item.kind!="PDF")MaterialLinkChoices(catalog,"COLLECTION",collections,authorized,ready && !saving){collections=it;dirty=true}
                ViewerMetadataField.PEOPLE->if(item.kind!="PDF")MaterialLinkChoices(catalog,"PERSON",people,authorized,ready && !saving){people=it;dirty=true}
                else->Unit
            }
            failure?.let{ErrorNotice(it)}
        }
},confirmButton={PrimaryAction(enabled=ready && !saving && !creatingLink && tagInput.isBlank() && (field!=ViewerMetadataField.ALL || sourceLink.isBlank() || validMaterialSourceUrl(sourceLink)!=null) && names.size<=100 && names.all {it.length<=120},onClick={
        if(!authorized()) return@PrimaryAction
        saving=true
        scope.launch {try {
            catalog.withTransaction {
                requireCatalogAccess(authorized)
                val current=requireNotNull(catalog.mediaDao().find(item.id));val old=requireNotNull(baseline)
                check(current.trashedAt==null && current.title==old.title && current.description==old.description && current.categoryId==old.categoryId) {"METADATA_CHANGED"}
                catalog.organizationDao().saveMetadata(item.id,title,description,"",names,authorized,knownTagIds=knownTags,
                    categorySelection=MetadataCategorySelection(categoryId))
                catalog.relationsDao().applyLinks(listOf(item.id),collections-oldCollections,oldCollections-collections,people-oldPeople,oldPeople-people,authorized)
                if(field==ViewerMetadataField.ALL && sourceLink.trim()!=originalLink.orEmpty()){
                    check(catalog.materialLinks().find(item.id)==originalLink){"METADATA_CHANGED"}
                    catalog.materialLinks().save(item.id,sourceLink,authorized)
                }
                requireCatalogAccess(authorized)
            }
            val changed=requireNotNull(catalog.mediaDao().find(item.id));requireCatalogAccess(authorized);onSaved(changed)
        } catch(c: CancellationException) {throw c} catch(_: Exception) {failure="Не удалось сохранить. Возможно, карточка или имя изменились; закройте и откройте её заново."} finally {saving=false}}
    }) {Text("Сохранить")}},dismissButton={SecondaryAction(enabled=!saving && !creatingLink,onClick=::close) {Text("Отмена")}})
    if(discard) DiscardChangesDialog(onDiscard=onClose,onContinue={discard=false})
}

@Composable
private fun MetadataTabs(active:ViewerMetadataField,category:Boolean,tags:Int,people:Int,collections:Int,
    enabled:Boolean,short:Boolean,onSelect:(ViewerMetadataField)->Unit){
    val colors=MaterialTheme.colorScheme
    val tabs=listOf(
        Triple(ViewerMetadataField.CATEGORY,"Категория",if(category)1 else 0),
        Triple(ViewerMetadataField.TAGS,"Теги",tags),
        Triple(ViewerMetadataField.PEOPLE,"Люди",people),
        Triple(ViewerMetadataField.COLLECTIONS,"Коллекции",collections))
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        tabs.forEach{(field,label,count)->
            val selected=active==field
            val tint=if(selected)colors.primary else colors.onSurfaceVariant
            Surface(Modifier.weight(1f),shape=RoundedCornerShape(10.dp),
                color=if(selected)colors.primary.copy(alpha=.12f) else colors.surfaceVariant.copy(alpha=.4f),
                border=if(selected)BorderStroke(1.dp,colors.primary.copy(alpha=.45f))else null){
                Column(Modifier.fillMaxWidth().heightIn(min=if(short)44.dp else 62.dp)
                    .selectable(selected=selected,enabled=enabled,role=Role.Tab,onClick={onSelect(field)})
                    .padding(horizontal=2.dp,vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.Center){
                    if(!short)Icon(when(field){
                        ViewerMetadataField.CATEGORY->Icons.Outlined.Folder
                        ViewerMetadataField.TAGS->ArcanumTagIcon
                        ViewerMetadataField.PEOPLE->Icons.Outlined.People
                        else->Icons.Outlined.Collections
                    },null,Modifier.size(20.dp),tint=tint)
                    Text(label,style=MaterialTheme.typography.labelSmall,color=tint,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Text(if(count>0)count.toString() else "—",style=MaterialTheme.typography.labelSmall,color=tint)
                }
            }
        }
    }
}

@Composable
internal fun MaterialLinkChoices(catalog: CatalogDatabase,kind: String,selected: Set<String>,authorized: ()->Boolean,
    enabled: Boolean,allowCreate:Boolean=true,single:Boolean=false,dense:Boolean=false,
    expandedModifier:Modifier?=null,listHeader:(@Composable ()->Unit)?=null,searchInList:Boolean=false,onCreatingChanged:(Boolean)->Unit={},
    selectedProvenance:Map<String,String> = emptyMap(),protectedSelected:Set<String> = emptySet(),
    onChange: (Set<String>)->Unit) {
    var term by remember(kind) {mutableStateOf("")}
    var limit by remember(kind,term){mutableIntStateOf(if(term.isBlank() && expandedModifier==null)12 else 50)}
    var rows by remember(kind,term){mutableStateOf(emptyList<DirectoryRow>())}
    var matches by remember(kind,term){mutableStateOf<List<String>?>(null)}
    val scope=rememberCoroutineScope()
    var error by remember(kind,term){mutableStateOf(false)}
    var creating by remember(kind){mutableStateOf(false)}
    var loaded by remember(kind,term){mutableStateOf(false)}
    val liveSelected by rememberUpdatedState(selected)
    LaunchedEffect(catalog,kind,term,limit) {
        try {
            requireCatalogAccess(authorized)
            delay(180)
            val key=catalogKey(term)
            val flow=when(kind){
                "PERSON"->catalog.relationsDao().people(key,limit,0)
                "TAG"->catalog.relationsDao().tagDirectory(key,limit,0)
                "CATEGORY"->catalog.relationsDao().categoryDirectory(key,limit,0)
                else->catalog.relationsDao().collections(key,limit,0)
            }
            flow.collect {value->
                requireCatalogAccess(authorized)
                matches=if(term.isBlank())emptyList() else catalog.relationsDao().assignmentMatches(kind,term,authorized)
                requireCatalogAccess(authorized)
                rows=value;loaded=true
            }
        }catch(c: CancellationException){throw c}catch(_: Exception){error=true}
    }
    var selectedNames by remember(kind) {mutableStateOf(emptyList<Pair<String,String>>())}
    LaunchedEffect(kind,selected) {
        try {
            requireCatalogAccess(authorized)
            val resolved=selected.mapNotNull {id->
                val name=when(kind) {
                    "TAG" -> catalog.relationsDao().tag(id)?.name
                    "PERSON" -> catalog.relationsDao().person(id)?.name
                    "CATEGORY" -> catalog.relationsDao().category(id)?.name
                    else -> catalog.relationsDao().collection(id)?.name
                }
                name?.let{id to it}
            }
            requireCatalogAccess(authorized);selectedNames=resolved
        }catch(c:CancellationException){throw c}catch(_:Exception){error=true}
    }
    fun select(id:String) {
        if(enabled && !creating && authorized()) {
            onChange(if(single)setOf(id) else liveSelected+id);term=""
        }
    }
    val assigned=selectedNames.filter{it.first in selected && (term.isBlank() || catalogKey(it.second).contains(catalogKey(term)) || rows.any{row->row.id==it.first})}.sortedBy{catalogKey(it.second)}
    if(expandedModifier==null)TagChips(selectedNames.filter{it.first in selected},enabled && !creating,authorized,kind,catalog){id->onChange(selected-id)}
    val search:@Composable ()->Unit={AssignmentSearchField(term,{term=it.take(120)},kind,enabled && !creating)}
    if(!searchInList)search()
    val canCreate=allowCreate && loaded && !error && matches?.isEmpty()==true && catalogName(term).isNotBlank()
    AssignmentResults(kind,rows.filter{it.id !in selected && (kind!="COLLECTION" || it.kind=="PLAIN")},
        enabled && !creating,{row->select(row.id)},
        createLabel=if(canCreate)"Создать «"+catalogName(term)+"»" else null,
        onCreate={
            if(enabled && !creating && authorized() && canCreate) {
                creating=true;onCreatingChanged(true)
                val name=term
                scope.launch {
                    try {
                        val id=catalog.relationsDao().createOrSelectAssignment(kind,name,authorized)
                        requireCatalogAccess(authorized)
                        onChange(if(single)setOf(id) else liveSelected+id);term=""
                    }catch(c:CancellationException){throw c}
                    catch(_:Exception){error=true}
                    finally{creating=false;onCreatingChanged(false)}
                }
            }
        },
        more=if(rows.size==limit && limit<Int.MAX_VALUE){{limit=(limit.toLong()+50).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}} else null,
        emptyLabel=if(loaded && term.isNotBlank())"Нет совпадений" else null,compact=true,loading=!loaded && !error,failed=error,dense=dense,portraitCatalog=catalog,authorized=authorized,expandedModifier=expandedModifier,
        selectedRows=assigned,onRemove={id->if(enabled && !creating && authorized() && id !in protectedSelected)onChange(liveSelected-id)},searchKey=term,listHeader=listHeader,listSearch=if(searchInList)search else null,pageCount=rows.size,selectedProvenance=selectedProvenance,protectedSelected=protectedSelected)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagChips(entries:List<Pair<String,String>>,enabled:Boolean,authorized:()->Boolean,kind:String="TAG",portraitCatalog:CatalogDatabase?=null,
    warningIds:Set<String> = emptySet(),onRemove:(String)->Unit) {
    if(entries.isEmpty())return
    Box(Modifier.fillMaxWidth().heightIn(max=96.dp).testTag("assignment_selected")) {
    FlowRow(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        entries.forEach {(id,name)->
            val accent=MaterialTheme.colorScheme.primary
            InputChip(selected=true,enabled=enabled,modifier=Modifier.warningTagIdentity(id,id in warningIds),onClick={if(authorized())onRemove(id)},label={Text(name,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)},
                leadingIcon={if(kind=="PERSON" && portraitCatalog!=null)PersonPortrait(portraitCatalog,id,authorized,Modifier.size(24.dp)) else Icon(directoryIcon(kind),null,Modifier.size(16.dp))},
                trailingIcon={Icon(Icons.Default.Close,"Убрать",Modifier.size(16.dp))},
                colors=InputChipDefaults.inputChipColors(selectedContainerColor=accent.copy(alpha=.09f),selectedLabelColor=accent,selectedLeadingIconColor=accent,selectedTrailingIconColor=accent),
                border=warningTagBorder(id in warningIds) ?: BorderStroke(1.dp,accent.copy(alpha=if(enabled).50f else .20f)))
        }
    }
    }
}

@Composable
private fun TagNameChoices(catalog:CatalogDatabase,names:List<String>,term:String,onTerm:(String)->Unit,
    enabled:Boolean,authorized:()->Boolean,dense:Boolean=false,expandedModifier:Modifier?=null,
    listHeader:(@Composable ()->Unit)?=null,searchInList:Boolean=false,onChange:(List<String>)->Unit) {
    data class TagSearchResult(val rows:List<DirectoryRow>,val exact:List<String>,val failed:Boolean=false)
    var result by remember(term){mutableStateOf<TagSearchResult?>(null)}
    var limit by remember(term){mutableIntStateOf(if(term.isBlank() && expandedModifier==null)12 else 50)}
    LaunchedEffect(term,limit) {
        try {
            requireCatalogAccess(authorized)
            delay(180)
            catalog.relationsDao().tagDirectory(catalogKey(term),limit,0).collect {
                requireCatalogAccess(authorized)
                val matches=if(term.isBlank())emptyList() else catalog.relationsDao().assignmentMatches("TAG",term,authorized)
                requireCatalogAccess(authorized);result=TagSearchResult(it,matches)
            }
        }catch(c:CancellationException){throw c}catch(_:Exception){result=TagSearchResult(emptyList(),emptyList(),true)}
    }
    fun add(value:String) {
        if(!enabled || !authorized())return
        val name=catalogName(value)
        if(name.isNotEmpty() && name.length<=120 && names.size<100 && names.none {catalogKey(it)==catalogKey(name)})
            onChange(names+name)
        onTerm("")
    }
    val warningKeys by produceState(emptySet<String>(), catalog, names) {
        value = emptySet()
        if (names.isNotEmpty()) {
            requireCatalogAccess(authorized)
            val keys = names.flatMap { listOf(catalogKey(it), catalogName(it).lowercase(Locale.ROOT)) }.toSet()
            catalog.relationsDao().observeWarningTagNames(keys).collect { redNames ->
                requireCatalogAccess(authorized)
                value = redNames.mapTo(mutableSetOf(), ::catalogKey)
            }
        }
    }
    val selectedWarnings = names.filterTo(mutableSetOf()) { catalogKey(it) in warningKeys }
    if(expandedModifier==null)TagChips(names.map {it to it},enabled,authorized,warningIds=selectedWarnings){onChange(names-it)}
    val search:@Composable ()->Unit={AssignmentSearchField(term,{onTerm(it.take(120))},"TAG",enabled,"Найти или создать тег")}
    if(!searchInList)search()
    val rows=result?.rows.orEmpty()
    val canCreate=term.isNotBlank() && result?.failed==false && result?.exact?.isEmpty()==true &&
        names.none {catalogKey(it)==catalogKey(term)} && names.size<100
    AssignmentResults("TAG",rows.filter{row->names.none{catalogKey(it)==catalogKey(row.name)}},
        enabled,{row->add(row.name)},if(canCreate)"Создать «"+catalogName(term)+"»" else null,{if(canCreate)add(term)},
        more=if(rows.size==limit && limit<Int.MAX_VALUE){{limit=(limit.toLong()+50).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}} else null,compact=true,loading=result==null,failed=result?.failed==true,dense=dense,authorized=authorized,expandedModifier=expandedModifier,
        selectedRows=names.filter{name->term.isBlank() || catalogKey(name).contains(catalogKey(term)) || rows.any{catalogKey(it.name)==catalogKey(name)}}.sortedBy(::catalogKey).map{it to it},
        onRemove={name->if(enabled && authorized())onChange(names-name)},searchKey=term,listHeader=listHeader,listSearch=if(searchInList)search else null,pageCount=rows.size,
        selectedWarningTags=selectedWarnings)
}

package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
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
            singleLine = true, modifier = Modifier.fillMaxWidth())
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
    val scope = rememberCoroutineScope()
    fun close() {if(!saving) {if(dirty || tagInput.isNotBlank()) discard=true else onClose()}}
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
            requireCatalogAccess(authorized)
            title=current.title;description=current.description;categoryId=current.categoryId;tags=metadata.tags.joinToString("\n")
            if(metadata.tags.size>100) failure="Слишком много тегов: сохранение полного набора через эту форму недоступно. Связи не изменены."
            else ready=true
        } catch(c: CancellationException) {throw c} catch(_: Exception) {failure="Не удалось прочитать карточку"}
    }
    val names=tags.lineSequence().map(::catalogName).filter {it.isNotEmpty()}.toList()
    if(!discard)AssignmentDialog(onDismissRequest=::close,compact=field!=ViewerMetadataField.ALL,title={Text(when(field) {
        ViewerMetadataField.ALL->"Организация материала";ViewerMetadataField.CATEGORY->"Категория"
        ViewerMetadataField.TAGS->"Теги";ViewerMetadataField.COLLECTIONS->"Коллекции";ViewerMetadataField.PEOPLE->"Люди"
    })},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        if(!ready && failure==null) Text("Загрузка…")
        if(field==ViewerMetadataField.ALL) OutlinedTextField(title,{title=it.take(250);dirty=true},label={Text("Название")},enabled=ready && !saving,singleLine=true,modifier=Modifier.fillMaxWidth())
        // Existing descriptions remain in DB/search. No separate notes/passport workflow for photos/videos.
        if(field==ViewerMetadataField.ALL && item.kind=="PDF") OutlinedTextField(description,{description=it.take(8000);dirty=true},label={Text("Описание")},minLines=2,maxLines=5,enabled=ready && !saving)
        if(item.kind!="PDF" && field in setOf(ViewerMetadataField.ALL,ViewerMetadataField.CATEGORY)) {
            MaterialLinkChoices(catalog,"CATEGORY",setOfNotNull(categoryId),authorized,ready && !saving,single=true,dense=field==ViewerMetadataField.ALL){
                categoryId=it.firstOrNull();dirty=true
            }
        }
        if(field in setOf(ViewerMetadataField.ALL,ViewerMetadataField.TAGS)) {
            if(field==ViewerMetadataField.ALL)Text("Теги",style=MaterialTheme.typography.labelLarge)
            TagNameChoices(catalog,names,tagInput,{tagInput=it},ready && !saving,authorized,dense=field==ViewerMetadataField.ALL) {updated->
                tags=updated.joinToString("\n");dirty=true
            }
        }
        if(item.kind!="PDF" && field in setOf(ViewerMetadataField.ALL,ViewerMetadataField.COLLECTIONS)) MaterialLinkChoices(catalog,"COLLECTION",collections,authorized,ready && !saving,dense=field==ViewerMetadataField.ALL) {collections=it;dirty=true}
        if(item.kind!="PDF" && field in setOf(ViewerMetadataField.ALL,ViewerMetadataField.PEOPLE)) MaterialLinkChoices(catalog,"PERSON",people,authorized,ready && !saving,dense=field==ViewerMetadataField.ALL) {people=it;dirty=true}
        failure?.let {ErrorNotice(it)}
    }},confirmButton={PrimaryAction(enabled=ready && !saving && tagInput.isBlank() && names.size<=100 && names.all {it.length<=120},onClick={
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
                requireCatalogAccess(authorized)
            }
            val changed=requireNotNull(catalog.mediaDao().find(item.id));requireCatalogAccess(authorized);onSaved(changed)
        } catch(c: CancellationException) {throw c} catch(_: Exception) {failure="Не удалось сохранить. Возможно, карточка или имя изменились; закройте и откройте её заново."} finally {saving=false}}
    }) {Text("Сохранить")}},dismissButton={SecondaryAction(enabled=!saving,onClick=::close) {Text("Отмена")}})
    if(discard) DiscardChangesDialog(onDiscard=onClose,onContinue={discard=false})
}

@Composable
internal fun MaterialLinkChoices(catalog: CatalogDatabase,kind: String,selected: Set<String>,authorized: ()->Boolean,
    enabled: Boolean,allowCreate:Boolean=true,single:Boolean=false,dense:Boolean=false,onChange: (Set<String>)->Unit) {
    var term by remember(kind) {mutableStateOf("")}
    var limit by remember(kind,term){mutableIntStateOf(if(term.isBlank())12 else 50)}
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
    TagChips(selectedNames.filter{it.first in selected},enabled && !creating,authorized,kind,catalog){id->onChange(selected-id)}
    AssignmentSearchField(term,{term=it.take(120)},kind,enabled && !creating)
    val canCreate=allowCreate && loaded && !error && matches?.isEmpty()==true && catalogName(term).isNotBlank()
    AssignmentResults(kind,rows.filter{it.id !in selected && (kind!="COLLECTION" || it.kind=="PLAIN")},
        enabled && !creating,{row->select(row.id)},
        createLabel=if(canCreate)"Создать «"+catalogName(term)+"»" else null,
        onCreate={
            if(enabled && !creating && authorized() && canCreate) {
                creating=true
                val name=term
                scope.launch {
                    try {
                        val id=catalog.relationsDao().createOrSelectAssignment(kind,name,authorized)
                        requireCatalogAccess(authorized)
                        onChange(if(single)setOf(id) else liveSelected+id);term=""
                    }catch(c:CancellationException){throw c}
                    catch(_:Exception){error=true}
                    finally{creating=false}
                }
            }
        },
        more=if(rows.size==limit && limit<Int.MAX_VALUE){{limit=(limit.toLong()+50).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}} else null,
        emptyLabel=if(loaded && term.isNotBlank())"Нет совпадений" else null,compact=true,loading=!loaded && !error,failed=error,dense=dense,portraitCatalog=catalog,authorized=authorized)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagChips(entries:List<Pair<String,String>>,enabled:Boolean,authorized:()->Boolean,kind:String="TAG",portraitCatalog:CatalogDatabase?=null,onRemove:(String)->Unit) {
    if(entries.isEmpty())return
    Box(Modifier.fillMaxWidth().heightIn(max=96.dp).testTag("assignment_selected")) {
    FlowRow(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        entries.forEach {(id,name)->
            val accent=MaterialTheme.colorScheme.primary
            InputChip(selected=true,enabled=enabled,onClick={if(authorized())onRemove(id)},label={Text(name,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)},
                leadingIcon={if(kind=="PERSON" && portraitCatalog!=null)PersonPortrait(portraitCatalog,id,authorized,Modifier.size(24.dp)) else Icon(directoryIcon(kind),null,Modifier.size(16.dp))},
                trailingIcon={Icon(Icons.Default.Close,"Убрать",Modifier.size(16.dp))},
                colors=InputChipDefaults.inputChipColors(selectedContainerColor=accent.copy(alpha=.09f),selectedLabelColor=accent,selectedLeadingIconColor=accent,selectedTrailingIconColor=accent),
                border=BorderStroke(1.dp,accent.copy(alpha=if(enabled).50f else .20f)))
        }
    }
    }
}

@Composable
private fun TagNameChoices(catalog:CatalogDatabase,names:List<String>,term:String,onTerm:(String)->Unit,
    enabled:Boolean,authorized:()->Boolean,dense:Boolean=false,onChange:(List<String>)->Unit) {
    data class TagSearchResult(val rows:List<DirectoryRow>,val exact:List<String>,val failed:Boolean=false)
    var result by remember(term){mutableStateOf<TagSearchResult?>(null)}
    var limit by remember(term){mutableIntStateOf(if(term.isBlank())12 else 50)}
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
    TagChips(names.map {it to it},enabled,authorized){onChange(names-it)}
    AssignmentSearchField(term,{onTerm(it.take(120))},"TAG",enabled,"Найти или создать тег")
    val rows=result?.rows.orEmpty()
    val canCreate=term.isNotBlank() && result?.failed==false && result?.exact?.isEmpty()==true &&
        names.none {catalogKey(it)==catalogKey(term)} && names.size<100
    AssignmentResults("TAG",rows.filter{row->names.none{catalogKey(it)==catalogKey(row.name)}},
        enabled,{row->add(row.name)},if(canCreate)"Создать «"+catalogName(term)+"»" else null,{if(canCreate)add(term)},
        more=if(rows.size==limit && limit<Int.MAX_VALUE){{limit=(limit.toLong()+50).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}} else null,compact=true,loading=result==null,failed=result?.failed==true,dense=dense)
}

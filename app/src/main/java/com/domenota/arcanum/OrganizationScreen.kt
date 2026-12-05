package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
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
        else if (failed) Text("Не удалось загрузить справочник", color = MaterialTheme.colorScheme.error)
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
    var category by remember(item.id) { mutableStateOf("") }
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
            title=current.title;description=current.description;category=metadata.category;tags=metadata.tags.joinToString("\n")
            if(metadata.tags.size>100) failure="Слишком много тегов: сохранение полного набора через эту форму недоступно. Связи не изменены."
            else ready=true
        } catch(c: CancellationException) {throw c} catch(_: Exception) {failure="Не удалось прочитать карточку"}
    }
    val names=tags.lineSequence().map(::catalogName).filter {it.isNotEmpty()}.toList()
    AlertDialog(onDismissRequest=::close,title={Text(when(field) {
        ViewerMetadataField.ALL->"Организация материала";ViewerMetadataField.CATEGORY->"Категория"
        ViewerMetadataField.TAGS->"Теги";ViewerMetadataField.COLLECTIONS->"Коллекции";ViewerMetadataField.PEOPLE->"Люди"
    })},text={Column(Modifier.heightIn(max=500.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        if(!ready && failure==null) Text("Загрузка…")
        if(field==ViewerMetadataField.ALL) OutlinedTextField(title,{title=it.take(250);dirty=true},label={Text("Название")},enabled=ready && !saving,singleLine=true)
        // Existing descriptions remain in DB/search. No separate notes/passport workflow for photos/videos.
        if(field==ViewerMetadataField.ALL && item.kind=="PDF") OutlinedTextField(description,{description=it.take(8000);dirty=true},label={Text("Описание")},minLines=2,maxLines=5,enabled=ready && !saving)
        if(item.kind!="PDF" && field in setOf(ViewerMetadataField.ALL,ViewerMetadataField.CATEGORY)) {
            OutlinedTextField(category,{category=it.take(120);dirty=true},label={Text("Категория")},enabled=ready && !saving,singleLine=true)
            MetadataSuggestions(catalog,"CATEGORY",category,authorized) {category=it;dirty=true}
        }
        if(field in setOf(ViewerMetadataField.ALL,ViewerMetadataField.TAGS)) {
            if(field==ViewerMetadataField.ALL)Text("Теги",style=MaterialTheme.typography.labelLarge)
            TagNameChoices(catalog,names,tagInput,{tagInput=it},ready && !saving,authorized) {updated->
                tags=updated.joinToString("\n");dirty=true
            }
        }
        if(item.kind!="PDF" && field in setOf(ViewerMetadataField.ALL,ViewerMetadataField.COLLECTIONS)) MaterialLinkChoices(catalog,"COLLECTION",collections,authorized,!saving) {collections=it;dirty=true}
        if(item.kind!="PDF" && field in setOf(ViewerMetadataField.ALL,ViewerMetadataField.PEOPLE)) MaterialLinkChoices(catalog,"PERSON",people,authorized,!saving) {people=it;dirty=true}
        failure?.let {Text(it,color=MaterialTheme.colorScheme.error)}
    }},confirmButton={TextButton(enabled=ready && !saving && tagInput.isBlank() && names.size<=100 && names.all {it.length<=120},onClick={
        if(!authorized()) return@TextButton
        saving=true
        scope.launch {try {
            catalog.withTransaction {
                requireCatalogAccess(authorized)
                val current=requireNotNull(catalog.mediaDao().find(item.id));val old=requireNotNull(baseline)
                check(current.trashedAt==null && current.title==old.title && current.description==old.description && current.categoryId==old.categoryId) {"METADATA_CHANGED"}
                catalog.organizationDao().saveMetadata(item.id,title,description,category,names,authorized,knownTagIds=knownTags)
                catalog.relationsDao().applyLinks(listOf(item.id),collections-oldCollections,oldCollections-collections,people-oldPeople,oldPeople-people,authorized)
                requireCatalogAccess(authorized)
            }
            val changed=requireNotNull(catalog.mediaDao().find(item.id));requireCatalogAccess(authorized);onSaved(changed)
        } catch(c: CancellationException) {throw c} catch(_: Exception) {failure="Не удалось сохранить. Возможно, карточка или имя изменились; закройте и откройте её заново."} finally {saving=false}}
    }) {Text("Сохранить")}},dismissButton={TextButton(enabled=!saving,onClick=::close) {Text("Отмена")}})
    if(discard) AlertDialog(onDismissRequest={discard=false},title={Text("Не сохранять изменения?")},
        confirmButton={TextButton(onClick=onClose) {Text("Не сохранять")}},dismissButton={TextButton(onClick={discard=false}) {Text("Продолжить")}})
}

@Composable
private fun MetadataSuggestions(catalog: CatalogDatabase,kind: String,term: String,authorized: ()->Boolean,onSelect: (String)->Unit) {
    var rows by remember(kind,term) {mutableStateOf(emptyList<DirectoryRow>())}
    LaunchedEffect(catalog,kind,term) {
        if(term.isBlank() || !authorized())return@LaunchedEffect
        val flow=if(kind=="TAG") catalog.relationsDao().tagDirectory(catalogKey(term),6,0) else catalog.relationsDao().categoryDirectory(catalogKey(term),6,0)
        flow.collect {if(authorized()) rows=it}
    }
    Column {rows.forEach {row->TextButton(onClick={if(authorized())onSelect(row.name)},contentPadding=PaddingValues(horizontal=4.dp,vertical=0.dp)) {Text(row.name)}}}
}

@Composable
internal fun MaterialLinkChoices(catalog: CatalogDatabase,kind: String,selected: Set<String>,authorized: ()->Boolean,
    enabled: Boolean,onChange: (Set<String>)->Unit) {
    var term by remember(kind) {mutableStateOf("")}
    var rows by remember(kind) {mutableStateOf(emptyList<DirectoryRow>())}
    var create by remember(kind) {mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    var error by remember {mutableStateOf(false)}
    var loaded by remember(kind,term){mutableStateOf(false)}
    LaunchedEffect(kind,term) {
        rows=emptyList()
        if(kind=="TAG" && term.isBlank())return@LaunchedEffect
        try {
            val flow=when(kind){"PERSON"->catalog.relationsDao().people(catalogKey(term),200,0);"TAG"->catalog.relationsDao().tagDirectory(catalogKey(term),8,0);else->catalog.relationsDao().collections(catalogKey(term),200,0)}
            flow.collect {requireCatalogAccess(authorized);rows=it.filter {row->kind!="COLLECTION" || row.kind=="PLAIN"};loaded=true}
        }catch(c: CancellationException){throw c}catch(_: Exception){error=true}
    }
    var selectedNames by remember(kind,selected) {mutableStateOf(emptyList<Pair<String,String>>())}
    LaunchedEffect(kind,selected) {
        try {
            requireCatalogAccess(authorized)
            selectedNames=selected.mapNotNull {id->
                val name=when(kind) {
                    "TAG" -> catalog.relationsDao().tag(id)?.name
                    "PERSON" -> catalog.relationsDao().person(id)?.name
                    else -> catalog.relationsDao().collection(id)?.name
                }
                name?.let{id to it}
            }
            requireCatalogAccess(authorized)
        }catch(c:CancellationException){throw c}catch(_:Exception){error=true}
    }
    TagChips(selectedNames,enabled,authorized,kind){id->onChange(selected-id)}
    OutlinedTextField(term,{term=it.take(120)},placeholder={Text("Поиск")},singleLine=true,
        leadingIcon={Icon(directoryIcon(kind),null)},enabled=enabled,modifier=Modifier.fillMaxWidth())
    Column(Modifier.heightIn(max=220.dp).verticalScroll(rememberScrollState())) {
        rows.filter{it.id !in selected}.forEach {row ->
            ListItem(headlineContent={Text(row.name)},leadingContent={Icon(directoryIcon(kind),null)},
                trailingContent={Icon(Icons.Default.Add,null)},modifier=Modifier.clickable(enabled=enabled){
                    if(authorized()){onChange(selected+row.id);term=""}
                })
        }
    }
    if(loaded && term.isNotBlank() && rows.none {catalogKey(it.name)==catalogKey(term)} &&
        selectedNames.none {catalogKey(it.second)==catalogKey(term)})TextButton(enabled=enabled,onClick={create=true}) {
        Icon(Icons.Default.Add,null,Modifier.size(18.dp));Text("Создать «$term»")
    }
    if(error) Text("Не удалось загрузить или создать запись",color=MaterialTheme.colorScheme.error)
    if(create) AlertDialog(onDismissRequest={create=false},title={Text("Создать запись?")},text={Text(term)},
        confirmButton={TextButton(onClick={scope.launch {try {
            requireCatalogAccess(authorized);val id=java.util.UUID.randomUUID().toString()
            if(kind=="PERSON")catalog.relationsDao().savePerson(PersonEntity(id,term,catalogKey(term)),emptyList(),emptyList(),authorized)
            else if(kind=="TAG")catalog.relationsDao().saveTag(id,term,emptyList(),emptyList(),authorized)
            else catalog.relationsDao().saveCollection(CollectionEntity(id,term),authorized)
            requireCatalogAccess(authorized);onChange(selected+id);create=false;term=""
        } catch(c: CancellationException) {throw c} catch(_: Exception) {error=true;create=false}}}) {Text("Создать и выбрать")}},
        dismissButton={TextButton(onClick={create=false}) {Text("Отмена")}})
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagChips(entries:List<Pair<String,String>>,enabled:Boolean,authorized:()->Boolean,kind:String="TAG",onRemove:(String)->Unit) {
    if(entries.isNotEmpty())FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        entries.forEach {(id,name)->
            InputChip(selected=true,enabled=enabled,onClick={if(authorized())onRemove(id)},label={Text(name)},
                leadingIcon={Icon(directoryIcon(kind),null,Modifier.size(16.dp))},
                trailingIcon={Icon(Icons.Default.Close,"Убрать",Modifier.size(16.dp))})
        }
    }
}

@Composable
private fun TagNameChoices(catalog:CatalogDatabase,names:List<String>,term:String,onTerm:(String)->Unit,
    enabled:Boolean,authorized:()->Boolean,onChange:(List<String>)->Unit) {
    var rows by remember(term){mutableStateOf(emptyList<DirectoryRow>())}
    var loaded by remember(term){mutableStateOf(false)}
    LaunchedEffect(term) {
        if(term.isBlank())return@LaunchedEffect
        try {
            requireCatalogAccess(authorized)
            delay(180)
            catalog.relationsDao().tagDirectory(catalogKey(term),8,0).collect {
                requireCatalogAccess(authorized);rows=it;loaded=true
            }
        }catch(c:CancellationException){throw c}catch(_:Exception){loaded=false}
    }
    fun add(value:String) {
        if(!enabled || !authorized())return
        val name=catalogName(value)
        if(name.isNotEmpty() && name.length<=120 && names.size<100 && names.none {catalogKey(it)==catalogKey(name)})
            onChange(names+name)
        onTerm("")
    }
    TagChips(names.map {it to it},enabled,authorized){onChange(names-it)}
    OutlinedTextField(term,{onTerm(it.take(120))},singleLine=true,enabled=enabled,
        placeholder={Text("Найти или создать тег")},leadingIcon={Icon(ArcanumTagIcon,null)},
        trailingIcon={if(term.isNotBlank())IconButton(onClick={onTerm("")}){Icon(Icons.Default.Close,"Очистить")}},
        modifier=Modifier.fillMaxWidth())
    if(term.isNotBlank() && loaded) {
        rows.filter {row->names.none {catalogKey(it)==catalogKey(row.name)}}.forEach {row->
            ListItem(headlineContent={Text(row.name)},leadingContent={Icon(ArcanumTagIcon,null)},
                trailingContent={Icon(Icons.Default.Add,null)},modifier=Modifier.clickable(enabled=enabled){add(row.name)})
        }
        if(rows.none {catalogKey(it.name)==catalogKey(term)} && names.none {catalogKey(it)==catalogKey(term)})
            TextButton(enabled=enabled && names.size<100,onClick={add(term)}) {
                Icon(Icons.Default.Add,null);Text("Создать «${catalogName(term)}»")
            }
    }
}

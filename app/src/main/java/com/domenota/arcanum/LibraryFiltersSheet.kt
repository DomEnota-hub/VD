package com.domenota.arcanum

import androidx.compose.foundation.lazy.rememberLazyListState

import androidx.compose.foundation.lazy.items

import androidx.compose.foundation.lazy.LazyColumn

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId

internal fun LibraryQuery.filterCount(): Int=listOf(
    categoryId!=null,collectionId!=null,personId!=null,tagId!=null,includeTags.isNotEmpty(),excludeTags.isNotEmpty(),
    includePeople.isNotEmpty(),excludePeople.isNotEmpty(),addedAfter!=null,addedBefore!=null,sizeMin!=null,sizeMax!=null,
    durationMin!=null,durationMax!=null,onlyFavorite,hasAnnotations,unwatched,withoutCategory,withoutTags).count {it}

/** Context constraints are mandatory, not user-selected filters. Never change the actual query here. */
internal fun LibraryQuery.additionalFilterCount(fixedCategory: String?=null,fixedCollection: String?=null,
    fixedPerson: String?=null,fixedTag: String?=null,fixedWithoutCategory: Boolean=false): Int =
    copy(categoryId=if(fixedCategory!=null)null else categoryId,
        collectionId=if(fixedCollection!=null)null else collectionId,
        personId=if(fixedPerson!=null)null else personId,
        tagId=if(fixedTag!=null)null else tagId,
        withoutCategory=withoutCategory && !fixedWithoutCategory).filterCount()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryFiltersSheet(catalog: CatalogDatabase,current: LibraryQuery,authorized: ()->Boolean,
    fixedCategory: String?,fixedCollection: String?,fixedPerson: String?,fixedTag: String?,
    onClose: ()->Unit,onApply: (LibraryQuery)->Unit,fixedWithoutCategory: Boolean=false) {
    var draft by remember {mutableStateOf(current)}
    fun date(value: Long?)=value?.let {java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toString()}.orEmpty()
    var after by remember {mutableStateOf(date(current.addedAfter))};var before by remember {mutableStateOf(date(current.addedBefore))}
    var minSize by remember {mutableStateOf(current.sizeMin?.div(1024*1024)?.toString().orEmpty())}
    var maxSize by remember {mutableStateOf(current.sizeMax?.div(1024*1024)?.toString().orEmpty())}
    var minDuration by remember {mutableStateOf(current.durationMin?.div(1000)?.toString().orEmpty())}
    var maxDuration by remember {mutableStateOf(current.durationMax?.div(1000)?.toString().orEmpty())}
    var count by remember {mutableStateOf<Int?>(null)};var error by remember {mutableStateOf<String?>(null)}
    fun parsed(): LibraryQuery {
        fun number(text: String,multiplier: Long): Long?=text.takeIf {it.isNotBlank()}?.let {Math.multiplyExact(it.toLong().also {v->require(v>=0)},multiplier)}
        val start=after.takeIf {it.isNotBlank()}?.let {LocalDate.parse(it).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()}
        val end=before.takeIf {it.isNotBlank()}?.let {LocalDate.parse(it).plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()-1}
        return draft.copy(addedAfter=start,addedBefore=end,sizeMin=number(minSize,1024L*1024),sizeMax=number(maxSize,1024L*1024),
            durationMin=number(minDuration,1000),durationMax=number(maxDuration,1000),categoryId=if(fixedWithoutCategory)null else fixedCategory ?: draft.categoryId,
            collectionId=fixedCollection ?: draft.collectionId,personId=fixedPerson ?: draft.personId,tagId=fixedTag ?: draft.tagId,
            withoutCategory=fixedWithoutCategory || draft.withoutCategory)
    }
    LaunchedEffect(draft,after,before,minSize,maxSize,minDuration,maxDuration) {
        count=null;error=null
        try {requireCatalogAccess(authorized);count=catalog.mediaDao().libraryCount(parsed().build(count=true));requireCatalogAccess(authorized)}
        catch(c: CancellationException) {throw c} catch(_: Exception) {error="Проверьте диапазоны и формат даты ГГГГ-ММ-ДД"}
    }
    ProtectedFullscreenWindow(onDismissRequest=onClose) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(12.dp),contentAlignment=Alignment.BottomCenter) {
        Surface(Modifier.widthIn(max=560.dp).fillMaxWidth().heightIn(max=maxHeight),shape=MaterialTheme.shapes.extraLarge) {
        Column(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().padding(top=8.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("Фильтры · ${draft.additionalFilterCount(fixedCategory,fixedCollection,fixedPerson,fixedTag,fixedWithoutCategory)}",style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                IconButton(onClick=onClose){Icon(Icons.Outlined.Close,"Закрыть")}
            }
            Column(Modifier.weight(1f,fill=false).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if(fixedCategory==null && !fixedWithoutCategory) FilterDirectoryChoice(catalog,"CATEGORY",draft.categoryId,authorized) {draft=draft.copy(categoryId=it,withoutCategory=false)}
            if(fixedCollection==null) FilterDirectoryChoice(catalog,"COLLECTION",draft.collectionId,authorized) {draft=draft.copy(collectionId=it)}
            FilterSection("Теги",draft.includeTags.size+draft.excludeTags.size) {
                FilterGroup(catalog,"TAG",draft.includeTags,draft.excludeTags,draft.tagMatch,authorized) {include,exclude,match->draft=draft.copy(includeTags=include,excludeTags=exclude,tagMatch=match,withoutTags=if(include.isNotEmpty())false else draft.withoutTags)}
            }
            FilterSection("Люди",draft.includePeople.size+draft.excludePeople.size) {
                FilterGroup(catalog,"PERSON",draft.includePeople,draft.excludePeople,draft.peopleMatch,authorized) {include,exclude,match->draft=draft.copy(includePeople=include,excludePeople=exclude,peopleMatch=match)}
            }
            FilterSection("Дата добавления",listOf(after,before).count {it.isNotBlank()}) {
                OutlinedTextField(after,{after=it.take(10)},label={Text("С · ГГГГ-ММ-ДД")},singleLine=true)
                OutlinedTextField(before,{before=it.take(10)},label={Text("По · ГГГГ-ММ-ДД")},singleLine=true)
            }
            FilterSection("Размер файла",listOf(minSize,maxSize).count {it.isNotBlank()}) {
                NumericFilter("От, МБ",minSize) {minSize=it};NumericFilter("До, МБ",maxSize) {maxSize=it}
            }
            FilterSection("Длительность",listOf(minDuration,maxDuration).count {it.isNotBlank()}) {
                NumericFilter("От, секунд",minDuration) {minDuration=it};NumericFilter("До, секунд",maxDuration) {maxDuration=it}
            }
            FilterSwitch("Только избранное",draft.onlyFavorite) {draft=draft.copy(onlyFavorite=it)}
            FilterSwitch("Есть закладки",draft.hasAnnotations) {draft=draft.copy(hasAnnotations=it)}
            FilterSwitch("Не просмотрено · видео и PDF",draft.unwatched) {draft=draft.copy(unwatched=it)}
            if(fixedCategory==null && !fixedWithoutCategory) FilterSwitch("Без категории",draft.withoutCategory) {draft=draft.copy(withoutCategory=it,categoryId=if(it)null else draft.categoryId)}
            FilterSwitch("Без тегов",draft.withoutTags) {draft=draft.copy(withoutTags=it,includeTags=if(it)emptySet() else draft.includeTags)}
            error?.let {ErrorNotice(it)}
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                CatalogAction(Icons.Outlined.Refresh,"Сбросить",onClick={
                    draft=LibraryQuery(scope=current.scope,kind=current.kind,text=current.text,sort=current.sort,
                        categoryId=fixedCategory,collectionId=fixedCollection,personId=fixedPerson,tagId=fixedTag,ascending=current.ascending,personLinks=current.personLinks,withoutCategory=fixedWithoutCategory,visualOnly=current.visualOnly,seasonNumber=current.seasonNumber,smartRule=current.smartRule,organizationIssue=current.organizationIssue)
                    after="";before="";minSize="";maxSize="";minDuration="";maxDuration=""
                })
                PrimaryAction(enabled=error==null && count!=null,onClick={if(authorized())onApply(parsed())},modifier=Modifier.weight(1f).testTag("library_filters_apply")) {Text("Показать (${count ?: "…"})")}
            }
        }
        }
        }
    }
}
@Composable
private fun FilterSection(title: String,count: Int,content: @Composable ColumnScope.()->Unit) {
    var expanded by remember {mutableStateOf(false)}
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            TextButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()) {
                Text(title,Modifier.weight(1f))
                if(count>0)Text("$count",color=MaterialTheme.colorScheme.primary)
                Icon(if(expanded)Icons.Default.ExpandLess else Icons.Default.ExpandMore,null)
            }
            if(expanded)content()
        }
    }
}
@Composable private fun NumericFilter(label: String,value: String,onChange: (String)->Unit) {
    OutlinedTextField(value,{onChange(it.filter(Char::isDigit).take(16))},label={Text(label)},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
}
@Composable private fun FilterSwitch(label: String,value: Boolean,onChange: (Boolean)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {Text(label,Modifier.weight(1f));ArcanumSwitch(value,onChange)}
}
@Composable
internal fun FilterDirectoryChoice(catalog: CatalogDatabase,kind: String,selected: String?,authorized: ()->Boolean,direct:Boolean=false,onChange: (String?)->Unit) {
    var expanded by remember {mutableStateOf(direct)};var term by remember {mutableStateOf("")}
    var rows by remember {mutableStateOf(emptyList<DirectoryRow>())}
    var label by remember(selected) {mutableStateOf<String?>(null)}
    LaunchedEffect(selected) {if(selected!=null)label=if(kind=="CATEGORY")catalog.relationsDao().category(selected)?.name else catalog.relationsDao().collection(selected)?.name}
    LaunchedEffect(kind,term) {
        val flow=if(kind=="CATEGORY")catalog.relationsDao().categoryDirectory(catalogKey(term),200,0) else catalog.relationsDao().collections(catalogKey(term),200,0)
        flow.collect {requireCatalogAccess(authorized);rows=it}
    }
    if(!direct)OutlinedButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()) {
        Text((if(kind=="CATEGORY")"Категории" else "Коллекции")+": "+(label ?: "любые"),Modifier.weight(1f))
        Icon(if(expanded)Icons.Default.ExpandLess else Icons.Default.ExpandMore,null)
    }
    if(expanded) {
        OutlinedTextField(term,{term=it.take(120)},singleLine=true,label={Text("Поиск")},trailingIcon={SearchClear(term){term=""}})
        Column(Modifier.heightIn(max=180.dp).verticalScroll(rememberScrollState())) {
            if(!direct)TextButton(onClick={onChange(null);expanded=false}) {Text("Любая")}
            rows.forEach {row->
                TextButton(onClick={if(authorized()){onChange(row.id);if(!direct)expanded=false}},modifier=Modifier.fillMaxWidth()) {
                    if(direct)RadioButton(selected==row.id,onClick=null)
                    Text(row.name,modifier=Modifier.weight(1f))
                }
            }
        }
    }
}
@Composable
private fun FilterGroup(catalog: CatalogDatabase,kind: String,include: Set<String>,exclude: Set<String>,mode: MatchMode,
    authorized: ()->Boolean,onChange: (Set<String>,Set<String>,MatchMode)->Unit) {
    var term by remember {mutableStateOf("")}
    var limit by remember(term){mutableIntStateOf(16)}
    var rows by remember(kind,term) {mutableStateOf(emptyList<DirectoryRow>())}
    var failure by remember(kind,term){mutableStateOf(false)}
    LaunchedEffect(kind,term,limit) {
        try {
            requireCatalogAccess(authorized)
            val flow=if(kind=="TAG")catalog.relationsDao().tagDirectory(catalogKey(term),limit,0) else catalog.relationsDao().people(catalogKey(term),limit,0)
            flow.collect {requireCatalogAccess(authorized);rows=it}
        }catch(c:CancellationException){throw c}catch(_:Exception){failure=true}
    }
    var selectedRows by remember(kind,include,exclude){mutableStateOf(emptyList<Pair<String,String>>())}
    LaunchedEffect(kind,include,exclude) {
        requireCatalogAccess(authorized)
        selectedRows=(include+exclude).mapNotNull {id->
            (if(kind=="TAG")catalog.relationsDao().tag(id)?.name else catalog.relationsDao().person(id)?.name)?.let{id to it}
        }
        requireCatalogAccess(authorized)
    }
    if(selectedRows.isNotEmpty())Column(Modifier.fillMaxWidth().heightIn(max=128.dp).verticalScroll(rememberScrollState())){
        selectedRows.forEach {(id,name)->InputChip(selected=true,onClick={if(authorized())onChange(include-id,exclude-id,mode)},
            label={Text(if(id in exclude)"Не: $name" else name)},leadingIcon={if(kind=="PERSON")PersonPortrait(catalog,id,authorized,Modifier.size(24.dp)) else Icon(directoryIcon(kind),null,Modifier.size(16.dp))},
            trailingIcon={Icon(Icons.Outlined.Close,"Снять фильтр",Modifier.size(16.dp))},
            colors=InputChipDefaults.inputChipColors(selectedLabelColor=if(id in exclude)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary))}
    }
    OutlinedTextField(term,{term=it.take(120)},singleLine=true,modifier=Modifier.fillMaxWidth(),
        placeholder={Text(if(kind=="TAG")"Поиск тегов" else "Поиск людей")},leadingIcon={Icon(Icons.Outlined.Search,null)},trailingIcon={SearchClear(term){term=""}})
    val filterScroll=rememberLazyListState()
    LaunchedEffect(term){filterScroll.scrollToItem(0)}
    val more=rows.size==limit && limit<Int.MAX_VALUE && !failure
    AutoLoadAssignmentTail(filterScroll,rows.size,authorized() && !failure,
        if(more){{limit=(limit.toLong()+16).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}} else null,term)
    LazyColumn(Modifier.heightIn(max=240.dp),state=filterScroll) {
        items(rows,key={it.id}) {row->
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                Row(Modifier.weight(1f).heightIn(min=48.dp).clickable(enabled=authorized()){toggleFilterTag(row.id,include,exclude,false).let{(yes,no)->onChange(yes,no,mode)}},
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    if(kind=="PERSON")PersonPortrait(catalog,row.id,authorized,Modifier.size(36.dp))
                    if(kind!="PERSON" || row.id in include)Icon(if(row.id in include)Icons.Outlined.CheckCircle else directoryIcon(kind),null,
                        tint=if(row.id in include)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(row.name,color=when(row.id){in include->MaterialTheme.colorScheme.primary;in exclude->MaterialTheme.colorScheme.error;else->MaterialTheme.colorScheme.onSurface})
                }
                FilterChip(row.id in exclude,{if(authorized())toggleFilterTag(row.id,include,exclude,true).let{(yes,no)->onChange(yes,no,mode)}},{Text("НЕ")},
                    colors=FilterChipDefaults.filterChipColors(selectedLabelColor=MaterialTheme.colorScheme.error))
            }
        }

        if(failure)item(key="error"){ErrorNotice("Не удалось загрузить")}
        else if(rows.isEmpty() && term.isNotBlank())item(key="empty"){Text("Нет совпадений",style=MaterialTheme.typography.bodySmall)}
    }
    if(include.size>=2)Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        FilterChip(mode==MatchMode.ALL,{if(authorized())onChange(include,exclude,MatchMode.ALL)},{Text("Все выбранные")})
        FilterChip(mode==MatchMode.ANY,{if(authorized())onChange(include,exclude,MatchMode.ANY)},{Text("Любой")})
    }
}

/** A click changes one side only and removes the contradictory state. */
internal fun toggleFilterTag(id:String,include:Set<String>,exclude:Set<String>,negative:Boolean):Pair<Set<String>,Set<String>> =
    if(negative)(include-id) to (if(id in exclude)exclude-id else exclude+id)
    else (if(id in include)include-id else include+id) to (exclude-id)

package com.domenota.arcanum

import androidx.compose.foundation.layout.*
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
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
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
    ModalBottomSheet(onDismissRequest=onClose,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),dragHandle=null) {
        Column(Modifier.fillMaxWidth().heightIn(max=680.dp).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal=16.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().padding(top=8.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("Фильтры · ${draft.additionalFilterCount(fixedCategory,fixedCollection,fixedPerson,fixedTag,fixedWithoutCategory)}",style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                IconButton(onClick=onClose){Icon(Icons.Outlined.Close,"Закрыть")}
            }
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
            error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
            Row {
                CatalogAction(Icons.Outlined.Refresh,"Сбросить",onClick={
                    draft=LibraryQuery(scope=current.scope,kind=current.kind,text=current.text,sort=current.sort,
                        categoryId=fixedCategory,collectionId=fixedCollection,personId=fixedPerson,tagId=fixedTag,ascending=current.ascending,personLinks=current.personLinks,withoutCategory=fixedWithoutCategory,visualOnly=current.visualOnly,seasonNumber=current.seasonNumber)
                    after="";before="";minSize="";maxSize="";minDuration="";maxDuration=""
                })
                Button(enabled=error==null && count!=null,onClick={if(authorized())onApply(parsed())}) {Text("Показать материалы (${count ?: "…"})")}
            }
            Spacer(Modifier.height(24.dp))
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
        OutlinedTextField(term,{term=it.take(120)},singleLine=true,label={Text("Поиск")})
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
    var expanded by remember {mutableStateOf(false)};var term by remember {mutableStateOf("")}
    var rows by remember {mutableStateOf(emptyList<DirectoryRow>())}
    LaunchedEffect(kind,term) {
        if(kind=="TAG" && term.isBlank()){rows=emptyList();return@LaunchedEffect}
        val flow=if(kind=="TAG")catalog.relationsDao().tagDirectory(catalogKey(term),8,0) else catalog.relationsDao().people(catalogKey(term),200,0)
        flow.collect {requireCatalogAccess(authorized);rows=it}
    }
    Row {FilterChip(mode==MatchMode.ALL,{onChange(include,exclude,MatchMode.ALL)},{Text("Все")});Spacer(Modifier.width(6.dp));FilterChip(mode==MatchMode.ANY,{onChange(include,exclude,MatchMode.ANY)},{Text("Любой")})}
    if(kind=="TAG") {
        var selectedRows by remember(include,exclude){mutableStateOf(emptyList<Pair<String,String>>())}
        LaunchedEffect(include,exclude) {
            requireCatalogAccess(authorized)
            selectedRows=(include+exclude).mapNotNull {id->catalog.relationsDao().tag(id)?.let {id to it.name}}
            requireCatalogAccess(authorized)
        }
        selectedRows.forEach {(id,name)->InputChip(selected=true,onClick={if(authorized())onChange(include-id,exclude-id,mode)},
            label={Text(if(id in exclude)"Не: $name" else name)},leadingIcon={Icon(ArcanumTagIcon,null,Modifier.size(16.dp))},
            trailingIcon={Icon(Icons.Outlined.Close,"Снять фильтр",Modifier.size(16.dp))})}
    }
    OutlinedButton(onClick={expanded=!expanded}) {Text("Включить: ${include.size} · исключить: ${exclude.size}")}
    if(expanded) {
        OutlinedTextField(term,{term=it.take(120)},singleLine=true,label={Text("Поиск")})
        Column(Modifier.heightIn(max=240.dp).verticalScroll(rememberScrollState())) {rows.forEach {row->
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(row.name,Modifier.weight(1f))
                Checkbox(row.id in include,{if(authorized())onChange(if(it)include+row.id else include-row.id,exclude-row.id,mode)})
                FilterChip(row.id in exclude,{if(authorized())onChange(include-row.id,if(row.id in exclude)exclude-row.id else exclude+row.id,mode)},{Text("НЕ")})
            }
        }}
    }
}

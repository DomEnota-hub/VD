package com.domenota.arcanum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import com.domenota.arcanum.database.*
import com.domenota.arcanum.pdf.PdfEngine
import kotlinx.coroutines.*

@Composable
internal fun PdfSearchPanel(pdf: NativePdfSession,pages: Int,authorized: ()->Boolean,onGo: (PdfEngine.Match)->Unit) {
    var query by remember {mutableStateOf("")};var rows by remember {mutableStateOf(emptyList<PdfEngine.Match>())}
    var page by remember {mutableIntStateOf(0)};var character by remember {mutableIntStateOf(0)}
    var done by remember {mutableStateOf(false)};var started by remember {mutableStateOf(false)}
    var failed by remember {mutableStateOf(false)};var job by remember {mutableStateOf<Job?>(null)}
    var generation by remember {mutableIntStateOf(0)}
    val scope=rememberCoroutineScope()
    fun search(reset: Boolean) {
        if(!authorized() || query.isBlank() || job?.isActive==true)return
        if(reset){page=0;character=0;rows=emptyList();done=false}
        val text=query;val token=++generation;started=true;failed=false
        job=scope.launch {
            try {
                // One result window, native page/text handle closed after each call.
                var found=emptyList<PdfEngine.Match>()
                while(page<pages && found.size<200) {
                    requireCatalogAccess(authorized)
                    val result=pdf.search(page,text,character,minOf(100,200-found.size))
                    found=found+result.matches
                    if(result.nextCharacter<0){page++;character=0}else character=result.nextCharacter
                    rows=found;yield()
                }
                done=page>=pages
            } catch(c: CancellationException) {throw c} catch(_: Exception) {failed=true} finally {if(generation==token)job=null}
        }
    }
    Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Поиск в документе",style=MaterialTheme.typography.titleLarge)
        OutlinedTextField(query,{generation++;job?.cancel();job=null;query=it.take(200);rows=emptyList();started=false;done=false},singleLine=true,label={Text("Текст")},modifier=Modifier.fillMaxWidth())
        Row {
            CatalogAction(Icons.Outlined.Search,"Найти",enabled=query.isNotBlank() && job?.isActive!=true){search(true)}
            if(job?.isActive==true)CatalogAction(Icons.Outlined.Close,"Остановить"){generation++;job?.cancel();job=null}
            else if(started && !done)CatalogAction(Icons.Outlined.ChevronRight,"Следующие совпадения"){search(false)}
        }
        if(job?.isActive==true)Text("Проверяется страница ${(page+1).coerceAtMost(pages)} из $pages")
        if(started)Text("В текущей выдаче: ${rows.size}")
        if(failed)Text("Поиск остановлен. Можно повторить.",color=MaterialTheme.colorScheme.error)
        if(started && done && rows.isEmpty())Text("Совпадений нет. Если документ является сканом без текстового слоя, поиск недоступен. OCR не применяется.")
        LazyColumn(Modifier.heightIn(max=360.dp)) {items(rows,key={"${it.page}:${it.start}"}) {match->
            ListItem(headlineContent={Text("Страница ${match.page+1}")},supportingContent={Text(match.context,maxLines=3)},
                modifier=Modifier.clickable {if(authorized())onGo(match)})
        }}
    }
}
@Composable
internal fun PdfOutlinePanel(pdf: NativePdfSession,onGo: (Int)->Unit) {
    var rows by remember {mutableStateOf<List<PdfEngine.Outline>?>(null)}
    var error by remember {mutableStateOf(false)}
    LaunchedEffect(pdf) {try {rows=pdf.outline()}catch(c: CancellationException){throw c}catch(_: Exception){error=true}}
    Column(Modifier.padding(16.dp)) {
        Text("Оглавление",style=MaterialTheme.typography.titleLarge)
        if(error)Text("Не удалось прочитать оглавление")
        else if(rows==null)Text("Загрузка…") else if(rows!!.isEmpty())Text("В документе нет оглавления")
        LazyColumn(Modifier.heightIn(max=480.dp)) {items(rows.orEmpty().size) {index->val row=rows!![index]
            TextButton(onClick={onGo(row.page)},modifier=Modifier.padding(start=(row.depth.coerceAtMost(10)*12).dp)) {Text("${row.title} · ${row.page+1}")}
        }}
    }
}
@Composable
internal fun PdfNativeThumbnail(pdf: NativePdfSession,page: Int) {
    var image by remember(pdf,page) {mutableStateOf<android.graphics.Bitmap?>(null)}
    var failed by remember {mutableStateOf(false)}
    LaunchedEffect(pdf,page) {try {image=pdf.page(page,320)}catch(c: CancellationException){throw c}catch(_: Throwable){failed=true}}
    Box(Modifier.fillMaxWidth().height(140.dp),contentAlignment=Alignment.Center) {
        image?.let {Image(it.asImageBitmap(),"Страница ${page+1}",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)}
            ?: Text(if(failed)"Не удалось показать" else "Страница ${page+1}")
    }
}
@Composable
internal fun PdfTextPanel(pdf: NativePdfSession,page: Int) {
    var start by remember(pdf,page) {mutableIntStateOf(0)};var count by remember(pdf,page) {mutableIntStateOf(0)}
    var text by remember(pdf,page) {mutableStateOf("")};var failed by remember {mutableStateOf(false)}
    LaunchedEffect(pdf,page,start) {try {count=pdf.textLength(page);text=pdf.text(page,start,32768)}catch(c: CancellationException){throw c}catch(_: Exception){failed=true}}
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text("Текст страницы ${page+1}",style=MaterialTheme.typography.titleLarge)
        if(failed)Text("Не удалось прочитать текст") else if(count==0)Text("Текстового слоя нет. Распознавание не выполняется.")
        SelectionContainer {Text(text,Modifier.heightIn(max=380.dp).verticalScroll(rememberScrollState()))}
        Row {
            CatalogAction(Icons.Outlined.ChevronLeft,"Предыдущий фрагмент",enabled=start>0){start=(start-32768).coerceAtLeast(0)}
            CatalogAction(Icons.Outlined.ChevronRight,"Следующий фрагмент",enabled=start+32768<count){start+=32768}
        }
        Text("Нажмите и удерживайте текст для выделения и копирования.",style=MaterialTheme.typography.bodySmall)
    }
}
@Composable
internal fun PdfBookmarksPanel(catalog: CatalogDatabase,item: MediaEntity,pages: Int,authorized: ()->Boolean,
    onAdd: ()->Unit,onEdit: (PdfBookmarkEntity)->Unit,onGo: (PdfBookmarkEntity)->Unit) {
    var offset by remember {mutableIntStateOf(0)};var rows by remember {mutableStateOf(emptyList<PdfBookmarkEntity>())}
    var removal by remember {mutableStateOf<PdfBookmarkEntity?>(null)};var error by remember {mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(catalog,item.id,offset) {try {catalog.annotationDao().bookmarkPage(item.id,200,offset).collect {requireCatalogAccess(authorized);rows=it}}catch(c: CancellationException){throw c}catch(_: Exception){error=true}}
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
        Row {Text("Закладки",style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
            if(item.trashedAt==null)CatalogAction(Icons.Outlined.Add,"Добавить",onClick=onAdd)}
        if(rows.isEmpty())Text("Закладок пока нет")
        if(error)Text("Не удалось изменить закладку",color=MaterialTheme.colorScheme.error)
        LazyColumn(Modifier.heightIn(max=420.dp)) {items(rows,key={it.id}) {bookmark->
            Column(Modifier.fillMaxWidth().clickable {if(authorized())onGo(bookmark)}.padding(6.dp)) {
                Text(bookmark.name);Text("Страница ${bookmark.page+1}",style=MaterialTheme.typography.bodySmall)
                if(item.trashedAt==null)Row {
                    CatalogAction(Icons.Outlined.Edit,"Изменить"){onEdit(bookmark)}
                    CatalogAction(if(bookmark.favorite)Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                        if(bookmark.favorite)"Убрать избранное" else "В избранное"){scope.launch {try {catalog.annotationDao().saveBookmark(bookmark.copy(favorite=!bookmark.favorite),pages,authorized)}catch(c: CancellationException){throw c}catch(_: Exception){error=true}}}
                    CatalogAction(Icons.Outlined.DeleteOutline,"Удалить",destructive=true){removal=bookmark}
                }
            }
        }}
        Row {CatalogAction(Icons.Outlined.ChevronLeft,"Предыдущие",enabled=offset>0){offset-=200};CatalogAction(Icons.Outlined.ChevronRight,"Следующие",enabled=rows.size==200){offset+=200}}
    }
    removal?.let {bookmark->AlertDialog(onDismissRequest={removal=null},title={Text("Удалить закладку?")},text={Text("PDF не изменится.")},
        confirmButton={TextButton(onClick={scope.launch {try {catalog.annotationDao().removeAnnotation("PDF",bookmark.id,item.id,authorized);removal=null}catch(c: CancellationException){throw c}catch(_: Exception){error=true}}}) {Text("Удалить")}},
        dismissButton={TextButton(onClick={removal=null}) {Text("Отмена")}})}
}
@Composable
internal fun PdfBookmarkEditor(catalog: CatalogDatabase,bookmark: PdfBookmarkEntity,pages: Int,authorized: ()->Boolean,onClose: ()->Unit) {
    var name by remember(bookmark.id) {mutableStateOf(bookmark.name)}
    var description by remember(bookmark.id) {mutableStateOf(bookmark.description)}
    var tags by remember(bookmark.id) {mutableStateOf("")};var knownTags by remember {mutableStateOf(emptySet<String>())}
    var ready by remember {mutableStateOf(false)};var saving by remember {mutableStateOf(false)};var error by remember {mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    var dirty by remember(bookmark.id) {mutableStateOf(false)}
    var discard by remember(bookmark.id) {mutableStateOf(false)}
    fun close() {if(!saving){if(dirty)discard=true else onClose()}}
    LaunchedEffect(bookmark.id) {
        try {requireCatalogAccess(authorized);knownTags=catalog.annotationDao().bookmarkTagIds(bookmark.id).toSet()
        tags=knownTags.mapNotNull {catalog.relationsDao().tag(it)?.name}.joinToString("\n");ready=true
        }catch(c: CancellationException){throw c}catch(_: Exception){error=true}
    }
    AlertDialog(onDismissRequest=::close,title={Text("Закладка · страница ${bookmark.page+1}")},
        text={Column(Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(name,{name=it.take(250);dirty=true},label={Text("Название")},enabled=!saving,singleLine=true)
            OutlinedTextField(description,{description=it.take(8000);dirty=true},label={Text("Описание")},enabled=!saving,minLines=2,maxLines=5)
            OutlinedTextField(tags,{tags=it.take(12100);dirty=true},label={Text("Теги, каждый с новой строки")},enabled=ready && !saving,minLines=2,maxLines=5)
            if(error)Text("Не удалось сохранить. Проверьте поля и совпадения тегов.",color=MaterialTheme.colorScheme.error)
        }},confirmButton={TextButton(enabled=ready && !saving && name.isNotBlank(),onClick={
            saving=true;scope.launch {try {
                catalog.withTransaction {
                    requireCatalogAccess(authorized)
                    catalog.annotationDao().saveBookmark(bookmark.copy(name=name,description=description),pages,authorized)
                    val chosen=catalog.organizationDao().resolveTags(tags.lineSequence().map(::catalogName).filter {it.isNotEmpty()}.toList(),authorized)
                    chosen.forEach {catalog.annotationDao().addBookmarkTag(BookmarkTagEntity(bookmark.id,it))}
                    (knownTags-chosen).forEach {catalog.annotationDao().removeBookmarkTag(bookmark.id,it)}
                    requireCatalogAccess(authorized)
                };onClose()
            }catch(c: CancellationException){throw c}catch(_: Exception){error=true}finally{saving=false}}
        }) {Text("Сохранить")}},dismissButton={TextButton(enabled=!saving,onClick=::close) {Text("Отмена")}})
    if(discard)DiscardAnnotationDialog(onDiscard=onClose,onContinue={discard=false})
}
@Composable
internal fun DiscardAnnotationDialog(onDiscard: ()->Unit,onContinue: ()->Unit) {
    AlertDialog(onDismissRequest=onContinue,title={Text("Не сохранять изменения?")},
        text={Text("Изменения метки или закладки будут потеряны. Исходный материал не изменится.")},
        confirmButton={TextButton(onClick=onDiscard){Text("Не сохранять")}},
        dismissButton={TextButton(onClick=onContinue){Text("Продолжить редактирование")}})
}

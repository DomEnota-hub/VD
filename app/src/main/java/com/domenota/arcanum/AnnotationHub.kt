package com.domenota.arcanum

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.*

/** Bounded catalog metadata pages. The original is opened only after an explicit row tap. */
@Composable
internal fun AnnotationHub(catalog: CatalogDatabase,authorized: ()->Boolean,modifier: Modifier=Modifier,
    context: LibraryQuery?=null,externalText: String?=null,onShare: ((List<String>)->Unit)?=null,
    personId: String?=null) {
    var typed by remember {mutableStateOf("")};var applied by remember {mutableStateOf("")}
    var favorite by remember {mutableStateOf(false)}
    var sort by remember {mutableStateOf("NEWEST")}
    var offset by remember {mutableIntStateOf(0)};var rows by remember {mutableStateOf(emptyList<AnnotationRow>())}
    var loading by remember {mutableStateOf(false)};var error by remember {mutableStateOf<String?>(null)}
    var current by remember {mutableStateOf<MediaEntity?>(null)}
    var bookmark by remember {mutableStateOf<PdfBookmarkEntity?>(null)}
    var editing by remember {mutableStateOf<MediaEntity?>(null)}
    var removal by remember {mutableStateOf<AnnotationRow?>(null)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(typed) {delay(250);applied=typed}
    val query=remember(externalText,applied,favorite,sort,context,personId) {
        AnnotationQuery("PDF",externalText ?: applied,favorite,personId=personId,sort=sort,context=context)
    }
    LaunchedEffect(query) {offset=0}
    LaunchedEffect(query,offset) {
        loading=true
        try {catalog.annotationDao().rows(query.page(100,offset)).collect {requireCatalogAccess(authorized);rows=it;loading=false}}
        catch(c: CancellationException){throw c}catch(_: Exception){loading=false;error="Не удалось загрузить закладки"}
    }
    fun action(block: suspend ()->Unit) {
        if(!authorized())return
        scope.launch {try {requireCatalogAccess(authorized);block();requireCatalogAccess(authorized)}
            catch(c: CancellationException){throw c}catch(_: Exception){error="Не удалось выполнить действие. Исходный материал не изменён."}}
    }
    fun open(row: AnnotationRow) {action {
        val media=requireNotNull(catalog.mediaDao().find(row.mediaId));check(media.trashedAt==null)
        check(row.kind=="PDF" && media.kind=="PDF")
        val found=requireNotNull(catalog.annotationDao().bookmark(row.id))
        requireCatalogAccess(authorized)
        bookmark=found
        current=media
    }}
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)) {
        if(externalText==null)OutlinedTextField(typed,{typed=it.take(200)},placeholder={Text("Поиск закладок")},leadingIcon={Icon(Icons.Outlined.Search,null)},shape=RoundedCornerShape(13.dp),singleLine=true,modifier=Modifier.fillMaxWidth())
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            FilterChip(selected=favorite,onClick={favorite=!favorite},label={Text("Избранное")})
            var menu by remember {mutableStateOf(false)}
            Box {CatalogAction(Icons.Outlined.Sort,"Порядок"){menu=true}
                DropdownMenu(menu,{menu=false}) {
                    listOf("NEWEST" to "Сначала новые","NAME" to "По названию","MATERIAL" to "По материалу","POSITION" to "По позиции").forEach {(value,label)->
                        DropdownMenuItem(text={Text(label)},onClick={sort=value;menu=false})
                    }
                }
            }
        }
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        else if(rows.isEmpty())ArcanumEmptyState(title=if((externalText ?: applied).isBlank())"Нет закладок" else "Совпадений нет",description="",icon=Icons.Default.BookmarkBorder)
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {items(rows,key={it.kind+":"+it.id}) {row->
            Column(Modifier.fillMaxWidth().padding(vertical=6.dp)) {
                ListItem(headlineContent={Text(row.name)},supportingContent={Column {
                    Text(row.materialTitle)
                    Text("Страница ${row.position+1}")
                    if(row.description.isNotBlank())Text(row.description,maxLines=3)
                }},modifier=Modifier.clickable {open(row)})
                Row {
                    CatalogAction(Icons.Outlined.OpenInNew,"Открыть"){open(row)}
                    CatalogAction(if(row.favorite)Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                        if(row.favorite)"Убрать избранное" else "В избранное"){action {
                        catalog.annotationDao().setBookmarkFavorite(row.id,!row.favorite,authorized)
                    }}
                    CatalogAction(Icons.Outlined.DeleteOutline,"Удалить",destructive=true){removal=row}
                }
                HorizontalDivider()
            }
        }}
        if(offset>0 || rows.size==100) Row {
            CatalogAction(Icons.Outlined.ChevronLeft,"Предыдущие",enabled=offset>0 && !loading){offset=(offset-100).coerceAtLeast(0)}
            Spacer(Modifier.weight(1f))
            CatalogAction(Icons.Outlined.ChevronRight,"Следующие",enabled=rows.size==100 && !loading){offset+=100}
        }
    }
    current?.takeIf {authorized()}?.let {item->
        if(item.kind=="PDF")key(item.id,bookmark?.id) {
            PrivatePdfViewer(item,authorized,onClose={current=null},onInfo={editing=item},catalog=catalog,initialBookmark=bookmark)
        }
    }
    editing?.takeIf {authorized()}?.let {MetadataEditor(it,catalog,authorized,onClose={editing=null},onSaved={changed->current=changed;editing=null})}
    removal?.let {row->AlertDialog(onDismissRequest={removal=null},title={Text("Удалить закладку?")},
        text={Text("Исходный материал останется без изменений.")},confirmButton={TextButton(onClick={action {catalog.annotationDao().removeAnnotation(row.kind,row.id,row.mediaId,authorized);removal=null}}) {Text("Удалить")}},
        dismissButton={TextButton(onClick={removal=null}) {Text("Отмена")}})}
    error?.let {message->AlertDialog(onDismissRequest={error=null},title={Text("Закладки")},text={Text(message)},confirmButton={TextButton(onClick={error=null}) {Text("Понятно")}})}
}

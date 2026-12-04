package com.domenota.arcanum

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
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
    var kind by remember {mutableStateOf("ALL")};var favorite by remember {mutableStateOf(false)}
    var fragments by remember {mutableStateOf(false)};var sort by remember {mutableStateOf("NEWEST")}
    var offset by remember {mutableIntStateOf(0)};var rows by remember {mutableStateOf(emptyList<AnnotationRow>())}
    var loading by remember {mutableStateOf(false)};var error by remember {mutableStateOf<String?>(null)}
    var current by remember {mutableStateOf<MediaEntity?>(null)}
    var videoMarker by remember {mutableStateOf<VideoMarkerEntity?>(null)}
    var bookmark by remember {mutableStateOf<PdfBookmarkEntity?>(null)}
    var editing by remember {mutableStateOf<MediaEntity?>(null)}
    var removal by remember {mutableStateOf<AnnotationRow?>(null)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(typed) {delay(250);applied=typed}
    val query=remember(kind,externalText,applied,favorite,fragments,sort,context,personId) {
        AnnotationQuery(kind,externalText ?: applied,favorite,personId=personId,fragmentsOnly=fragments,sort=sort,context=context)
    }
    LaunchedEffect(query) {offset=0}
    LaunchedEffect(query,offset) {
        loading=true
        try {catalog.annotationDao().rows(query.page(100,offset)).collect {requireCatalogAccess(authorized);rows=it;loading=false}}
        catch(c: CancellationException){throw c}catch(_: Exception){loading=false;error="Не удалось загрузить метки"}
    }
    fun action(block: suspend ()->Unit) {
        if(!authorized())return
        scope.launch {try {requireCatalogAccess(authorized);block();requireCatalogAccess(authorized)}
            catch(c: CancellationException){throw c}catch(_: Exception){error="Не удалось выполнить действие. Исходный материал не изменён."}}
    }
    fun open(row: AnnotationRow) {action {
        val media=requireNotNull(catalog.mediaDao().find(row.mediaId));check(media.trashedAt==null)
        if(row.kind=="VIDEO") {
            val marker=requireNotNull(catalog.annotationDao().marker(row.id));requireCatalogAccess(authorized)
            videoMarker=marker;bookmark=null
        }else {
            val found=requireNotNull(catalog.annotationDao().bookmark(row.id));requireCatalogAccess(authorized)
            bookmark=found;videoMarker=null
        }
        current=media
    }}
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)) {
        if(externalText==null)OutlinedTextField(typed,{typed=it.take(200)},placeholder={Text("Поиск меток и закладок")},leadingIcon={Icon(Icons.Outlined.Search,null)},shape=RoundedCornerShape(13.dp),singleLine=true,modifier=Modifier.fillMaxWidth())
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf("ALL" to "Все","VIDEO" to "Видео","PDF" to "PDF").forEach {(value,label)->
                FilterChip(selected=kind==value,onClick={kind=value;if(value=="PDF")fragments=false},label={Text(label)})
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            FilterChip(selected=favorite,onClick={favorite=!favorite},label={Text("Избранное")})
            if(kind!="PDF")FilterChip(selected=fragments,onClick={fragments=!fragments},label={Text("Фрагменты")})
            var menu by remember {mutableStateOf(false)}
            Box {TextButton(onClick={menu=true}) {Text("Порядок")}
                DropdownMenu(menu,{menu=false}) {
                    listOf("NEWEST" to "Сначала новые","NAME" to "По названию","MATERIAL" to "По материалу","POSITION" to "По позиции").forEach {(value,label)->
                        DropdownMenuItem(text={Text(label)},onClick={sort=value;menu=false})
                    }
                }
            }
        }
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        else if(rows.isEmpty())ArcanumEmptyState(title=if((externalText ?: applied).isBlank())"Меток и закладок пока нет" else "Совпадений нет",description="Отмечайте важные моменты в видео и страницы в PDF.",icon=Icons.Default.BookmarkBorder)
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {items(rows,key={it.kind+":"+it.id}) {row->
            Column(Modifier.fillMaxWidth().padding(vertical=6.dp)) {
                ListItem(headlineContent={Text(row.name)},supportingContent={Column {
                    Text(row.materialTitle)
                    Text(if(row.kind=="VIDEO")timeLabel(row.position)+(row.endMs?.let {" — "+timeLabel(it)} ?: "") else "Страница ${row.position+1}")
                    if(row.description.isNotBlank())Text(row.description,maxLines=3)
                }},modifier=Modifier.clickable {open(row)})
                Row {
                    TextButton(onClick={open(row)}) {Text("Открыть")}
                    TextButton(onClick={action {
                        if(row.kind=="VIDEO")catalog.annotationDao().marker(row.id)?.let {catalog.annotationDao().saveMarker(it.copy(favorite=!it.favorite),authorized)}
                        else catalog.annotationDao().setBookmarkFavorite(row.id,!row.favorite,authorized)
                    }}) {Text(if(row.favorite)"Убрать избранное" else "В избранное")}
                    TextButton(onClick={removal=row}) {Text("Удалить")}
                }
                HorizontalDivider()
            }
        }}
        if(offset>0 || rows.size==100) Row {
            TextButton(enabled=offset>0 && !loading,onClick={offset=(offset-100).coerceAtLeast(0)}) {Text("Предыдущие")}
            Spacer(Modifier.weight(1f))
            TextButton(enabled=rows.size==100 && !loading,onClick={offset+=100}) {Text("Следующие")}
        }
    }
    current?.takeIf {authorized()}?.let {item->
        if(item.kind=="VIDEO")key(item.id,videoMarker?.id) {
            PrivateVideoViewer(item,authorized,onClose={current=null},onInfo={editing=item},onPosition={position,duration->
                if(authorized())action {catalog.mediaDao().saveVideoPosition(item.id,position,duration)}
            },catalog=catalog,initialMarker=videoMarker,onShare=onShare?.let {{it(listOf(item.id))}})
        } else key(item.id,bookmark?.id) {
            PrivatePdfViewer(item,authorized,onClose={current=null},onInfo={editing=item},catalog=catalog,initialBookmark=bookmark)
        }
    }
    editing?.takeIf {authorized()}?.let {MetadataEditor(it,catalog,authorized,onClose={editing=null},onSaved={changed->current=changed;editing=null})}
    removal?.let {row->AlertDialog(onDismissRequest={removal=null},title={Text(if(row.kind=="VIDEO")"Удалить метку?" else "Удалить закладку?")},
        text={Text("Исходный материал останется без изменений.")},confirmButton={TextButton(onClick={action {catalog.annotationDao().removeAnnotation(row.kind,row.id,row.mediaId,authorized);removal=null}}) {Text("Удалить")}},
        dismissButton={TextButton(onClick={removal=null}) {Text("Отмена")}})}
    error?.let {message->AlertDialog(onDismissRequest={error=null},title={Text("Метки и закладки")},text={Text(message)},confirmButton={TextButton(onClick={error=null}) {Text("Понятно")}})}
}

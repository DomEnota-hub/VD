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
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.*

/** Bounded catalog metadata pages. The original is opened only after an explicit row tap. */
@Composable
internal fun AnnotationHub(catalog: CatalogDatabase,authorized: ()->Boolean,modifier: Modifier=Modifier,
    context: LibraryQuery?=null,externalText: String?=null,onShare: ((List<String>)->Unit)?=null,
    personId: String?=null) {
    val navKey="annotations:$context:$personId"
    var typed by rememberNavigationState("$navKey:typed"){""};var applied by rememberNavigationState("$navKey:applied"){""}
    var favorite by rememberNavigationState("$navKey:favorite"){false}
    var sort by rememberNavigationState("$navKey:sort"){"NEWEST"}
    var offset by rememberNavigationState("$navKey:offset"){0};var rows by remember {mutableStateOf(emptyList<AnnotationRow>())}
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
    var previousQuery by rememberNavigationState<AnnotationQuery?>("$navKey:query"){null}
    LaunchedEffect(query) {if(previousQuery!=null && previousQuery!=query)offset=0;previousQuery=query}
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
        if(externalText==null)OutlinedTextField(typed,{typed=it.take(200)},placeholder={Text("Поиск закладок")},leadingIcon={Icon(Icons.Outlined.Search,null)},trailingIcon={SearchClear(typed){typed="";applied="";offset=0}},shape=RoundedCornerShape(13.dp),singleLine=true,modifier=Modifier.fillMaxWidth())
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            FilterChip(selected=favorite,onClick={favorite=!favorite},label={Text("Избранное")})
            var menu by remember {mutableStateOf(false)}
            Box {CatalogAction(Icons.Outlined.Sort,"Порядок"){menu=true}
                ArcanumMenu(menu,{menu=false}) {
                    listOf("NEWEST" to "Сначала новые","NAME" to "По названию","MATERIAL" to "По материалу","POSITION" to "По позиции").forEach {(value,label)->
                        ArcanumMenuRow(label,sort==value,{sort=value;menu=false},{Icon(Icons.Outlined.Sort,null)})
                    }
                }
            }
        }
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        else if(rows.isEmpty())ArcanumEmptyState(title=if((externalText ?: applied).isBlank())"Нет закладок" else "Совпадений нет",description="",icon=Icons.Default.BookmarkBorder)
        if(rows.isNotEmpty())LazyColumn(Modifier.fillMaxWidth().weight(1f),state=rememberedListPosition("$navKey:$query:$offset",!loading)) {items(rows,key={it.kind+":"+it.id}) {row->
            Card(onClick={if(authorized())open(row)},modifier=Modifier.fillMaxWidth().padding(vertical=3.dp)) {
                Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Surface(shape=MaterialTheme.shapes.small,color=MaterialTheme.colorScheme.surfaceVariant) {
                        Box(Modifier.size(44.dp),contentAlignment=Alignment.Center) {
                            Icon(Icons.Outlined.BookmarkBorder,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        Text(row.name,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text(row.materialTitle,style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text("Страница ${row.position+1}",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        if(row.description.isNotBlank())Text(row.description,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
                    }
                    var menu by remember(row.id){mutableStateOf(false)}
                    if(row.favorite)Icon(Icons.Outlined.Favorite,null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.primary)
                    Box {
                        IconButton(onClick={if(authorized())menu=true}){Icon(Icons.Outlined.MoreVert,"Действия")}
                        ArcanumMenu(menu,{menu=false}) {
                            ArcanumMenuAction("Открыть",{menu=false;open(row)},{Icon(Icons.Outlined.OpenInNew,null)})
                            ArcanumMenuAction(if(row.favorite)"Из избранного" else "В избранное",{
                                menu=false;action{catalog.annotationDao().setBookmarkFavorite(row.id,!row.favorite,authorized)}
                            },{Icon(Icons.Outlined.FavoriteBorder,null)})
                            ArcanumMenuAction("Удалить закладку",{menu=false;if(authorized())removal=row},{Icon(Icons.Outlined.DeleteOutline,null,tint=MaterialTheme.colorScheme.error)})
                        }
                    }
                }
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
    removal?.let {row->ArcanumAlertDialog(destructive=true,onDismissRequest={removal=null},title={Text("Удалить закладку?")},
        text={Text("Исходный материал останется без изменений.")},confirmButton={PrimaryAction(destructive=true,onClick={action {catalog.annotationDao().removeAnnotation(row.kind,row.id,row.mediaId,authorized);removal=null}}) {Text("Удалить")}},
        dismissButton={SecondaryAction(onClick={removal=null}) {Text("Отмена")}})}
    val notices=LocalArcanumNotices.current
    error?.let {message->LaunchedEffect(message){notices?.show(message,true);error=null}}
}

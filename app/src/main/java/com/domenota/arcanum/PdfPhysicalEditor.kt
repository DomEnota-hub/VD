package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun movePhysicalPage(pages:List<PdfEditPage>,from:Int,to:Int):List<PdfEditPage>{
    require(from in pages.indices && to in pages.indices)
    if(from==to)return pages
    return pages.toMutableList().apply{add(to,removeAt(from))}
}

/** Physical editing is separate from reversible reading crops and cover edits.
 * Other documents are copied as page objects; their originals are untouched. */
@Composable
internal fun PdfPhysicalEditor(pdf:NativePdfSession,item:MediaEntity,count:Int,catalog:CatalogDatabase,
    authorized:()->Boolean,onClose:()->Unit,onReplace:suspend(PdfPhysicalEditPlan)->Unit,
    onExtract:suspend(PdfPhysicalEditPlan,String)->Unit){
    if(!authorized())return
    val primary=remember(item.id,item.sha256,count){PdfEditSource(item.id,count,requireNotNull(item.sha256))}
    val original=remember(primary){List(count){PdfEditPage(primary.mediaId,it)}}
    var pages by remember(primary){mutableStateOf(original)}
    var sources by remember(primary){mutableStateOf(listOf(primary))}
    var titles by remember(primary){mutableStateOf(mapOf(item.id to item.title))}
    var selected by remember(primary){mutableStateOf(emptySet<PdfEditPage>())}
    var choosing by remember(primary){mutableStateOf(false)}
    var confirm by remember(primary){mutableStateOf(false)}
    var extractDialog by remember(primary){mutableStateOf(false)}
    var extractTitle by remember(primary){mutableStateOf((item.title+" · страницы").take(250))}
    var discard by remember(primary){mutableStateOf(false)}
    var busy by remember(primary){mutableStateOf(false)}
    var error by remember(primary){mutableStateOf<String?>(null)}
    val scope=rememberCoroutineScope()
    val dirty=pages!=original
    val activeSources=pages.map{it.mediaId}.toSet()
    val valid=pages.isNotEmpty() && pages.size<=20000 && pages.any{it.mediaId==item.id}
    fun close(){if(!busy){if(choosing)choosing=false else if(dirty)discard=true else onClose()}}
    if(!confirm && !discard && !extractDialog)AssignmentDialog(onDismissRequest=::close,expanded=true,fullEditor=true,
        title={Row(verticalAlignment=Alignment.CenterVertically){
            Text(if(choosing)"Добавить PDF" else "Изменить файл PDF",Modifier.weight(1f))
            if(!choosing)Text("${pages.size}",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
        }},
        text={
            Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)){
                error?.let{ErrorNotice(it)}
                if(choosing){
                    PdfMergeSourceList(catalog,activeSources,authorized,Modifier.weight(1f)){row->
                        val total=row.pageCount
                        val hash=row.sha256
                        if(total==null || total !in 1..20000 || hash==null || !hash.matches(Regex("[a-f0-9]{64}")) ||
                            sources.count{it.mediaId in activeSources}>=16 || pages.size+total>20000){
                            error="Этот документ нельзя добавить: неизвестные параметры или превышен лимит."
                        }else{
                            val src=PdfEditSource(row.id,total,hash)
                            sources=sources.filterNot{it.mediaId==row.id}+src
                            titles=titles+(row.id to row.title)
                            pages=pages+List(total){PdfEditPage(row.id,it)}
                            error=null;choosing=false
                        }
                    }
                }else{
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically){
                        CatalogAction(Icons.Outlined.Add,"Объединить",enabled=!busy && activeSources.size<16){choosing=true;error=null}
                        CatalogAction(Icons.Outlined.DeleteOutline,"Удалить выбранные",enabled=!busy && selected.isNotEmpty() &&
                            pages.any{it !in selected && it.mediaId==item.id},destructive=true){
                            pages=pages.filterNot{it in selected};selected=emptySet();error=null
                        }
                        CatalogAction(Icons.Outlined.ContentCopy,"Извлечь в новый PDF",enabled=!busy && selected.isNotEmpty() && selected.all{it.mediaId==item.id}){
                            extractDialog=true;error=null
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(enabled=!busy && dirty,onClick={pages=original;sources=listOf(primary);titles=mapOf(item.id to item.title);selected=emptySet();error=null}){
                            Icon(Icons.Outlined.Refresh,"Сбросить")
                        }
                    }
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("${selected.size} / ${pages.size}",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
                        CatalogAction(Icons.Outlined.SelectAll,"Выбрать все страницы",enabled=!busy && selected.size!=pages.size){selected=pages.toSet()}
                        CatalogAction(Icons.Outlined.Close,"Снять выделение",enabled=!busy && selected.isNotEmpty()){selected=emptySet()}
                    }
                    LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        itemsIndexed(pages,key={_,p->p.mediaId+":"+p.originalIndex}){index,p->
                            Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.45f)){
                                Row(Modifier.fillMaxWidth().padding(4.dp),verticalAlignment=Alignment.CenterVertically){
                                    Checkbox(checked=p in selected,enabled=!busy,onCheckedChange={checked->selected=if(checked)selected+p else selected-p})
                                    Box(Modifier.width(42.dp).height(54.dp),contentAlignment=Alignment.Center){
                                        if(p.mediaId==item.id && !busy)PdfNativeThumbnail(pdf,p.originalIndex)
                                        else Icon(Icons.Outlined.PictureAsPdf,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(Modifier.weight(1f).padding(horizontal=6.dp)){
                                        Text(if(index==p.originalIndex && p.mediaId==item.id)"${index+1}" else "${index+1} · стр. ${p.originalIndex+1}",style=MaterialTheme.typography.bodyMedium)
                                        if(p.mediaId!=item.id)Text(titles[p.mediaId].orEmpty(),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(enabled=!busy && index>0,onClick={pages=movePhysicalPage(pages,index,index-1)}){
                                        Icon(Icons.Outlined.KeyboardArrowUp,"Выше")
                                    }
                                    IconButton(enabled=!busy && index<pages.lastIndex,onClick={pages=movePhysicalPage(pages,index,index+1)}){
                                        Icon(Icons.Outlined.KeyboardArrowDown,"Ниже")
                                    }
                                }
                            }
                        }
                    }
                }
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton={PrimaryAction(enabled=!choosing && !busy && dirty && valid,onClick={confirm=true}){Text("Сохранить PDF")}},
        dismissButton={SecondaryAction(enabled=!busy,onClick=::close){Text(if(choosing)"Назад" else "Отмена")}})
    if(confirm)ArcanumAlertDialog(onDismissRequest={confirm=false},title={Text("Сохранить изменённый PDF?")},
        text={Text("Будет заменён текущий файл. Теги и закладки оставшихся страниц сохранятся. Другие PDF не изменятся. Страницы с закладками нельзя удалить.")},
        confirmButton={PrimaryAction(onClick={
            confirm=false;busy=true;error=null
            scope.launch{
                try{
                    val plan=PdfPhysicalEditPlan.create(sources.filter{it.mediaId in activeSources},pages)
                    onReplace(plan)
                }catch(c:CancellationException){throw c}
                catch(e:Exception){error=when(e.message){
                    "PDF_EDIT_BOOKMARK_WOULD_BE_REMOVED"->"На удаляемой странице есть закладка. Восстановите страницу или удалите закладку отдельно."
                    "PDF_EDIT_TRANSFER_PENDING"->"У документа есть незавершённый импорт или экспорт."
                    "PDF_EDIT_UNSUPPORTED_STRUCTURE","PDF_EDIT_SIGNED","PDF_EDIT_ENCRYPTED_OR_SOURCE_COUNT"->"Структура PDF не поддерживает безопасное изменение."
                    else->"Не удалось подтвердить безопасность изменённого PDF. Сохранение отменено."
                }}finally{busy=false}
            }
        }){Text("Сохранить")}},dismissButton={SecondaryAction(onClick={confirm=false}){Text("Отмена")}})
    if(extractDialog)ArcanumAlertDialog(onDismissRequest={extractDialog=false},title={Text("Новый PDF · ${selected.size} стр.")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(extractTitle,{extractTitle=it.take(250)},label={Text("Название")},singleLine=true)
            Text("Выбранные страницы сохранятся в отдельном документе вместе с тегами и их закладками. Исходный PDF не изменится.",style=MaterialTheme.typography.bodySmall)
        }},confirmButton={PrimaryAction(enabled=catalogName(extractTitle).isNotBlank(),onClick={
            val chosen=pages.filter{it in selected && it.mediaId==item.id}
            if(chosen.isNotEmpty()){
                extractDialog=false;busy=true;error=null
                scope.launch{
                    try{onExtract(PdfPhysicalEditPlan.create(listOf(primary),chosen),extractTitle);selected=emptySet()}
                    catch(c:CancellationException){throw c}
                    catch(_:Exception){error="Не удалось безопасно создать новый PDF."}
                    finally{busy=false}
                }
            }
        }){Text("Создать")}},dismissButton={SecondaryAction(onClick={extractDialog=false}){Text("Отмена")}})
    if(discard)DiscardChangesDialog(onDiscard=onClose,onContinue={discard=false})
}

@Composable
private fun PdfMergeSourceList(catalog:CatalogDatabase,excluded:Set<String>,authorized:()->Boolean,modifier:Modifier,
    onSelect:(MediaEntity)->Unit){
    var term by remember{mutableStateOf("")}
    var offset by remember(term){mutableIntStateOf(0)}
    var rows by remember(term,offset){mutableStateOf(emptyList<MediaEntity>())}
    var loading by remember(term,offset){mutableStateOf(true)}
    var failure by remember(term,offset){mutableStateOf(false)}
    LaunchedEffect(term,offset,excluded){
        try{
            loading=true;failure=false;delay(150);requireCatalogAccess(authorized)
            rows=catalog.mediaDao().libraryRows(LibraryQuery(kind=LibraryKind.PDF,text=term).page(50,offset))
            requireCatalogAccess(authorized)
        }catch(c:CancellationException){throw c}catch(_:Exception){failure=true}finally{loading=false}
    }
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)){
        OutlinedTextField(term,{term=it.take(120)},placeholder={Text("Поиск документов")},singleLine=true,modifier=Modifier.fillMaxWidth(),leadingIcon={Icon(Icons.Outlined.Search,null)},trailingIcon={SearchClear(term){term=""}})
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(failure)ErrorNotice("Не удалось загрузить документы")
        LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
            items(rows.filter{it.id !in excluded},key={it.id}){row->
                Card(onClick={if(authorized())onSelect(row)},enabled=row.pageCount!=null && row.sha256!=null){
                    Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically){
                        Icon(Icons.Outlined.PictureAsPdf,null)
                        Column(Modifier.weight(1f).padding(start=8.dp)){
                            Text(row.title,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Text(row.pageCount?.let{"$it стр."} ?: "Количество страниц неизвестно",style=MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Outlined.Add,"Добавить")
                    }
                }
            }
        }
        if(offset>0 || rows.size==50)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
            CatalogAction(Icons.Outlined.ChevronLeft,"Предыдущая страница",enabled=offset>0 && !loading){offset=(offset-50).coerceAtLeast(0)}
            Text("${offset/50+1}",style=MaterialTheme.typography.labelLarge)
            CatalogAction(Icons.Outlined.ChevronRight,"Следующая страница",enabled=rows.size==50 && !loading){offset+=50}
        }
    }
}

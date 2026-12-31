package com.domenota.arcanum

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun PersonExtrasActions(catalog:CatalogDatabase,personId:String,authorized:()->Boolean,compact:Boolean=false) {
    val dao=catalog.personExtrasDao()
    var sources by remember(personId){mutableStateOf(emptyList<PersonSourceEntity>())}
    var tags by remember(personId){mutableStateOf(emptyList<String>())}
    var sourcesReady by remember(personId){mutableStateOf(false)}
    var tagsReady by remember(personId){mutableStateOf(false)}
    var failed by remember(personId){mutableStateOf(false)}
    var panel by remember(personId){mutableStateOf<String?>(null)}
    LaunchedEffect(catalog,personId){
        try {
            requireCatalogAccess(authorized)
            dao.sources(personId).collect{requireCatalogAccess(authorized);sources=it;sourcesReady=true}
        }catch(c:CancellationException){throw c}catch(_:Exception){failed=true}
    }
    LaunchedEffect(catalog,personId){
        try {
            requireCatalogAccess(authorized)
            dao.autoTags(personId).collect{requireCatalogAccess(authorized);tags=it;tagsReady=true}
        }catch(c:CancellationException){throw c}catch(_:Exception){failed=true}
    }
    if(!authorized())return
    Column {
        if (compact) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { panel = "sources" }, enabled = sourcesReady) {
                    Icon(Icons.Outlined.Link, "Источники · ${sources.size}", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { panel = "tags" }, enabled = tagsReady) {
                    Icon(ArcanumTagIcon, "Автотеги · ${tags.size}", tint = MaterialTheme.colorScheme.primary)
                }
            }
        } else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton(onClick={panel="sources"},enabled=sourcesReady,modifier=Modifier.weight(1f).heightIn(min=48.dp),
                shape=RoundedCornerShape(12.dp),contentPadding=PaddingValues(horizontal=8.dp,vertical=6.dp)){
                Icon(Icons.Outlined.Link,null,Modifier.size(20.dp));Spacer(Modifier.width(6.dp))
                Text("Источники · "+sources.size,maxLines=2)
            }
            OutlinedButton(onClick={panel="tags"},enabled=tagsReady,modifier=Modifier.weight(1f).heightIn(min=48.dp),
                shape=RoundedCornerShape(12.dp),contentPadding=PaddingValues(horizontal=8.dp,vertical=6.dp)){
                Icon(ArcanumTagIcon,null,Modifier.size(20.dp));Spacer(Modifier.width(6.dp))
                Text("Автотеги · "+tags.size,maxLines=2)
            }
        }
        if (failed) ErrorNotice("Не удалось загрузить источники или автотеги")
    }
    when(panel){
        "sources"->PersonSourcesDialog(dao,personId,sources,authorized){panel=null}
        "tags"->PersonAutoTagsDialog(catalog,personId,tags.toSet(),authorized){panel=null}
    }
}

@Composable
internal fun PersonSourcesDialog(dao:PersonExtrasDao,personId:String,rows:List<PersonSourceEntity>,authorized:()->Boolean,onClose:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var editing by remember{mutableStateOf(false)}
    var original by remember{mutableStateOf<String?>(null)}
    var title by remember{mutableStateOf("")}
    var url by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var failure by remember{mutableStateOf<String?>(null)}
    var removing by remember{mutableStateOf<PersonSourceEntity?>(null)}
    fun start(row:PersonSourceEntity?){
        if(!authorized() || busy)return
        original=row?.url;title=row?.title.orEmpty();url=row?.url.orEmpty();failure=null;editing=true
    }
    fun closeEdit(){if(!busy){editing=false;failure=null}}
    fun action(block:suspend ()->Unit){
        if(!authorized() || busy)return
        busy=true;failure=null
        scope.launch{try{requireCatalogAccess(authorized);block();requireCatalogAccess(authorized)}
            catch(c:CancellationException){throw c}catch(_:Exception){failure="Не удалось сохранить изменение"}
            finally{busy=false}}
    }
    if(!authorized())return
    when {
        removing!=null -> {
            val row=removing ?: return
            AssignmentDialog(onDismissRequest={if(!busy){removing=null;failure=null}},compact=true,
                title={Text("Удалить источник?")},text={Text(row.title);failure?.let{ErrorNotice(it)}},
                confirmButton={PrimaryAction(enabled=!busy,onClick={action{dao.removeSource(personId,row.url,authorized);removing=null}}){Text("Удалить")}},
                dismissButton={SecondaryAction(enabled=!busy,onClick={removing=null;failure=null}){Text("Отмена")}})
        }
        editing -> AssignmentDialog(onDismissRequest=::closeEdit,compact=true,
            title={Text(if(original==null)"Добавить источник" else "Изменить источник")},
            text={
                OutlinedTextField(title,{title=it.take(120)},label={Text("Название")},singleLine=true,enabled=!busy,modifier=Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(url,{url=it.take(2048)},label={Text("Адрес сайта")},placeholder={Text("https://…")},singleLine=true,enabled=!busy,
                    modifier=Modifier.fillMaxWidth())
                if(url.isNotBlank() && validPersonSourceUrl(url)==null)ErrorNotice("Укажите обычную ссылку HTTP или HTTPS")
                failure?.let{ErrorNotice(it)}
            },confirmButton={PrimaryAction(enabled=!busy && title.isNotBlank() && validPersonSourceUrl(url)!=null,onClick={
                action{dao.saveSource(personId,original,title,url,authorized);editing=false}
            }){Text("Сохранить")}},dismissButton={SecondaryAction(enabled=!busy,onClick=::closeEdit){Text("Отмена")}})
        else -> AssignmentDialog(onDismissRequest={if(!busy)onClose()},expanded=true,
            title={Text("Источники · "+rows.size)},text={
                Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    failure?.let{ErrorNotice(it)}
                    if(rows.isEmpty())Text("Добавьте ссылку на профиль актёра или медиаресурс",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("person_sources_list"),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        items(rows,key={it.url}){row->
                            OutlinedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp)){
                                Row(Modifier.fillMaxWidth().padding(start=10.dp,top=6.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically){
                                    Icon(Icons.Outlined.Link,null,tint=MaterialTheme.colorScheme.primary)
                                    Column(Modifier.weight(1f).padding(start=8.dp)){
                                        Text(row.title,maxLines=2,overflow=TextOverflow.Ellipsis)
                                        Text(row.url,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(enabled=!busy,onClick={
                                        if(authorized())try{
                                            val address=requireNotNull(validPersonSourceUrl(row.url))
                                            context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(address)).addCategory(Intent.CATEGORY_BROWSABLE))
                                        }catch(_:Exception){failure="Не удалось открыть ссылку"}
                                    }){Icon(Icons.Outlined.OpenInNew,"Открыть источник")}
                                    var menu by remember(row.url){mutableStateOf(false)}
                                    Box{
                                        IconButton(enabled=!busy,onClick={if(authorized())menu=true}){Icon(Icons.Outlined.MoreVert,"Действия источника")}
                                        ArcanumMenu(menu,{menu=false}){
                                            ArcanumMenuAction("Изменить",{menu=false;start(row)},{Icon(Icons.Outlined.Edit,null)})
                                            ArcanumMenuAction("Удалить",{menu=false;if(authorized())removing=row},{Icon(Icons.Outlined.DeleteOutline,null,tint=MaterialTheme.colorScheme.error)})
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },confirmButton={PrimaryAction(enabled=!busy,onClick={start(null)}){Icon(Icons.Outlined.Add,null,Modifier.size(18.dp));Spacer(Modifier.width(5.dp));Text("Добавить")}},
            dismissButton={SecondaryAction(enabled=!busy,onClick=onClose){Text("Закрыть")}})
    }
}

@Composable
private fun PersonAutoTagsDialog(catalog:CatalogDatabase,personId:String,current:Set<String>,authorized:()->Boolean,onClose:()->Unit){
    val baseline=remember(personId){current}
    var selected by remember(personId){mutableStateOf(baseline)}
    var applyExisting by remember(personId){mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var creating by remember{mutableStateOf(false)}
    var failure by remember{mutableStateOf<String?>(null)}
    val scope=rememberCoroutineScope()
    val hasNew=(selected-baseline).isNotEmpty()
    if(!authorized())return
    AssignmentDialog(onDismissRequest={if(!busy && !creating)onClose()},expanded=true,
        title={GroupAssignmentTitle("Автотеги",selected.size)},text={
            Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Text("Добавляются при назначении человека. Уже назначенные теги остаются у материалов.",
                    style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                failure?.let{ErrorNotice(it)}
                MaterialLinkChoices(catalog,"TAG",selected,authorized,!busy,allowCreate=true,
                    expandedModifier=Modifier.weight(1f),onCreatingChanged={creating=it}){selected=it}
                if(hasNew)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Checkbox(applyExisting,{applyExisting=it},enabled=!busy)
                    Text("Применить новые теги к существующим материалам",style=MaterialTheme.typography.bodyMedium)
                }
            }
        },confirmButton={PrimaryAction(enabled=!busy && !creating && selected!=baseline,onClick={
            if(authorized()){
                busy=true;failure=null
                scope.launch{try{
                    catalog.personExtrasDao().saveAutoTags(personId,baseline,selected,hasNew && applyExisting,authorized)
                    requireCatalogAccess(authorized);onClose()
                }catch(c:CancellationException){throw c}catch(_:Exception){failure="Не удалось сохранить автотеги. Откройте окно заново."}finally{busy=false}}
            }
        }){Text("Сохранить")}},dismissButton={SecondaryAction(enabled=!busy && !creating,onClick=onClose){Text("Отмена")}})
}

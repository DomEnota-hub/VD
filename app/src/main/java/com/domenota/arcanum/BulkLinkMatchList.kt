package com.domenota.arcanum

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LinkAddressEditor(address:String,separator:String,enabled:Boolean,onAddress:(String)->Unit,
    onSeparator:(String)->Unit,sample:String){
    Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
        Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            OutlinedTextField(address,onAddress,label={Text("Адрес")},placeholder={Text("lalala.boom/shutka")},
                leadingIcon={Icon(Icons.Outlined.Link,null)},singleLine=true,enabled=enabled,
                modifier=Modifier.fillMaxWidth().testTag("link_address"))
            FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                listOf("/" to "/ (авто)","" to "Без символа","_" to "_","-" to "-").forEach{(value,label)->
                    FilterChip(separator==value,{onSeparator(value)},{Text(label)},enabled=enabled,
                        modifier=Modifier.testTag("link_separator_"+if(value.isEmpty())"none" else value))
                }
            }
            Text("Готовая ссылка",style=MaterialTheme.typography.labelMedium)
            val rendered=renderMaterialLink(address,sample,separator)
            Text(rendered ?: "—",color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.bodyMedium,
                modifier=Modifier.testTag("link_rendered"))
        }
    }
}

@Composable
internal fun RuleMatchList(matches:List<MaterialLinkResult>,excluded:Set<String>,draft:MaterialLinkRuleEntity,
    catalog:CatalogDatabase,photos:PrivatePhotos,authorized:()->Boolean,ready:Boolean,enabled:Boolean,draftError:Boolean,
    onExcluded:(Set<String>)->Unit,onOpen:(MediaEntity)->Unit,onClose:()->Unit){
    var term by remember{mutableStateOf("")}
    val eligible=remember(matches){matches.filter{it.candidate.url==null}.map{it.candidate.id}.toSet()}
    val visible=remember(matches,term){matches.filter{term.isBlank() || it.candidate.title.contains(term,true) || it.candidate.originalName.contains(term,true)}}
    val selected=eligible.count{it !in excluded}
    AssignmentDialog(onDismissRequest=onClose,expanded=true,fullEditor=true,title={
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Text("Совпадения",Modifier.weight(1f))
            Text("$selected / ${eligible.size}",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
        }
    },text={
        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)){
            OutlinedTextField(term,{term=it.take(250)},singleLine=true,enabled=enabled,placeholder={Text("Поиск по имени")},
                leadingIcon={Icon(Icons.Outlined.Search,null)},trailingIcon={SearchClear(term){term=""}},modifier=Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text("Исключено: "+eligible.count{it in excluded},Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                CatalogAction(Icons.Outlined.SelectAll,"Выбрать все",enabled=enabled && eligible.isNotEmpty()){onExcluded(excluded-eligible)}
                CatalogAction(Icons.Outlined.Deselect,"Снять выбор",enabled=enabled && eligible.isNotEmpty()){onExcluded(excluded+eligible)}
            }
            if(draftError)ErrorNotice("Не удалось сохранить выбор")
            if(!ready)LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("link_matches_list"),verticalArrangement=Arrangement.spacedBy(5.dp)){
                items(visible,key={it.candidate.id}){row->
                    val id=row.candidate.id
                    val existing=row.candidate.url
                    Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceVariant){
                        Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            LinkMaterialThumb(row.candidate,catalog,photos,authorized,enabled,onOpen)
                            Column(Modifier.weight(1f)){
                                Text(row.candidate.title,style=MaterialTheme.typography.titleSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                                if(row.candidate.originalName!=row.candidate.title)Text(row.candidate.originalName,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall)
                                Text(existing ?: draft.renderLink(row.identifier) ?: "—",maxLines=2,overflow=TextOverflow.Ellipsis,
                                    color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.bodySmall)
                                if(existing!=null)Text("Уже есть ссылка",style=MaterialTheme.typography.labelSmall)
                            }
                            if(existing==null)Checkbox(id !in excluded,{checked->onExcluded(if(checked)excluded-id else excluded+id)},
                                enabled=enabled,modifier=Modifier.testTag("link_match_"+id))
                            else Icon(Icons.Outlined.CheckCircle,"Уже есть ссылка",tint=MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if(visible.isEmpty() && ready)item{Text(if(term.isBlank())"Нет совпадений" else "Ничего не найдено",Modifier.padding(12.dp))}
            }
        }
    },confirmButton={PrimaryAction(onClick=onClose){Text("Готово")}})
}

/** Query and decode only mounted lazy rows; use the existing bounded private cache. */
@Composable
internal fun LinkMaterialThumb(candidate:MaterialLinkCandidate,catalog:CatalogDatabase,photos:PrivatePhotos,
    authorized:()->Boolean,enabled:Boolean,onOpen:(MediaEntity)->Unit){
    var row by remember(candidate.id){mutableStateOf<MediaEntity?>(null)}
    LaunchedEffect(catalog,candidate.id){
        try{
            requireCatalogAccess(authorized)
            val found=catalog.mediaDao().find(candidate.id)?.takeIf{it.trashedAt==null}
            requireCatalogAccess(authorized);row=found
        }catch(c:CancellationException){throw c}catch(_:Exception){row=null}
    }
    val media=row
    Box(Modifier.size(width=84.dp,height=56.dp).clip(RoundedCornerShape(8.dp))
        .clickable(enabled=enabled && media?.kind in setOf("VIDEO","IMAGE"),onClickLabel="Открыть материал"){
            if(authorized() && media!=null)onOpen(media)
        },contentAlignment=Alignment.Center){
        if(media!=null && authorized())PrivateMediaThumbnail(media,photos,ContentScale.Crop){}
        else Icon(if(candidate.kind=="VIDEO")Icons.Outlined.VideoLibrary else if(candidate.kind=="PDF")Icons.Outlined.PictureAsPdf else Icons.Outlined.Image,
            null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun LinkMaterialPreview(item:MediaEntity,catalog:CatalogDatabase,photos:PrivatePhotos,authorized:()->Boolean,onClose:()->Unit){
    if(!authorized())return
    ArcanumMediaViewer(item,listOf(item),photos,catalog,authorized,onBack=onClose,onShare=null,onFavorite=null,
        onTrash=null,onMetadata=null,onSelect={},onPosition={_,_->},playOnOpen=item.kind=="VIDEO")
}

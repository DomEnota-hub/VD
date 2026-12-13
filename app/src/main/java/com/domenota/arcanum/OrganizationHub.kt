package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*

private fun OrganizationIssue.label()=when(this){
    OrganizationIssue.WITHOUT_TAGS->"Без тегов"
    OrganizationIssue.WITHOUT_PEOPLE->"Без актёров"
    OrganizationIssue.WITHOUT_CATEGORY->"Без категории"
    OrganizationIssue.DUPLICATES->"Возможные дубликаты"
    OrganizationIssue.INCOMPLETE->"Без названия"
}
@Composable
internal fun OrganizationHub(catalog:CatalogDatabase,authorized:()->Boolean,modifier:Modifier=Modifier,
    onExport:((List<String>)->Unit)?=null,onShare:((List<String>)->Unit)?=null,onExportSelection:((String,Boolean)->Unit)?=null) {
    if(!authorized())return
    var selected by remember{mutableStateOf<OrganizationIssue?>(null)}
    val context=LocalContext.current
    var linksOpen by rememberNavigationState("source-links-open"){BulkLinkDraftStore(context).hasDraft()}
    var integrityOpen by remember { mutableStateOf(false) }
    HideRootChrome(selected!=null || linksOpen || integrityOpen)
    if(integrityOpen){
        VideoIntegrityScreen(catalog,authorized,modifier,onClose={integrityOpen=false})
        return
    }
    if(linksOpen){
        BulkMaterialLinksScreen(catalog,authorized,modifier,onClose={linksOpen=false})
        return
    }
    val issue=selected
    BackHandler(issue!=null){selected=null}
    if(issue!=null)Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)){
        if(LocalRootChrome.current?.selecting!=true)Row(verticalAlignment=Alignment.CenterVertically){
            IconButton(onClick={selected=null}){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад")}
            Text(issue.label(),style=MaterialTheme.typography.titleLarge)
        }
        key(issue){LibraryBrowser(catalog,LibraryScope.ALL,authorized,Modifier.weight(1f),
            onExport=onExport,onShare=onShare,onExportSelection=onExportSelection,
            fixedContextId="organization:"+issue.name,fixedIssue=issue)}
    }else LazyColumn(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
        item(key="video_integrity"){
            Card(onClick={if(authorized())integrityOpen=true}){
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp),
                    horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
                    Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.primaryContainer){
                        Box(Modifier.size(40.dp),contentAlignment=Alignment.Center){
                            Icon(Icons.Outlined.VerifiedUser,null,tint=MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    Text("Целостность видео",Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge)
                    Icon(Icons.Outlined.ChevronRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(20.dp))
                }
            }
        }
        item(key="bulk_source_links"){
            val missing by remember(catalog){catalog.materialLinks().observeMissingCount()}.collectAsState(null)
            Card(onClick={if(authorized())linksOpen=true}){
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp),
                    horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
                    Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.primaryContainer){
                        Box(Modifier.size(40.dp),contentAlignment=Alignment.Center){
                            Icon(Icons.Outlined.Link,null,tint=MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    Text("Массовое присвоение ссылок",Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge,maxLines=2)
                    CatalogCountBadge(missing)
                    Icon(Icons.Outlined.ChevronRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(20.dp))
                }
            }
        }
        items(OrganizationIssue.entries){entry->
            val count=CatalogRuleCount(catalog,LibraryQuery(organizationIssue=entry),authorized)
            Card(onClick={if(authorized())selected=entry}){
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
                    Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.primaryContainer){
                        Box(Modifier.size(40.dp),contentAlignment=Alignment.Center){
                            Icon(when(entry){
                                OrganizationIssue.WITHOUT_TAGS->ArcanumTagIcon
                                OrganizationIssue.WITHOUT_PEOPLE->Icons.Outlined.People
                                OrganizationIssue.WITHOUT_CATEGORY->Icons.Outlined.Folder
                                OrganizationIssue.DUPLICATES->Icons.Outlined.ContentCopy
                                OrganizationIssue.INCOMPLETE->Icons.Outlined.Description
                            },null,tint=MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    Text(entry.label(),Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge,maxLines=2)
                    CatalogCountBadge(count)
                    Icon(Icons.Outlined.ChevronRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(20.dp))
                }
            }
        }
    }
}

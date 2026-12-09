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
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*

private fun OrganizationIssue.label()=when(this){
    OrganizationIssue.WITHOUT_TAGS->"Без тегов"
    OrganizationIssue.WITHOUT_CATEGORY->"Без категории"
    OrganizationIssue.DUPLICATES->"Дубликаты"
    OrganizationIssue.INCOMPLETE->"Незаполненные данные"
}
private fun OrganizationIssue.detail()=when(this){
    OrganizationIssue.WITHOUT_TAGS->"Нет назначенных тегов"
    OrganizationIssue.WITHOUT_CATEGORY->"Фото и видео без категории"
    OrganizationIssue.DUPLICATES->"Совпадают сохранённые хеш и размер"
    OrganizationIssue.INCOMPLETE->"Без названия или описания"
}
@Composable
internal fun OrganizationHub(catalog:CatalogDatabase,authorized:()->Boolean,modifier:Modifier=Modifier,
    onExport:((List<String>)->Unit)?=null,onShare:((List<String>)->Unit)?=null,onExportSelection:((String,Boolean)->Unit)?=null) {
    if(!authorized())return
    var selected by remember{mutableStateOf<OrganizationIssue?>(null)}
    HideRootChrome(selected!=null)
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
        items(OrganizationIssue.entries){entry->
            val count=CatalogRuleCount(catalog,LibraryQuery(organizationIssue=entry),authorized)
            Card(onClick={if(authorized())selected=entry}){
                Row(Modifier.fillMaxWidth().padding(12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
                    Icon(when(entry){
                        OrganizationIssue.WITHOUT_TAGS->ArcanumTagIcon
                        OrganizationIssue.WITHOUT_CATEGORY->Icons.Outlined.Folder
                        OrganizationIssue.DUPLICATES->Icons.Outlined.ContentCopy
                        OrganizationIssue.INCOMPLETE->Icons.Outlined.Description
                    },null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(28.dp))
                    Column(Modifier.weight(1f)){
                        Text(entry.label(),style=MaterialTheme.typography.titleMedium)
                        Text(entry.detail(),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(count?.toString() ?: "—",color=MaterialTheme.colorScheme.primary)
                    Icon(Icons.Outlined.ChevronRight,null)
                }
            }
        }
    }
}

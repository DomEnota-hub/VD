package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*

internal data class FileRelationTarget(val kind:String,val id:String,val name:String,val warning:Boolean=false)
internal data class FileRelationGroup(val field:ViewerMetadataField,val targets:List<FileRelationTarget>)
internal val LocalFileRelationNavigation=compositionLocalOf<((FileRelationTarget)->Unit)?>{null}

internal suspend fun loadFileRelationGroups(catalog:CatalogDatabase,item:MediaEntity,authorized:()->Boolean):List<FileRelationGroup>{
    requireCatalogAccess(authorized)
    val dao=catalog.relationsDao()
    val people=dao.materialPeople(item.id).map{FileRelationTarget("PERSON",it.id,it.name)}
    val tags=dao.materialTags(item.id).map{FileRelationTarget("TAG",it.id,it.name,it.warning)}
    val category=item.categoryId?.let{dao.category(it)}?.let{listOf(FileRelationTarget("CATEGORY",it.id,it.name))}.orEmpty()
    val collections=dao.materialCollections(item.id).map{FileRelationTarget("COLLECTION",it.id,it.name)}
    requireCatalogAccess(authorized)
    return listOf(FileRelationGroup(ViewerMetadataField.TAGS,tags),FileRelationGroup(ViewerMetadataField.PEOPLE,people),
        FileRelationGroup(ViewerMetadataField.CATEGORY,category),FileRelationGroup(ViewerMetadataField.COLLECTIONS,collections)).filter{it.targets.isNotEmpty()}
}
internal suspend fun resolveFileRelation(catalog:CatalogDatabase,target:FileRelationTarget,authorized:()->Boolean):DirectoryRow?{
    requireCatalogAccess(authorized)
    val dao=catalog.relationsDao()
    val row=when(target.kind){
        "PERSON"->dao.person(target.id)?.let{DirectoryRow(it.id,it.name,0)}
        "TAG"->dao.tag(target.id)?.let{DirectoryRow(it.id,it.name,0,warning=it.warning)}
        "CATEGORY"->dao.category(target.id)?.let{DirectoryRow(it.id,it.name,0)}
        "COLLECTION"->dao.collection(target.id)?.let{DirectoryRow(it.id,it.name,0,it.kind,it.description)}
        else->null
    } ?: return null
    val query=when(target.kind){
        "PERSON"->LibraryQuery(personId=row.id)
        "TAG"->LibraryQuery(tagId=row.id)
        "CATEGORY"->LibraryQuery(categoryId=row.id)
        else->LibraryQuery(collectionId=row.id)
    }
    val count=catalog.mediaDao().libraryCount(query.build(true))
    requireCatalogAccess(authorized)
    return row.copy(count=count)
}
@Composable
internal fun FileRelationRows(
    targets: List<FileRelationTarget>,
    enabled: Boolean,
    leading: (@Composable (FileRelationTarget) -> Unit)? = null,
    onOpen: (FileRelationTarget) -> Unit,
) {
    Column(Modifier.fillMaxWidth()){
        targets.forEach{target->
            val warning = warningTagBorder(target.warning)
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp).warningTagIdentity(target.id,target.warning)
                .then(if (warning != null) Modifier.padding(vertical=2.dp)
                    .border(warning,MaterialTheme.shapes.small) else Modifier)
                .clickable(enabled=enabled){onOpen(target)}
                .testTag("file_relation_"+target.kind+"_"+target.id).padding(horizontal=if(target.warning)8.dp else 0.dp,vertical=4.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                leading?.invoke(target)
                Text(target.name,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,
                    color=if(enabled)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                if(enabled)Icon(Icons.Outlined.ChevronRight,null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.primary)
            }
        }
    }
}

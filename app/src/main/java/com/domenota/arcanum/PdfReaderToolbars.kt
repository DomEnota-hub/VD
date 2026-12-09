package com.domenota.arcanum

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val pdfToolbarShape=RoundedCornerShape(14.dp)

@Composable
private fun PdfToolbarAction(icon:ImageVector,label:String,modifier:Modifier=Modifier,
    active:Boolean?=null,enabled:Boolean=true,visibleLabel:String?=null,count:Int=0,
    onClick:()->Unit){
    val colors=MaterialTheme.colorScheme
    val tint=when{!enabled->colors.onSurface.copy(alpha=.38f);active==true->colors.primary;else->colors.onSurface}
    Row(modifier.heightIn(min=48.dp).clip(RoundedCornerShape(10.dp))
        .semantics(mergeDescendants=true){
            contentDescription=label
            if(active!=null)selected=active
            if(count>0)stateDescription="Скрыто: $count"
        }.clickable(enabled=enabled,role=Role.Button,onClick=onClick)
        .padding(horizontal=4.dp),
        horizontalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterHorizontally),
        verticalAlignment=Alignment.CenterVertically){
        Icon(icon,null,Modifier.size(24.dp),tint=tint)
        if(visibleLabel!=null)Text(visibleLabel,maxLines=1,overflow=TextOverflow.Ellipsis,
            color=tint,style=MaterialTheme.typography.labelLarge)
        if(count>0)Text(count.toString(),maxLines=1,overflow=TextOverflow.Ellipsis,
            color=if(enabled)colors.primary else tint,style=MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun PdfToolbarDivider(){
    Box(Modifier.width(1.dp).height(24.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

@Composable
internal fun PdfEditingToolbar(horizontalLocked:Boolean,hasCrop:Boolean,hiddenCount:Int,
    editorEnabled:Boolean,onLock:()->Unit,onEditor:()->Unit,onPages:()->Unit,
    modifier:Modifier=Modifier){
    Row(modifier.fillMaxWidth().clip(pdfToolbarShape).background(MaterialTheme.colorScheme.surfaceVariant),
        verticalAlignment=Alignment.CenterVertically){
        PdfToolbarAction(if(horizontalLocked)Icons.Outlined.Lock else Icons.Outlined.LockOpen,
            "Фиксация X",Modifier.weight(1f),active=horizontalLocked,onClick=onLock)
        PdfToolbarDivider()
        PdfToolbarAction(Icons.Outlined.Crop,"Редактор",Modifier.weight(2f),active=hasCrop,
            enabled=editorEnabled,visibleLabel="Редактор",onClick=onEditor)
        PdfToolbarDivider()
        PdfToolbarAction(Icons.Outlined.Layers,"Страницы",Modifier.weight(1.25f),
            enabled=editorEnabled,count=hiddenCount,onClick=onPages)
    }
}

@Composable
internal fun PdfReadingToolbar(horizontal:Boolean,night:Boolean,rotation:Int,selectingText:Boolean,
    enabled:Boolean,bookmarksEnabled:Boolean,onDirection:()->Unit,onNight:()->Unit,onRotate:()->Unit,
    onOutline:()->Unit,onThumbnails:()->Unit,onBookmarks:()->Unit,onText:()->Unit,
    modifier:Modifier=Modifier){
    val display:@Composable RowScope.()->Unit={
        PdfToolbarAction(Icons.Default.SwapHoriz,"Вертикально / горизонтально",Modifier.weight(1f),active=horizontal,enabled=enabled,onClick=onDirection)
        PdfToolbarAction(Icons.Default.DarkMode,"Ночной / оригинальный режим",Modifier.weight(1f),active=night,enabled=enabled,onClick=onNight)
        PdfToolbarAction(Icons.Default.RotateRight,"Повернуть",Modifier.weight(1f),active=rotation!=0,enabled=enabled,onClick=onRotate)
    }
    val navigation:@Composable RowScope.()->Unit={
        PdfToolbarAction(Icons.Default.List,"Оглавление",Modifier.weight(1f),enabled=enabled,onClick=onOutline)
        PdfToolbarAction(Icons.Default.GridView,"Миниатюры страниц",Modifier.weight(1f),enabled=enabled,onClick=onThumbnails)
        PdfToolbarAction(Icons.Default.Bookmarks,"Закладки",Modifier.weight(1f),enabled=enabled && bookmarksEnabled,onClick=onBookmarks)
        PdfToolbarAction(Icons.Default.TextFields,"Выделить текст на странице",Modifier.weight(1f),active=selectingText,enabled=enabled,onClick=onText)
    }
    BoxWithConstraints(modifier.fillMaxWidth().clip(pdfToolbarShape).background(MaterialTheme.colorScheme.surfaceVariant)){
        if(maxWidth>=337.dp){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Row(Modifier.weight(3f),verticalAlignment=Alignment.CenterVertically,content=display)
                PdfToolbarDivider()
                Row(Modifier.weight(4f),verticalAlignment=Alignment.CenterVertically,content=navigation)
            }
        }else{
            // Keep every target at least 48dp wide on narrow phones rather than
            // squeezing seven actions into a row or hiding actions off-screen.
            Column(Modifier.fillMaxWidth()){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,content=display)
                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,content=navigation)
            }
        }
    }
}

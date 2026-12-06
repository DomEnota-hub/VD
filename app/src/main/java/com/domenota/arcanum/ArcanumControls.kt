package com.domenota.arcanum

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun ArcanumSwitch(checked:Boolean,onCheckedChange:((Boolean)->Unit)?,
    modifier:Modifier=Modifier,enabled:Boolean=true) {
    Switch(checked,onCheckedChange,modifier=modifier,enabled=enabled,colors=SwitchDefaults.colors(
        checkedThumbColor=Color(0xFF101010),checkedTrackColor=Color(0xFFFFC000),
        checkedBorderColor=Color(0xFFFFC000),uncheckedThumbColor=Color(0xFFAAAAAA),
        uncheckedTrackColor=Color(0xFF494949),uncheckedBorderColor=Color(0xFF626262),
        disabledCheckedThumbColor=Color(0xFF303030),disabledCheckedTrackColor=Color(0xFF76642E),
        disabledCheckedBorderColor=Color(0xFF76642E),disabledUncheckedThumbColor=Color(0xFF626262),
        disabledUncheckedTrackColor=Color(0xFF303030),disabledUncheckedBorderColor=Color(0xFF424242)))
}

/** Option A: one vertical list, rounded selection, gold glyph/text/check. */
@Composable
internal fun ArcanumMenu(expanded:Boolean,onDismissRequest:()->Unit,
    content:@Composable ColumnScope.()->Unit) {
    DropdownMenu(expanded,onDismissRequest,modifier=Modifier.widthIn(min=180.dp,max=320.dp)) {
        Column(Modifier.padding(horizontal=6.dp),verticalArrangement=Arrangement.spacedBy(3.dp),content=content)
    }
}

@Composable
internal fun ArcanumMenuRow(label:String,selected:Boolean,onClick:()->Unit,
    leading:@Composable ()->Unit,enabled:Boolean=true,choice:Boolean=true,showLeading:Boolean=true) {
    val tint=if(selected)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
        .background(if(selected)Color(0xFF39331F) else Color.Transparent)
        .then(if(choice)Modifier.semantics{this.selected=selected} else Modifier)
        .clickable(enabled=enabled,role=if(choice)Role.RadioButton else Role.Button,onClick=onClick)
        .heightIn(min=48.dp).padding(horizontal=12.dp,vertical=8.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        if(showLeading)CompositionLocalProvider(LocalContentColor provides tint){Box(Modifier.size(24.dp),contentAlignment=Alignment.Center){leading()}}
        Text(label,Modifier.weight(1f),color=if(enabled)tint else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyMedium)
        Box(Modifier.size(20.dp),contentAlignment=Alignment.Center) {
            if(selected)Icon(Icons.Outlined.Check,null,tint=tint,modifier=Modifier.size(20.dp))
        }
    }
}

/** Real miniature 2/3/4-column grids or a large feed, not one reused glyph. */
@Composable
internal fun GridModeGlyph(columns:Int,modifier:Modifier=Modifier.size(24.dp)) {
    val tint=LocalContentColor.current
    Canvas(modifier) {
        val n=columns.coerceIn(1,4)
        val gap=size.width*.09f
        val rows=2
        val w=(size.width-gap*(n-1))/n
        val h=(size.height-gap)/rows
        for(y in 0 until rows)for(x in 0 until n) {
            drawRoundRect(tint,topLeft=Offset(x*(w+gap),y*(h+gap)),size=Size(w,h),
                cornerRadius=CornerRadius(size.width*.045f))
        }
    }
}

@Composable
internal fun ArcanumMenuAction(label:String,onClick:()->Unit,leading:@Composable ()->Unit,enabled:Boolean=true) {
    ArcanumMenuRow(label,false,onClick,leading,enabled,choice=false)
}

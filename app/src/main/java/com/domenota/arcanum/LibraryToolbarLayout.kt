package com.domenota.arcanum

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp

/** First child is the type selector; every other child is one action.
 * The layout itself allocates the complete band, not Material icon-button insets. */
@Composable
internal fun LibraryToolbarLayout(modifier:Modifier=Modifier,content:@Composable ()->Unit){
    Layout(content=content,modifier=modifier.fillMaxWidth()){measurables,constraints->
        val width=constraints.maxWidth
        val height=52.dp.roundToPx()
        val minAction=48.dp.roundToPx()
        val minType=80.dp.roundToPx()
        val count=(measurables.size-1).coerceAtLeast(0)
        val rows=mutableListOf<List<Int>>()
        val widths=IntArray(measurables.size)
        fun distribute(indices:List<Int>,available:Int){
            if(indices.isEmpty())return
            indices.forEachIndexed{i,index->widths[index]=available/indices.size+if(i<available%indices.size)1 else 0}
        }
        if(measurables.isNotEmpty()){
            if(count==0){widths[0]=width;rows.add(listOf(0))}
            else if(width>=minType+count*minAction){
                val typeWidth=(width*1.6f/(count+1.6f)).toInt().coerceIn(minType,width-count*minAction)
                widths[0]=typeWidth
                distribute((1..count).toList(),width-typeWidth)
                rows.add((0..count).toList())
            }else{
                widths[0]=width;rows.add(listOf(0))
                for(indices in (1..count).toList().chunked((width/minAction).coerceAtLeast(1))){
                    distribute(indices,width);rows.add(indices)
                }
            }
        }
        val placeables=measurables.mapIndexed{i,m->m.measure(Constraints.fixed(widths[i],height))}
        layout(width,constraints.constrainHeight(rows.size*height)){
            rows.forEachIndexed{row,indices->
                var x=0
                for(i in indices){placeables[i].placeRelative(x,row*height);x+=widths[i]}
            }
        }
    }
}

@Composable
internal fun LibraryToolbarTap(label:String,enabled:Boolean=true,onClick:()->Unit,
    content:@Composable BoxScope.()->Unit){
    Box(Modifier.fillMaxSize().semantics(mergeDescendants=true){contentDescription=label}
        .clickable(enabled=enabled,role=Role.Button,onClick=onClick),
        contentAlignment=Alignment.Center,content=content)
}

@Composable
internal fun LibraryToolbarIcon(icon:ImageVector,label:String,enabled:Boolean=true,active:Boolean=false,onClick:()->Unit){
    LibraryToolbarTap(label,enabled,onClick){
        Icon(icon,null,Modifier.size(24.dp),tint=when{
            !enabled->MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha=.38f)
            active->MaterialTheme.colorScheme.primary
            else->MaterialTheme.colorScheme.onSurfaceVariant
        })
    }
}

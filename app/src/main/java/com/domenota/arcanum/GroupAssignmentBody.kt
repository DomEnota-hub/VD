package com.domenota.arcanum

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.CatalogDatabase

/** Only group assignment opts into the accepted expanded editor components. */
@Composable
internal fun GroupAssignmentTitle(title:String,count:Int){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Text(title,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
        Text("Выбрано: $count",style=MaterialTheme.typography.labelMedium,
            color=MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun GroupAssignmentBody(catalog:CatalogDatabase,kind:String,selected:Set<String>,
    authorized:()->Boolean,enabled:Boolean,allowCreate:Boolean,single:Boolean=false,
    header:(@Composable ()->Unit)?=null,onCreatingChanged:(Boolean)->Unit={},
    selectedProvenance:Map<String,String> = emptyMap(),protectedSelected:Set<String> = emptySet(),
    onChange:(Set<String>)->Unit){
    BoxWithConstraints(Modifier.fillMaxSize()){
        val orientation=LocalConfiguration.current.orientation
        // Do not relocate the focused search input on every keyboard resize.
        val scrollHeader=remember(orientation){orientation==Configuration.ORIENTATION_LANDSCAPE || maxHeight<220.dp}
        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(6.dp)){
            if(!scrollHeader)header?.invoke()
            MaterialLinkChoices(catalog,kind,selected,authorized,enabled,
                allowCreate=allowCreate,single=single,expandedModifier=Modifier.weight(1f),
                listHeader=if(scrollHeader)header else null,searchInList=scrollHeader,
                onCreatingChanged=onCreatingChanged,selectedProvenance=selectedProvenance,protectedSelected=protectedSelected,onChange=onChange)
        }
    }
}

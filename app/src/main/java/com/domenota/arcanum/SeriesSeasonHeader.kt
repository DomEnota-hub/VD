package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException

@Composable
internal fun SeriesSeasonHeader(catalog:CatalogDatabase,group:DirectoryRow,authorized:()->Boolean,season:Int?,onSeason:(Int?)->Unit){
    var seasons by remember(group.id){mutableStateOf(emptyList<Int>())}
    var menu by remember{mutableStateOf(false)}
    LaunchedEffect(group.id,group.count){
        try {
            requireCatalogAccess(authorized)
            seasons=catalog.relationsDao().seriesSeasonNumbers(group.id)
            requireCatalogAccess(authorized)
        }catch(c:CancellationException){throw c}catch(_:Exception){seasons=emptyList()}
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text("${seasons.size} сезонов · ${group.count} материалов",style=MaterialTheme.typography.bodySmall,modifier=Modifier.weight(1f))
        Box{
            TextButton(onClick={menu=true}){Text(season?.let{"Сезон $it"} ?: "Все сезоны");Icon(Icons.Outlined.ArrowDropDown,null)}
            DropdownMenu(menu,{menu=false}){
                DropdownMenuItem(text={Text("Все сезоны")},onClick={onSeason(null);menu=false})
                seasons.forEach{n->DropdownMenuItem(text={Text("Сезон $n")},onClick={onSeason(n);menu=false})}
            }
        }
    }
}

package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*

@Composable
internal fun SeriesSeasonHeader(catalog:CatalogDatabase,group:DirectoryRow,authorized:()->Boolean,season:Int?,onSeason:(Int?)->Unit){
    if(!authorized())return
    val dao=catalog.relationsDao()
    val seasons by remember(group.id){dao.seriesSeasonNumbers(group.id)}.collectAsState(emptyList())
    val cycle by remember(group.id){dao.observeCollection(group.id)}.collectAsState(null)
    val sequence=cycle?.cycleLayout=="SEQUENCE"
    val progress by remember(group.id){dao.seriesProgress(group.id)}.collectAsState(SeriesProgress(0,0))
    val first by remember(group.id){dao.collectionCover(group.id)}.collectAsState(null)
    val context=LocalContext.current
    val photos=remember(context,catalog){PrivatePhotos(context,authorized)}
    DisposableEffect(photos){onDispose{photos.clearMemory()}}
    var menu by remember{mutableStateOf(false)}
    val compact = compactLandscapeViewport()
    val cover: @Composable (Modifier) -> Unit = { modifier ->
        Surface(modifier, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
            Box(contentAlignment = Alignment.Center) {
                first?.let { PrivateMediaThumbnail(it, photos, ContentScale.Crop) {} }
                    ?: Icon(Icons.Outlined.VideoLibrary, null)
            }
        }
    }
    val progressDetails: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)) {
            Text(if (sequence) "${progress.episodes} частей" else "${seasons.size} сезонов · ${progress.episodes} серий")
            Text("${progress.watched} из ${progress.episodes} просмотрено", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (progress.episodes > 0) TransferProgressBar(progress.watched.toFloat() / progress.episodes)
        }
    }
    val seasonPicker: @Composable () -> Unit = {
        if (cycle != null && !sequence) Box {
            TextButton(onClick = { menu = true }) {
                Text(season?.let { "Сезон $it" } ?: "Все сезоны"); Icon(Icons.Outlined.ArrowDropDown, null)
            }
            ArcanumMenu(menu, { menu = false }) {
                ArcanumMenuRow("Все сезоны", season == null, { onSeason(null); menu = false }, { Icon(Icons.Outlined.VideoLibrary, null) })
                seasons.forEach { n ->
                    ArcanumMenuRow("Сезон $n", season == n, { onSeason(n); menu = false }, { Icon(Icons.Outlined.VideoLibrary, null) })
                }
            }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        if (compact) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cover(Modifier.size(width = 28.dp, height = 42.dp))
                progressDetails(Modifier.weight(1f))
                seasonPicker()
            }
        } else {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    cover(Modifier.width(96.dp).aspectRatio(2f / 3f))
                    progressDetails(Modifier.weight(1f))
                }
                seasonPicker()
            }
        }
    }
}

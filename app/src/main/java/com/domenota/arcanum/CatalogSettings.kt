package com.domenota.arcanum

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun CatalogSettings(catalog: CatalogDatabase,authorized: ()->Boolean,security: (@Composable ()->Unit)?) {
    var page by remember {mutableStateOf("MAIN")}
    if(page!="MAIN") androidx.activity.compose.BackHandler {page="MAIN"}
    Column(Modifier.fillMaxSize()) {
        if(page!="MAIN")TextButton(onClick={page="MAIN"}) {Text("Назад к настройкам")}
        when(page) {
            "SECURITY" -> security?.invoke()
            "DISPLAY" -> DisplayOptions(authorized)
            "VIDEO" -> VideoOptions(authorized)
            "STORAGE" -> CatalogStorage(catalog,authorized,Modifier.weight(1f))
            else -> Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                if(security!=null)OutlinedButton(onClick={page="SECURITY"},modifier=Modifier.fillMaxWidth()) {Text("Безопасность")}
                listOf("DISPLAY" to "Отображение","VIDEO" to "Видео","STORAGE" to "Хранилище").forEach {(key,label)->
                    OutlinedButton(onClick={page=key},modifier=Modifier.fillMaxWidth()) {Text(label)}
                }
            }
        }
    }
}
@Composable private fun DisplayOptions(authorized: ()->Boolean) {
    val context=LocalContext.current
    val prefs=remember(context) {context.getSharedPreferences("library_display",Context.MODE_PRIVATE)}
    var columns by remember {mutableIntStateOf(prefs.getInt("grid",3).coerceIn(2,4))}
    var feed by remember {mutableStateOf(prefs.getBoolean("feed",false))}
    var labels by remember {mutableStateOf(prefs.getBoolean("labels",false))}
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Размер сетки")
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            (2..4).forEach {n->FilterChip(columns==n,{if(authorized()){columns=n;prefs.edit().putInt("grid",n).apply()}},{Text("$n")})}
        }
        OptionSwitch("Крупная лента",feed) {if(authorized()){feed=it;prefs.edit().putBoolean("feed",it).apply()}}
        OptionSwitch("Показывать названия",labels) {if(authorized()){labels=it;prefs.edit().putBoolean("labels",it).apply()}}
    }
}
@Composable private fun VideoOptions(authorized: ()->Boolean) {
    val context=LocalContext.current
    val prefs=remember(context) {context.getSharedPreferences("viewer_options",Context.MODE_PRIVATE)}
    var next by remember {mutableStateOf(prefs.getBoolean("series_auto_next",true))}
    var seek by remember {mutableIntStateOf(prefs.getInt("seek_seconds",10).let {if(it in listOf(5,10,15,30))it else 10})}
    var hide by remember {mutableIntStateOf(prefs.getInt("hide_seconds",3).let {if(it in listOf(3,5,10))it else 3})}
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        OptionSwitch("Автопереход к следующей серии",next) {if(authorized()){next=it;prefs.edit().putBoolean("series_auto_next",it).apply()}}
        Text("Перемотка, секунд")
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf(5,10,15,30).forEach {n->FilterChip(seek==n,{if(authorized()){seek=n;prefs.edit().putInt("seek_seconds",n).apply()}},{Text("$n")})}
        }
        Text("Скрытие управления, секунд")
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf(3,5,10).forEach {n->FilterChip(hide==n,{if(authorized()){hide=n;prefs.edit().putInt("hide_seconds",n).apply()}},{Text("$n")})}
        }
    }
}
@Composable private fun OptionSwitch(label: String,value: Boolean,onChange: (Boolean)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {Text(label,Modifier.weight(1f));Switch(value,onChange)}
}

/** Read-only catalog accounting. Does not claim bytes were freed or measure untracked staging files. */
@Composable
internal fun CatalogStorage(catalog: CatalogDatabase,authorized: ()->Boolean,modifier: Modifier=Modifier) {
    val context=LocalContext.current
    var rows by remember {mutableStateOf<List<CatalogStorageGroup>?>(null)}
    var free by remember {mutableStateOf<Long?>(null)}
    var failed by remember {mutableStateOf(false)}
    LaunchedEffect(catalog) {
        try {
            requireCatalogAccess(authorized)
            free=withContext(Dispatchers.IO){context.filesDir.usableSpace}
            catalog.trashDao().observeCatalogStorage().collect {requireCatalogAccess(authorized);rows=it}
        }catch(c: CancellationException){throw c}catch(_: Exception){failed=true}
    }
    Column(modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        val groups=rows
        if(failed)Text("Не удалось получить статистику",color=MaterialTheme.colorScheme.error)
        else if(groups==null)Text("Загрузка…")
        else {
            fun size(bytes: Long)=Formatter.formatFileSize(context,bytes)
            val active=groups.filterNot {it.inTrash}
            val trash=groups.filter {it.inTrash}
            Text("Материалы в каталоге",style=MaterialTheme.typography.titleMedium)
            Text(size(groups.sumOf {it.bytes}),style=MaterialTheme.typography.headlineSmall)
            listOf("VIDEO" to "Видео","IMAGE" to "Фото","PDF" to "PDF").forEach {(kind,label)->
                Row(Modifier.fillMaxWidth()) {Text(label,Modifier.weight(1f));Text(size(active.filter {it.kind==kind}.sumOf {it.bytes}))}
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth()) {Text("Корзина",Modifier.weight(1f));Text(size(trash.sumOf {it.bytes}))}
            free?.let {Row(Modifier.fillMaxWidth()) {Text("Свободно на устройстве",Modifier.weight(1f));Text(size(it))}}
            Text("По данным каталога. Временные файлы, кэш и служебные данные не включены.",style=MaterialTheme.typography.bodySmall)
        }
    }
}

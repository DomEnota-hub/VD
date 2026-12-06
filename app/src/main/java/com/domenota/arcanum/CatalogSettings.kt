package com.domenota.arcanum

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.coroutines.launch

@Composable
internal fun CatalogSettings(catalog: CatalogDatabase,authorized: ()->Boolean,security: (@Composable ()->Unit)?,onRequestPermissions: (() -> Unit)?=null) {
    var page by rememberNavigationState("settings:page"){"MAIN"}
    HideRootChrome(page!="MAIN")
    if(page!="MAIN") androidx.activity.compose.BackHandler {page="MAIN"}
    Column(Modifier.fillMaxSize()) {
        if(page!="MAIN") Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick={page="MAIN"}) {Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад к настройкам")}
            Text(when(page) {
                "SECURITY"->"Безопасность";"DISPLAY"->"Отображение";"VIDEO"->"Видео";"STORAGE"->"Хранилище"
                "TRASH"->"Корзина";"TRANSFER"->"Импорт и экспорт";"PHOTO"->"Фото";"PDF"->"PDF"
                "PERMISSIONS"->"Разрешения";"METADATA"->"Метаданные";else->"Настройки"
            },style=MaterialTheme.typography.titleMedium)
        }
        when(page) {
            "SECURITY" -> security?.invoke()
            "DISPLAY" -> DisplayOptions(authorized)
            "VIDEO" -> VideoOptions(catalog,authorized)
            "STORAGE" -> CatalogStorage(catalog,authorized,Modifier.weight(1f))
            "TRASH" -> TrashOptions(catalog,authorized)
            "TRANSFER" -> TransferOptions(authorized)
            "PHOTO" -> PhotoOptions(authorized)
            "PDF" -> PdfOptions(authorized)
            "PERMISSIONS" -> PermissionOptions(authorized,onRequestPermissions)
            "METADATA" -> MetadataOptions(catalog,authorized)
            else -> Column(Modifier.verticalScroll(rememberedScrollPosition("settings:main")),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                val application = buildList {
                    if(security!=null) add(SettingLink("SECURITY","Безопасность","Блокировка и доступ",Icons.Outlined.Lock))
                    add(SettingLink("DISPLAY","Отображение","Сетка и вид каталога",Icons.Outlined.GridView))
                    add(SettingLink("PERMISSIONS","Разрешения","Доступ к файлам и функции Android",Icons.Outlined.Security))
                }
                SettingsGroup("Приложение",application) {page=it}
                SettingsGroup("Материалы",listOf(
                    SettingLink("TRANSFER","Импорт и экспорт","Добавление и передача файлов",Icons.Outlined.Share),
                    SettingLink("VIDEO","Видео","Управление воспроизведением",Icons.Outlined.VideoLibrary),
                    SettingLink("PHOTO","Фото","Просмотр изображений",Icons.Outlined.Image),
                    SettingLink("PDF","PDF","Чтение документов",Icons.Outlined.PictureAsPdf),
                    SettingLink("METADATA","Метаданные","Сведения о материалах",Icons.Default.Label)
                )) {page=it}
                SettingsGroup("Данные",listOf(
                    SettingLink("STORAGE","Хранилище","Использование памяти",Icons.Outlined.Storage),
                    SettingLink("TRASH","Корзина","Удаление и восстановление",Icons.Default.DeleteOutline)
                )) {page=it}
            }
        }
    }
}
private data class SettingLink(val key: String,val title: String,val subtitle: String,val icon: ImageVector)

@Composable private fun SettingsGroup(title: String,links: List<SettingLink>,onOpen: (String)->Unit) {
    Text(title.uppercase(),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,
        modifier=Modifier.padding(start=4.dp,top=4.dp))
    Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.surface) {
        Column {
            links.forEachIndexed { index,link ->
                if(index>0)HorizontalDivider(Modifier.padding(start=56.dp),color=MaterialTheme.colorScheme.outlineVariant)
                ListItem(headlineContent={Text(link.title)},
                    leadingContent={
                        Surface(shape=RoundedCornerShape(10.dp),color=MaterialTheme.colorScheme.surfaceVariant) {
                            Box(Modifier.size(36.dp),contentAlignment=Alignment.Center) {
                                Icon(link.icon,null,tint=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(20.dp))
                            }
                        }
                    },trailingContent={Icon(Icons.Default.ChevronRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(20.dp))},
                    modifier=Modifier.fillMaxWidth().then(Modifier.clickable {onOpen(link.key)}),
                    colors=ListItemDefaults.colors(containerColor=MaterialTheme.colorScheme.surface))
            }
        }
    }
}

@Composable private fun DisplayOptions(authorized: ()->Boolean) {
    val context=LocalContext.current
    val prefs=remember(context) {context.getSharedPreferences("library_display",Context.MODE_PRIVATE)}
    var columns by remember {mutableIntStateOf(prefs.getInt("grid",2).coerceIn(2,4))}
    var feed by remember {mutableStateOf(prefs.getBoolean("feed",false))}
    var labels by remember {mutableStateOf(prefs.getBoolean("labels",true))}
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Размер сетки")
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            (2..4).forEach {n->
                Surface(Modifier.weight(1f).clickable(enabled=authorized()){if(authorized()){columns=n;prefs.edit().putInt("grid",n).apply()}},
                    shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surface,
                    border=androidx.compose.foundation.BorderStroke(1.dp,if(columns==n)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
                    Column(Modifier.padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        repeat(2) {
                            Row(horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                                repeat(n){Surface(Modifier.weight(1f).aspectRatio(1f),shape=RoundedCornerShape(2.dp),
                                    color=MaterialTheme.colorScheme.surfaceVariant){}}
                            }
                        }
                        Text("$n")
                    }
                }
            }
        }
        OptionSwitch("Крупная лента",feed) {if(authorized()){feed=it;prefs.edit().putBoolean("feed",it).apply()}}
        OptionSwitch("Показывать названия",labels) {if(authorized()){labels=it;prefs.edit().putBoolean("labels",it).apply()}}
    }
}
@Composable private fun VideoOptions(catalog:CatalogDatabase,authorized: ()->Boolean) {
    val context=LocalContext.current
    val prefs=remember(context) {context.getSharedPreferences("viewer_options",Context.MODE_PRIVATE)}
    var next by remember {mutableStateOf(prefs.getBoolean("series_auto_next",true))}
    var previews by remember {mutableStateOf(prefs.getBoolean("video_previews",true))}
    var seek by remember {mutableIntStateOf(prefs.getInt("seek_seconds",10).let {if(it in listOf(5,10,15,30))it else 10})}
    var hide by remember {mutableIntStateOf(prefs.getInt("hide_seconds",3).let {if(it in listOf(3,5,10))it else 3})}
    Column(Modifier.verticalScroll(rememberedScrollPosition("settings:video")),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        OptionSwitch("Видеопревью",previews){if(authorized()){previews=it;prefs.edit().putBoolean("video_previews",it).apply()}}
        BulkPreviewOptions(catalog,authorized,previews)
        OptionSwitch("Автопереход",next) {if(authorized()){next=it;prefs.edit().putBoolean("series_auto_next",it).apply()}}
        SettingsChoiceRow("Перемотка",seek.toString(),listOf(5,10,15,30).map{it.toString() to "$it сек."},authorized()) {
            if(authorized()){seek=it.toInt();prefs.edit().putInt("seek_seconds",seek).apply()}
        }
        SettingsChoiceRow("Скрытие управления",hide.toString(),listOf(3,5,10).map{it.toString() to "$it сек."},authorized()) {
            if(authorized()){hide=it.toInt();prefs.edit().putInt("hide_seconds",hide).apply()}
        }
    }
}
@Composable private fun OptionSwitch(label: String,value: Boolean,onChange: (Boolean)->Unit) {
    Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {Icon(when(label){"Автопереход"->Icons.Outlined.SkipNext;"Крупная лента"->Icons.Outlined.ViewStream;else->Icons.Outlined.Label},null,tint=MaterialTheme.colorScheme.onSurfaceVariant);Text(label,Modifier.weight(1f));ArcanumSwitch(value,onChange)}
    }
}

/** Catalog totals and actual file lengths are separate; cleanup is restricted to generated thumbnails. */
@Composable
internal fun CatalogStorage(catalog: CatalogDatabase,authorized: ()->Boolean,modifier: Modifier=Modifier) {
    val context=LocalContext.current
    var rows by remember {mutableStateOf<List<CatalogStorageGroup>?>(null)}
    var usage by remember {mutableStateOf<CatalogDiskUsage?>(null)}
    var cache by remember {mutableStateOf<Long?>(null)}
    var prepared by remember{mutableStateOf<Long?>(null)}
    var confirmPrepared by remember{mutableStateOf(false)}
    var failed by remember {mutableStateOf(false)}
    var refreshing by remember {mutableStateOf(false)}
    var confirmClear by remember {mutableStateOf(false)}
    var message by remember {mutableStateOf<String?>(null)}
    val scope=rememberCoroutineScope()
    val photos=remember(context,authorized) {PrivatePhotos(context,authorized)}
    suspend fun refreshUsage() {
        requireCatalogAccess(authorized)
        usage=measureCatalogDiskUsage(context,authorized)
        cache=photos.diskCacheBytes()+VideoPreviewStore.bytes(context,authorized)
        prepared=VideoPreviewStore.preparedBytes(context,authorized)
    }
    fun refresh(clear: Boolean=false,clearPrepared:Boolean=false) {
        if(refreshing || !authorized())return
        refreshing=true
        scope.launch {
            try {
                if(clear) {
                    val removed=photos.clearDiskCache()+VideoPreviewStore.clear(context,authorized)
                    message="Размер удалённых миниатюр и видеопревью: "+Formatter.formatFileSize(context,removed)
                }
                if(clearPrepared){val removed=VideoPreviewStore.clearPrepared(context,authorized);message="Удалено видеопревью: "+Formatter.formatFileSize(context,removed)}
                refreshUsage()
            }catch(c: CancellationException){throw c}
            catch(_: Exception){message="Не удалось обновить статистику или очистить кэш."}
            finally{refreshing=false}
        }
    }
    LaunchedEffect(catalog) {
        try {
            requireCatalogAccess(authorized)
            try { refreshUsage() }
            catch(c: CancellationException){throw c}
            catch(_: Exception){message="Фактический размер хранилища недоступен."}
            catalog.trashDao().observeCatalogStorage().collect {requireCatalogAccess(authorized);rows=it}
        }catch(c: CancellationException){throw c}catch(_: Exception){failed=true}
    }
    Column(modifier.verticalScroll(rememberedScrollPosition("settings:storage",rows!=null)),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        val groups=rows
        if(failed)ErrorNotice("Не удалось получить статистику")
        else if(groups==null)Text("Загрузка…")
        else {
            fun size(bytes: Long)=Formatter.formatFileSize(context,bytes)
            val active=groups.filterNot {it.inTrash}
            val trash=groups.filter {it.inTrash}
            val types=listOf(Triple("IMAGE","Фото",Color(0xFFBDBDBD)),Triple("VIDEO","Видео",Color(0xFF838383)),Triple("PDF","PDF",Color(0xFF505050)))
            val total=active.sumOf {it.bytes}
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text("Материалы",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(size(total),style=MaterialTheme.typography.headlineMedium)
                    if(total>0)Row(Modifier.fillMaxWidth().height(9.dp),horizontalArrangement=Arrangement.spacedBy(2.dp)) {
                        types.forEach {(kind,_,color)->
                            val bytes=active.filter{it.kind==kind}.sumOf{it.bytes}
                            if(bytes>0)Surface(Modifier.weight((bytes.toDouble()/total).toFloat().coerceAtLeast(.001f)).fillMaxHeight(),
                                shape=RoundedCornerShape(3.dp),color=color){}
                        }
                    }
                    types.forEach {(kind,label,color)->
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Surface(Modifier.size(9.dp),shape=RoundedCornerShape(3.dp),color=color){}
                            Text(label,Modifier.weight(1f));Text(size(active.filter{it.kind==kind}.sumOf{it.bytes}))
                        }
                    }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    val metrics=buildList {
                        add("Корзина" to trash.sumOf{it.bytes})
                        usage?.let {disk->
                            add("Свободно" to disk.freeBytes)
                            add("Медиахранилище" to disk.mediaBytes)
                            add("Незавершённый импорт" to disk.stagingBytes)
                            add("Служебные данные" to disk.serviceBytes)
                            add("Кэш приложения" to disk.cacheBytes)
                        }
                        cache?.let{add("Миниатюры и временные превью" to it)}
                        prepared?.let{add("Подготовленные видеопревью" to it)}
                    }
                    metrics.forEach{(label,bytes)->Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Text(label,Modifier.weight(1f));Spacer(Modifier.width(8.dp));Text(size(bytes),color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }}
                    HorizontalDivider()
                    ListItem(headlineContent={Text("Очистить миниатюры")},leadingContent={Icon(Icons.Outlined.DeleteSweep,null)},
                        trailingContent={Icon(Icons.Default.ChevronRight,null)},modifier=Modifier.clickable(enabled=!refreshing && authorized() && (cache ?: 0L)>0L){confirmClear=true},
                        colors=ListItemDefaults.colors(containerColor=MaterialTheme.colorScheme.surface))
                    ListItem(headlineContent={Text("Удалить подготовленные превью")},leadingContent={Icon(Icons.Outlined.DeleteSweep,null)},
                        trailingContent={Icon(Icons.Default.ChevronRight,null)},modifier=Modifier.clickable(enabled=!refreshing && authorized() && (prepared ?: 0L)>0L){confirmPrepared=true},
                        colors=ListItemDefaults.colors(containerColor=MaterialTheme.colorScheme.surface))
                }
            }
            OutlinedButton(onClick={refresh()},enabled=!refreshing && authorized(),modifier=Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Refresh,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text("Обновить")
            }
            if(refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let {Text(it,style=MaterialTheme.typography.bodySmall)}
        }
    }
    if(confirmPrepared) ArcanumAlertDialog(onDismissRequest={confirmPrepared=false},title={Text("Удалить подготовленные превью?")},text={Text("Видео и выбранные интервалы сохранятся. Фрагменты можно подготовить повторно.")},confirmButton={PrimaryAction(onClick={confirmPrepared=false;refresh(clearPrepared=true)}){Text("Удалить")}},dismissButton={SecondaryAction(onClick={confirmPrepared=false}){Text("Отмена")}})
    if(confirmClear) ArcanumAlertDialog(onDismissRequest={confirmClear=false},
        title={Text("Очистить миниатюры?")},
        text={Text("Удалить только кэш миниатюр?")},
        confirmButton={PrimaryAction(onClick={confirmClear=false;refresh(clear=true)}) {Text("Очистить")}},
        dismissButton={SecondaryAction(onClick={confirmClear=false}) {Text("Отмена")}})
}

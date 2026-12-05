package com.domenota.arcanum

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.clickable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

internal fun transferPrefs(context: Context)=context.getSharedPreferences("transfer_options",Context.MODE_PRIVATE)
internal fun photoPrefs(context: Context)=context.getSharedPreferences("photo_options",Context.MODE_PRIVATE)

@Composable private fun ChoiceSetting(title: String,prefs: android.content.SharedPreferences,key: String,default: String,
    values: List<Pair<String,String>>,authorized: ()->Boolean) {
    var selected by remember(prefs,key){mutableStateOf(prefs.getString(key,default))}
    Text(title,style=MaterialTheme.typography.titleMedium)
    values.forEach {(value,label)->
        Row(verticalAlignment=Alignment.CenterVertically) {
            RadioButton(selected==value,onClick={if(authorized()){selected=value;prefs.edit().putString(key,value).apply()}})
            Text(label)
        }
    }
}
@Composable private fun BooleanSetting(title: String,prefs: android.content.SharedPreferences,key: String,default: Boolean,authorized: ()->Boolean) {
    var value by remember(prefs,key){mutableStateOf(prefs.getBoolean(key,default))}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(title,Modifier.weight(1f))
        Switch(value,{if(authorized()){value=it;prefs.edit().putBoolean(key,it).apply()}})
    }
}
@Composable internal fun TransferOptions(authorized: ()->Boolean) {
    val context=LocalContext.current
    val prefs=remember(context){transferPrefs(context)}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ChoiceSetting("Импорт по умолчанию",prefs,"import_mode","MOVE",listOf("MOVE" to "Переместить","COPY" to "Копировать"),authorized)
        ChoiceSetting("Экспорт по умолчанию",prefs,"export_mode","MOVE",listOf("MOVE" to "Переместить","COPY" to "Копировать"),authorized)
        ChoiceSetting("Имена файлов",prefs,"export_naming","ORIGINAL",listOf("ORIGINAL" to "Исходное","CATALOG" to "Каталожное"),authorized)
        ChoiceSetting("Структура экспорта",prefs,"export_layout","FLAT",listOf("FLAT" to "Одна папка","KIND" to "По типу",
            "CATEGORY" to "По категории","COLLECTION" to "По коллекции","SERIES" to "По сериалу и сезону"),authorized)
        ChoiceSetting("При конфликте",prefs,"export_conflict","KEEP_BOTH",listOf("KEEP_BOTH" to "Сохранить оба","SKIP" to "Пропустить"),authorized)
        Text("Замена с резервом выбирается отдельно в конкретной очереди.",style=MaterialTheme.typography.bodySmall)
    }
}
@Composable internal fun PhotoOptions(authorized: ()->Boolean) {
    val context=LocalContext.current;val prefs=remember(context){photoPrefs(context)}
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        BooleanSetting("Лента миниатюр при открытии",prefs,"strip",false,authorized)
        BooleanSetting("Предзагрузка соседних фотографий",prefs,"prefetch",true,authorized)
        BooleanSetting("Воспроизводить GIF и WebP",prefs,"animation",true,authorized)
    }
}
@Composable internal fun PdfOptions(authorized: ()->Boolean) {
    val context=LocalContext.current;val prefs=remember(context){context.getSharedPreferences("pdf_display",Context.MODE_PRIVATE)}
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        BooleanSetting("Горизонтальная прокрутка",prefs,"horizontal",false,authorized)
        BooleanSetting("Ночной режим",prefs,"night",false,authorized)
    }
}
@Composable internal fun PermissionOptions(authorized: ()->Boolean) {
    val context=LocalContext.current;val owner=LocalLifecycleOwner.current
    var revision by remember {mutableIntStateOf(0)}
    DisposableEffect(owner) {
        val observer=LifecycleEventObserver {_,event->if(event==Lifecycle.Event.ON_RESUME)revision++}
        owner.lifecycle.addObserver(observer);onDispose{owner.lifecycle.removeObserver(observer)}
    }
    val permissions=remember {
        buildList {
            if(Build.VERSION.SDK_INT>=33) {
                add(Manifest.permission.READ_MEDIA_IMAGES to "Фото")
                add(Manifest.permission.READ_MEDIA_VIDEO to "Видео")
                add(Manifest.permission.POST_NOTIFICATIONS to "Уведомления")
                if(Build.VERSION.SDK_INT>=34)add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED to "Выбранные фото и видео")
            }else add(Manifest.permission.READ_EXTERNAL_STORAGE to "Чтение файлов")
            if(Build.VERSION.SDK_INT>=29)add(Manifest.permission.ACCESS_MEDIA_LOCATION to "Исходные метаданные")
        }
    }
    val rows=remember(revision){permissions.map {(permission,label)->label to (ContextCompat.checkSelfPermission(context,permission)==PackageManager.PERMISSION_GRANTED)}}
    var help by remember { mutableStateOf(false) }
    val palette = MaterialTheme.colorScheme
    Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Surface(shape=MaterialTheme.shapes.large,color=palette.surface) {
            Column {
                rows.forEachIndexed { index,(label,granted) ->
                    val icon=when(label) {
                        "Фото" -> Icons.Outlined.Image
                        "Видео" -> Icons.Outlined.Videocam
                        "Уведомления" -> Icons.Outlined.Notifications
                        "Выбранные фото и видео" -> Icons.Outlined.PhotoLibrary
                        "Исходные метаданные" -> Icons.Outlined.Info
                        else -> Icons.Outlined.FolderOpen
                    }
                    if(index>0)HorizontalDivider(Modifier.padding(start=52.dp),color=palette.outlineVariant)
                    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(horizontal=14.dp,vertical=8.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Icon(icon,null,tint=palette.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(label,style=MaterialTheme.typography.bodyMedium)
                            if(!granted)Text("Нет доступа",style=MaterialTheme.typography.bodySmall,color=palette.onSurfaceVariant)
                        }
                        Icon(if(granted)Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                            if(granted)"Предоставлено" else "Не предоставлено",
                            tint=if(granted)androidx.compose.ui.graphics.Color(0xFF83BA9A) else palette.primary)
                    }
                }
            }
        }
        Surface(shape=MaterialTheme.shapes.medium,color=palette.surface) {
            Row(Modifier.fillMaxWidth().clickable {
                if(authorized())context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+context.packageName)))
            }.padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.Settings,null,tint=palette.onSurfaceVariant)
                Text("Разрешения Android",Modifier.weight(1f))
                Icon(Icons.Outlined.OpenInNew,null,tint=palette.onSurfaceVariant)
            }
        }
        TextButton(onClick={help=true},modifier=Modifier.align(Alignment.CenterHorizontally)) {
            Icon(Icons.Outlined.Info,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text("Подробнее")
        }
    }
    if(help)AlertDialog(onDismissRequest={help=false},title={Text("Разрешения")},text={
        Text("Доступ к отдельным документам и папкам выдаётся при их выборе. Галерея может быть ограничена выбранными фото и видео. Доступ к исходным EXIF зависит от разрешений Android. При отказе используйте системный выбор файлов.")
    },confirmButton={TextButton(onClick={help=false}){Text("Закрыть")}})
}
@Composable internal fun ComponentVersions() {
    val context=LocalContext.current
    val entries=remember(context){runCatching{context.assets.list("licenses")?.sorted().orEmpty()}.getOrDefault(emptyList())}
    var selected by remember {mutableStateOf<String?>(null)}
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text("Компоненты",style=MaterialTheme.typography.titleMedium)
        Text("PDFiumAndroid 1.0.32 · PDFium")
        Text("AndroidX Room, Compose, Media3, Kotlin")
        HorizontalDivider()
        Text("Лицензии открытого ПО",style=MaterialTheme.typography.titleMedium)
        entries.forEach {name->
            val label=when(name) {
                "Apache-2.0.txt"->"Apache License 2.0"
                "PdfiumAndroid-1.0.32.txt"->"PDFiumAndroid и PDFium"
                "dependencies.txt"->"Версии используемых библиотек"
                "archive-notices.txt"->"Уведомления сторонних библиотек"
                else->name
            }
            TextButton(onClick={selected=name}){Text(label)}
        }
        if(entries.isEmpty())Text("Уведомления не найдены в этой сборке.",color=MaterialTheme.colorScheme.error)
        Text("Лицензии и уведомления хранятся локально. Подключение к интернету не требуется.",style=MaterialTheme.typography.bodySmall)
    }
    selected?.let {name->
        var lines by remember(name){mutableStateOf<List<String>?>(null)}
        LaunchedEffect(name) {
            lines=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {context.assets.open("licenses/$name").bufferedReader().use {it.readLines()}
                    .chunked(20).map {it.joinToString("\n")}}.getOrElse {listOf("Не удалось открыть уведомление.")}
            }
        }
        AlertDialog(onDismissRequest={selected=null},title={Text(name)},text={
            val blocks=lines
            if(blocks==null)CircularProgressIndicator()
            else androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max=480.dp)){
                items(blocks.size){index->Text(blocks[index],style=MaterialTheme.typography.bodySmall)}
            }
        },confirmButton={TextButton(onClick={selected=null}){Text("Закрыть")}})
    }
}

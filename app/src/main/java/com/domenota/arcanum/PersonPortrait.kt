package com.domenota.arcanum

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption
import java.util.UUID

/** Small user-chosen derived portrait; never replaces or exposes the original. */
internal class PersonPortraitStore(context: Context,private val authorized: ()->Boolean) {
    private val app=context.applicationContext
    private fun root(): File {
        val root=File(app.filesDir.canonicalFile,"person-portraits")
        if(!root.isDirectory)root.mkdirs()
        check(root.isDirectory && root.canonicalFile==root.absoluteFile);return root
    }
    suspend fun read(name: String): Bitmap=withContext(Dispatchers.IO) {
        requireCatalogAccess(authorized);require(name.matches(Regex("[0-9a-f-]{36}\\.jpg")))
        val file=File(root(),name);check(Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS))
        val bounds=BitmapFactory.Options().apply {inJustDecodeBounds=true};BitmapFactory.decodeFile(file.path,bounds)
        require(bounds.outWidth in 1..320 && bounds.outHeight in 1..320)
        val image=requireNotNull(BitmapFactory.decodeFile(file.path))
        try {requireCatalogAccess(authorized);image}catch(failure: Throwable){image.recycle();throw failure}
    }
    suspend fun create(image: Bitmap): String=withContext(Dispatchers.IO) {
        requireCatalogAccess(authorized);require(image.width in 1..2048 && image.height in 1..2048)
        val side=minOf(image.width,image.height)
        val cropped=Bitmap.createBitmap(image,(image.width-side)/2,(image.height-side)/2,side,side)
        val scaled=Bitmap.createScaledBitmap(cropped,320,320,true)
        val name=UUID.randomUUID().toString()+".jpg";val folder=root();val file=File(folder,name)
        try {
            requireCatalogAccess(authorized)
            check(file.createNewFile())
            FileOutputStream(file).use {check(scaled.compress(Bitmap.CompressFormat.JPEG,90,it));it.fd.sync()}
            FileChannel.open(folder.toPath(),StandardOpenOption.READ).use {it.force(true)}
            requireCatalogAccess(authorized);name
        } finally {
            if(scaled!==cropped && scaled!==image)scaled.recycle()
            if(cropped!==image)cropped.recycle()
        }
    }
}

@Composable internal fun PersonPortrait(catalog: CatalogDatabase,id: String,authorized: ()->Boolean,modifier: Modifier) {
    var bitmap by remember(id) {mutableStateOf<Bitmap?>(null)}
    val context=LocalContext.current
    LaunchedEffect(catalog,id) {try {
        requireCatalogAccess(authorized);val name=catalog.relationsDao().person(id)?.portraitStorageName
        if(name!=null)bitmap=PersonPortraitStore(context,authorized).read(name)
    }catch(c: CancellationException){throw c}catch(_: Throwable){bitmap=null}}
    Box(modifier,contentAlignment=Alignment.Center) {
        bitmap?.let {Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
            ?: Icon(Icons.Default.Person,null,Modifier.fillMaxSize())
    }
}

@Composable internal fun PortraitPicker(catalog: CatalogDatabase,authorized: ()->Boolean,onClose: ()->Unit,onChoose: (String)->Unit) {
    val context=LocalContext.current;val photos=remember {PrivatePhotos(context,authorized)};val scope=rememberCoroutineScope()
    var term by remember {mutableStateOf("")};var page by remember {mutableIntStateOf(0)}
    var kind by remember {mutableStateOf(LibraryKind.IMAGE)};var rows by remember {mutableStateOf(emptyList<MediaEntity>())}
    var video by remember {mutableStateOf<MediaEntity?>(null)};var seconds by remember {mutableStateOf("0")}
    var busy by remember {mutableStateOf(false)};var error by remember {mutableStateOf(false)}
    LaunchedEffect(term,kind,page) {try {
        delay(250);requireCatalogAccess(authorized)
        rows=catalog.mediaDao().libraryRows(LibraryQuery(kind=kind,text=term).page(100,page*100));requireCatalogAccess(authorized)
    }catch(c: CancellationException){throw c}catch(_: Exception){error=true}}
    fun choose(item: MediaEntity,time: Long=0) {
        if(busy || !authorized())return
        busy=true;scope.launch {try {
            val image=if(item.kind=="VIDEO")photos.frame(item,time)else photos.thumbnail(item)
            val name=PersonPortraitStore(context,authorized).create(image)
            requireCatalogAccess(authorized);onChoose(name)
        }catch(c: CancellationException){throw c}catch(_: Exception){error=true}finally{busy=false}}
    }
    AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text("Фото человека")},text={Column {
        OutlinedTextField(term,{term=it.take(120);page=0},label={Text("Поиск в медиатеке")},singleLine=true,enabled=!busy)
        Row {FilterChip(kind==LibraryKind.IMAGE,{kind=LibraryKind.IMAGE;page=0},{Text("Фото")});FilterChip(kind==LibraryKind.VIDEO,{kind=LibraryKind.VIDEO;page=0},{Text("Кадр видео")})}
        LazyColumn(Modifier.heightIn(max=300.dp)) {items(rows,key={it.id}) {item->
            ListItem(headlineContent={Text(item.title)},leadingContent={Box(Modifier.size(48.dp)) {PrivateMediaThumbnail(item,photos,ContentScale.Crop) {}}},
                modifier=Modifier.clickable(enabled=!busy) {if(item.kind=="VIDEO"){video=item;seconds="0"}else choose(item)})
        }}
        Row {TextButton(enabled=page>0 && !busy,onClick={page--}) {Text("Предыдущие")};TextButton(enabled=rows.size==100 && !busy,onClick={page++}) {Text("Следующие")}}
        if(error)Text("Не удалось создать фото. Исходник не изменён.",color=MaterialTheme.colorScheme.error)
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    }},confirmButton={},dismissButton={TextButton(enabled=!busy,onClick=onClose) {Text("Отмена")}})
    video?.let {item->AlertDialog(onDismissRequest={if(!busy)video=null},title={Text("Выбрать кадр")},
        text={OutlinedTextField(seconds,{seconds=it.take(24)},label={Text("Позиция в секундах")},singleLine=true)},
        confirmButton={TextButton(enabled=!busy && parseSeconds(seconds)?.let {it>=0 && (item.durationMs==null || it<=item.durationMs!!)}==true,
            onClick={choose(item,parseSeconds(seconds)!!);video=null}) {Text("Использовать кадр")}},
        dismissButton={TextButton(enabled=!busy,onClick={video=null}) {Text("Отмена")}})}
}

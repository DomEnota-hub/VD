package com.domenota.arcanum

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.material.icons.outlined.*
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import kotlin.math.roundToInt
import com.domenota.arcanum.designsystem.AppSlider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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

@Composable internal fun PersonPortrait(catalog: CatalogDatabase,id: String,authorized: ()->Boolean,modifier: Modifier,revision:Int=0) {
    var bitmap by remember(id,revision) {mutableStateOf<Bitmap?>(null)}
    val context=LocalContext.current
    LaunchedEffect(catalog,id,revision) {try {
        requireCatalogAccess(authorized);val name=catalog.relationsDao().person(id)?.portraitStorageName
        if(name!=null){val decoded=PersonPortraitStore(context,authorized).read(name);requireCatalogAccess(authorized);bitmap=decoded}
    }catch(c: CancellationException){throw c}catch(_: Throwable){bitmap=null}}
    Box(modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),contentAlignment=Alignment.Center) {
        bitmap?.takeIf{authorized()}?.let {Image(it.asImageBitmap(),null,Modifier.fillMaxSize().testTag("person_portrait_$id"),contentScale=ContentScale.Crop)}
            ?: Icon(Icons.Default.Person,null,Modifier.fillMaxSize(.62f).testTag("person_portrait_fallback_$id"),tint=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable internal fun PortraitPicker(catalog: CatalogDatabase,authorized: ()->Boolean,onClose: ()->Unit,onChoose: (String)->Unit) {
    if(!authorized())return
    val context=LocalContext.current
    val diagnostics=(context.applicationContext as? ArcanumApplication)?.diagnostics
    val photos=remember(catalog){PrivatePhotos(context,authorized)}
    DisposableEffect(photos){onDispose{photos.clearMemory()}}
    val scope=rememberCoroutineScope()
    var term by remember {mutableStateOf("")}
    var search by remember {mutableStateOf(false)}
    var kind by remember {mutableStateOf(LibraryKind.IMAGE)}
    var selected by remember {mutableStateOf<MediaEntity?>(null)}
    var frameTime by remember {mutableFloatStateOf(0f)}
    var image by remember {mutableStateOf<Bitmap?>(null)}
    var busy by remember {mutableStateOf(false)}
    var loading by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf(false)}
    var cropping by remember {mutableStateOf(false)}
    val query=remember(term,kind){LibraryQuery(kind=kind,text=term)}
    val rows=remember(catalog,query){Pager(PagingConfig(60,12,enablePlaceholders=false,maxSize=240)){
        catalog.mediaDao().libraryPages(query.build())
    }.flow}.collectAsLazyPagingItems()
    LaunchedEffect(selected?.id,frameTime,cropping){
        val item=selected ?: return@LaunchedEffect
        if(cropping)return@LaunchedEffect
        image=null;loading=true;error=false
        try {
            if(item.kind=="VIDEO")delay(180)
            requireCatalogAccess(authorized)
            val decoded=if(item.kind=="VIDEO")photos.frame(item,frameTime.toLong().coerceAtLeast(0),1024) else photos.photo(item).bitmap
            requireCatalogAccess(authorized); image=decoded
            if(item.kind=="IMAGE")cropping=true
        } catch(c:CancellationException){throw c} catch(_:Exception){error=true} finally {loading=false}
    }
    fun back(){
        if(busy)return
        if(cropping && selected?.kind=="VIDEO")cropping=false
        else if(selected!=null){selected=null;image=null;cropping=false;frameTime=0f;error=false}
        else onClose()
    }
    ProtectedFullscreenWindow(onDismissRequest=::back,fullEditor=true){
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
            Column(Modifier.fillMaxSize().padding(horizontal=12.dp,vertical=6.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick=::back,enabled=!busy){Icon(Icons.Outlined.ArrowBack,"Назад")}
                    Text(if(cropping)"Настройка аватара" else if(selected!=null)"Выбрать кадр" else "Выбор аватара",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                    if(selected==null)IconButton(onClick={search=!search}){Icon(Icons.Outlined.Search,"Поиск")}
                }
                if(error)ErrorNotice("Не удалось подготовить изображение. Исходник не изменён.")
                val ready=image
                if(cropping && ready!=null){
                    key(ready){
                        AvatarCrop(ready,Modifier.weight(1f),busy,onApply={cropped->
                            busy=true;scope.launch{
                                try{requireCatalogAccess(authorized);diagnostics?.record(DiagnosticArea.UI,DiagnosticEvent.AVATAR_APPLY);val name=PersonPortraitStore(context,authorized).create(cropped);requireCatalogAccess(authorized);onChoose(name);diagnostics?.record(DiagnosticArea.UI,DiagnosticEvent.AVATAR_SAVED)}
                                catch(c:CancellationException){throw c}catch(_:Exception){error=true}finally{if(cropped!==ready)cropped.recycle();busy=false}
                            }
                        })
                    }
                } else if(selected!=null){
                    Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
                        if(ready!=null)Image(ready.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
                        if(loading)CircularProgressIndicator()
                    }
                    val duration=(selected?.durationMs ?: 0L).coerceAtLeast(0L)
                    if(selected?.kind=="VIDEO" && duration>0){
                        AppSlider(frameTime,{frameTime=it},Modifier.fillMaxWidth(),valueRange=0f..duration.toFloat())
                        Text(galleryVideoClock(frameTime.toLong()))
                    }
                    PrimaryAction(onClick={cropping=true},enabled=ready!=null && !loading,modifier=Modifier.fillMaxWidth()){Text("Использовать кадр")}
                } else {
                    if(search || term.isNotBlank())OutlinedTextField(term,{term=it.take(120)},placeholder={Text("Поиск в медиатеке")},singleLine=true,modifier=Modifier.fillMaxWidth(),trailingIcon={SearchClear(term){term=""}})
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        FilterChip(kind==LibraryKind.IMAGE,{kind=LibraryKind.IMAGE},{Text("Фото")})
                        FilterChip(kind==LibraryKind.VIDEO,{kind=LibraryKind.VIDEO},{Text("Видео")})
                    }
                    LazyVerticalGrid(GridCells.Adaptive(104.dp),Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        items(rows.itemCount,key=rows.itemKey{it.id}){index->
                            rows[index]?.let{item->
                                Card(Modifier.clickable{if(authorized()){selected=item;frameTime=0f;cropping=false;image=null}}){
                                    Box(Modifier.fillMaxWidth().aspectRatio(1f)){PrivateMediaThumbnail(item,photos,ContentScale.Crop){}}
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun AvatarCrop(bitmap:Bitmap,modifier:Modifier,busy:Boolean,onApply:(Bitmap)->Unit){
    var zoom by remember(bitmap){mutableFloatStateOf(1f)}
    // Pan is represented in crop-radius units, independent of screen size.
    var offset by remember(bitmap){mutableStateOf(Offset.Zero)}
    val image=remember(bitmap){bitmap.asImageBitmap()}
    val minSide=minOf(bitmap.width,bitmap.height).toFloat()
    fun clamp(value:Offset,z:Float):Offset {
        val x=(bitmap.width/minSide*z-1f).coerceAtLeast(0f)
        val y=(bitmap.height/minSide*z-1f).coerceAtLeast(0f)
        return Offset(value.x.coerceIn(-x,x),value.y.coerceIn(-y,y))
    }
    Column(modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
        Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
            Canvas(Modifier.fillMaxSize().pointerInput(bitmap,busy){
                if(!busy)detectTransformGestures{_,pan,scale,_->
                    val radius=(minOf(size.width,size.height)*.43f).coerceAtLeast(1f)
                    val z=(zoom*scale).coerceIn(1f,6f)
                    offset=clamp(offset*(z/zoom)+pan/radius,z);zoom=z
                }
            }){
                val radius=(minOf(size.width,size.height)*.43f).coerceAtLeast(1f)
                val center=Offset(size.width/2,size.height/2)
                val factor=radius*2/minSide*zoom
                val width=(bitmap.width*factor).roundToInt().coerceAtLeast(1)
                val height=(bitmap.height*factor).roundToInt().coerceAtLeast(1)
                val cx=center.x+offset.x*radius;val cy=center.y+offset.y*radius
                drawImage(image,dstOffset=IntOffset((cx-width/2f).roundToInt(),(cy-height/2f).roundToInt()),dstSize=IntSize(width,height))
                val mask=Path().apply{fillType=PathFillType.EvenOdd;addRect(Rect(0f,0f,size.width,size.height));addOval(Rect(center.x-radius,center.y-radius,center.x+radius,center.y+radius))}
                drawPath(mask,Color.Black.copy(alpha=.68f))
                drawCircle(Color(0xFFFFC000),radius,center,style=Stroke(2.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick={zoom=1f;offset=Offset.Zero},enabled=!busy){Text("Сбросить")}
            Spacer(Modifier.weight(1f))
            PrimaryAction(enabled=!busy,onClick={
                val side=(minSide/zoom).roundToInt().coerceIn(1,minOf(bitmap.width,bitmap.height))
                val left=(bitmap.width/2f-offset.x*minSide/(2*zoom)-side/2f).roundToInt().coerceIn(0,bitmap.width-side)
                val top=(bitmap.height/2f-offset.y*minSide/(2*zoom)-side/2f).roundToInt().coerceIn(0,bitmap.height-side)
                val crop=Bitmap.createBitmap(bitmap,left,top,side,side)
                val result=Bitmap.createScaledBitmap(crop,320,320,true)
                if(crop!==bitmap && crop!==result)crop.recycle()
                onApply(result)
            }){Text("Применить")}
        }
    }
}

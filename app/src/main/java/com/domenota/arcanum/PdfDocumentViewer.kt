package com.domenota.arcanum

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.room.withTransaction
import com.domenota.arcanum.database.*
import com.domenota.arcanum.designsystem.AppSlider
import com.domenota.arcanum.pdf.PdfEngine
import kotlinx.coroutines.*
import java.util.UUID
import kotlin.math.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrivatePdfViewer(item: MediaEntity,authorized: ()->Boolean,onClose: ()->Unit,onInfo: ()->Unit,
    catalog: CatalogDatabase?=null,initialBookmark: PdfBookmarkEntity?=null) {
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    val prefs=remember {context.getSharedPreferences("pdf_display",android.content.Context.MODE_PRIVATE)}
    var session by remember(item.id) {mutableStateOf<NativePdfSession?>(null)}
    var attempt by remember(item.id) {mutableIntStateOf(0)};var password by remember(item.id) {mutableStateOf("")}
    var passwordNeeded by remember(item.id) {mutableStateOf(false)};var failed by remember(item.id) {mutableStateOf(false)}
    var pages by remember(item.id) {mutableIntStateOf(0)}
    var horizontal by remember(item.id) {mutableStateOf(prefs.getBoolean("horizontal",false))}
    var night by remember {mutableStateOf(prefs.getBoolean("night",false))}
    var controls by remember {mutableStateOf(true)}
    var rotation by remember {mutableIntStateOf(0)}
    var zoom by remember(item.id) {mutableFloatStateOf(1f)};var pan by remember(item.id) {mutableStateOf(Offset.Zero)}
    var horizontalLocked by remember(item.id){mutableStateOf(false)}
    var coverSpec by remember(item.id){mutableStateOf(PdfCoverSpec.decode(item.pdfCoverSpec))}
    var pageCrops by remember(item.id){mutableStateOf<Map<Int,PdfCrop>>(emptyMap())}
    var hiddenPages by remember(item.id){mutableStateOf(emptySet<Int>())}
    var hiddenTarget by remember(item.id){mutableStateOf<Int?>(null)}
    var pageEditError by remember(item.id){mutableStateOf(false)}
    var pageEditBusy by remember(item.id){mutableStateOf(false)}
    val visiblePages=remember(pages,hiddenPages){pdfVisiblePages(pages,hiddenPages)}
    val list=rememberLazyListState();val row=rememberLazyListState()
    val state=if(horizontal)row else list
    val current by remember(state,visiblePages) {derivedStateOf {visiblePages.getOrElse(state.firstVisibleItemIndex){visiblePages.lastOrNull() ?: 0}}}
    val fraction by remember(state) {derivedStateOf {
        val height=state.layoutInfo.visibleItemsInfo.firstOrNull {it.index==state.firstVisibleItemIndex}?.size ?: 1
        (state.firstVisibleItemScrollOffset.toFloat()/height.coerceAtLeast(1)).coerceIn(0f,1f)
    }}
    var restored by remember(item.id) {mutableStateOf(false)}
    var sheet by remember {mutableStateOf<String?>(null)}
    var jump by remember {mutableStateOf("")}
    var selectedMatch by remember(item.id) {mutableStateOf<PdfEngine.Match?>(null)}
    var selectingText by remember(item.id) {mutableStateOf(false)}
    var textAnchor by remember(item.id) {mutableStateOf<Pair<Int,Int>?>(null)}
    var textSelection by remember(item.id) {mutableStateOf<PdfEngine.Match?>(null)}
    var selectionBusy by remember(item.id) {mutableStateOf(false)}
    var selectionError by remember(item.id) {mutableStateOf<String?>(null)}
    var selectionJob by remember(item.id) {mutableStateOf<Job?>(null)}
    fun stopSelection() {
        selectionJob?.cancel();selectionJob=null;selectionBusy=false
        selectingText=false;textAnchor=null;textSelection=null;selectionError=null
    }
    fun selectPoint(pdf: NativePdfSession,page: Int,x: Float,y: Float) {
        if(!authorized() || !selectingText || selectionBusy)return
        selectionBusy=true;selectionError=null
        selectionJob=scope.launch {
            try {
                val hit=pdf.characterAt(page,x,y)
                requireCatalogAccess(authorized)
                if(!selectingText)return@launch
                if(hit<0)selectionError="Здесь нет текста. Выберите символ или откройте текстовый слой."
                else {
                    val anchor=textAnchor
                    if(anchor==null || anchor.first!=page || textSelection?.length?.let {it>1}==true) {
                        textAnchor=page to hit
                        textSelection=pdf.selection(page,hit,hit)
                    }else {
                        textSelection=pdf.selection(page,anchor.second,hit)
                        textAnchor=null
                    }
                    requireCatalogAccess(authorized)
                }
            }catch(c: CancellationException){throw c}
            catch(_: Exception){selectionError="Не удалось выделить этот фрагмент. Используйте текстовый слой."}
            finally{selectionBusy=false}
        }
    }
    var bookmarkEditor by remember {mutableStateOf<PdfBookmarkEntity?>(null)}
    var requestedPage by remember {mutableIntStateOf(-1)}
    val latestSession by rememberUpdatedState(session)
    DisposableEffect(item.id) {onDispose {latestSession?.close()}}
    LaunchedEffect(item.id,attempt) {
        stopSelection()
        failed=false;passwordNeeded=false;pages=0;restored=false
        try {
            session?.close();session=null
            val opened=NativePdfSession.open(context,item,password.takeIf {it.isNotEmpty()},authorized)
            password="";session=opened;pages=opened.count();check(pages>0)
        } catch(c: CancellationException) {throw c}
        catch(_: PdfEngine.PasswordRequiredException) {passwordNeeded=true}
        catch(_: Throwable) {failed=true}
    }
    LaunchedEffect(session,pages) {
        if(session!=null && pages>0) {
            val saved=if(item.trashedAt==null && catalog!=null && authorized())catalog.annotationDao().viewState(item.id) else null
            val excluded=if(catalog!=null && authorized())catalog.pdfReadingDao().hiddenPages(item.id,pages,authorized) else emptySet()
            val edits=if(catalog!=null && authorized())catalog.pdfReadingDao().pageCrops(item.id,pages,authorized) else emptyList()
            requireCatalogAccess(authorized);hiddenPages=excluded;pageCrops=edits.associate{it.page to PdfCrop(it.leftEdge,it.rightEdge,it.topEdge,it.bottomEdge)}
            coverSpec=PdfCoverSpec.decode(item.pdfCoverSpec)?.takeIf{it.page in 0 until pages}
            val shown=pdfVisiblePages(pages,excluded)
            withFrameNanos{}
            val bookmark=initialBookmark?.takeIf {it.mediaId==item.id}
            requestedPage=(bookmark?.page ?: saved?.pdfPage ?: 0).coerceIn(0,pages-1)
            zoom=(bookmark?.zoom ?: saved?.pdfZoom ?: 1f).coerceIn(1f,5f)
            pan=Offset(bookmark?.panX ?: saved?.pdfPanX ?: 0f,bookmark?.panY ?: saved?.pdfPanY ?: 0f)
            val restoredIndex=pdfVisibleIndex(shown,requestedPage)
            state.scrollToItem(restoredIndex)
            val offset=if(shown.getOrNull(restoredIndex)==requestedPage)bookmark?.offset ?: saved?.pdfOffset ?: 0f else 0f
            val size=state.layoutInfo.visibleItemsInfo.firstOrNull {it.index==restoredIndex}?.size
            if(size!=null && offset>0)state.scrollToItem(restoredIndex,(size*offset).roundToInt())
            restored=true
        }
    }
    // Scale and lateral alignment belong to the reading session, not a single list item.
    suspend fun savePosition() {
        if(catalog!=null && item.trashedAt==null && pages>0 && authorized() && restored)
            catalog.annotationDao().savePdfPosition(item.id,current.coerceIn(0,pages-1),pages,fraction,zoom,System.currentTimeMillis(),authorized,pan.x,pan.y)
    }
    LaunchedEffect(current,fraction,zoom,pan,restored) {delay(700);savePosition()}
    fun close() {scope.launch {try {savePosition()} catch(c: CancellationException) {throw c} catch(_: Exception) {} finally {onClose()}}}
    fun go(page: Int,offset: Float=0f,nextZoom: Float=zoom,nextPan: Offset=pan) {
        if(!authorized() || page !in 0 until pages)return
        if(page in hiddenPages){hiddenTarget=page;pageEditError=false;sheet=null;return}
        val index=pdfVisibleIndex(visiblePages,page)
        requestedPage=page;zoom=nextZoom;pan=nextPan
        scope.launch {state.scrollToItem(index);val size=state.layoutInfo.visibleItemsInfo.firstOrNull {it.index==index}?.size
            if(size!=null && offset>0)state.scrollToItem(index,(size*offset.coerceIn(0f,1f)).roundToInt())}
    }
    suspend fun applyHidden(next:Set<Int>,anchor:Int){
        requireCatalogAccess(authorized)
        require(next.size<pages && next.all{it in 0 until pages})
        if(catalog!=null && item.trashedAt==null)catalog.pdfReadingDao().saveHiddenPages(item.id,pages,next,authorized)
        requireCatalogAccess(authorized)
        val nextVisible=pdfVisiblePages(pages,next)
        hiddenPages=next
        requestedPage=nextVisible[pdfVisibleIndex(nextVisible,anchor)]
        withFrameNanos{}
        state.scrollToItem(pdfVisibleIndex(nextVisible,anchor))
    }
    ProtectedFullscreenWindow(onDismissRequest=::close,immersive=true) {
        BackHandler {if(selectingText)stopSelection() else close()}
        val view=LocalView.current;val window=(view.parent as? DialogWindowProvider)?.window
        DisposableEffect(window,controls) {
            val bars=window?.let {WindowInsetsControllerCompat(it,it.decorView)}
            window?.let{w->
                @Suppress("DEPRECATION")
                w.statusBarColor=android.graphics.Color.BLACK
                @Suppress("DEPRECATION")
                w.navigationBarColor=android.graphics.Color.BLACK
            }
            bars?.isAppearanceLightStatusBars=false
            bars?.isAppearanceLightNavigationBars=false
            if(controls)bars?.show(WindowInsetsCompat.Type.systemBars()) else bars?.hide(WindowInsetsCompat.Type.systemBars())
            onDispose {bars?.show(WindowInsetsCompat.Type.systemBars())}
        }
        Box(Modifier.fillMaxSize().background(if(night)Color.Black else Color(0xFF303030))) {
            val pdf=session
            when {
                passwordNeeded->Column(Modifier.align(Alignment.Center).padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text("PDF защищён паролем",color=Color.White)
                    OutlinedTextField(password,{password=it.take(256)},label={Text("Пароль PDF")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
                    Button(onClick={attempt++},enabled=password.isNotEmpty()) {Text("Открыть")}
                    TextButton(onClick=::close) {Text("Назад")}
                }
                failed->Column(Modifier.align(Alignment.Center).padding(20.dp)) {
                    ErrorNotice("Не удалось открыть PDF. Файл сохранён.")
                    CatalogAction(Icons.Outlined.Refresh,"Повторить"){attempt++};CatalogAction(Icons.Outlined.ArrowBack,"Назад",onClick=::close)
                }
                pdf==null || pages==0->Text("Открываем PDF…",Modifier.align(Alignment.Center),color=Color.White)
                else->{
                    val viewportHeight=with(LocalDensity.current) {LocalConfiguration.current.screenHeightDp.dp.toPx().roundToInt()}
                    val content: @Composable LazyItemScope.(Int)->Unit={index->
                        PdfNativePage(pdf,index,zoom,pan,night,rotation,
                            if(horizontal)Modifier.fillParentMaxSize() else Modifier.fillParentMaxWidth(),
                            onTap={controls=!controls},onTransform={z,p->if(authorized()){zoom=z;pan=p}},
                            matches=if(selectingText)textSelection?.takeIf {it.page==index}?.boxes.orEmpty()
                                else selectedMatch?.takeIf {it.page==index}?.boxes.orEmpty(),
                            visibleOffset=if(!horizontal)(-(state.layoutInfo.visibleItemsInfo.firstOrNull{it.key==index}?.offset ?: 0)).coerceAtLeast(0) else 0,
                            viewportHeight=viewportHeight,vertical=!horizontal,selectingText=selectingText,
                            onTextPoint={x,y->selectPoint(pdf,index,x,y)},crop=(pageCrops[index] ?: PdfCrop()).rotated(rotation),horizontalLocked=horizontalLocked)
                    }
                    if(horizontal)LazyRow(state=row,modifier=Modifier.fillMaxSize(),userScrollEnabled=zoom<=1.01f) {items(visiblePages.size,key={visiblePages[it]}){slot->content(visiblePages[slot])}}
                    else LazyColumn(state=list,modifier=Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp)) {items(visiblePages.size,key={visiblePages[it]}){slot->content(visiblePages[slot])}}
                }
            }
            if(controls) Column(Modifier.matchParentSize().safeDrawingPadding()) {
                Surface(color=MaterialTheme.colorScheme.surface.copy(alpha=.95f)) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        IconButton(onClick=::close) {Icon(Icons.Default.ArrowBack,"Назад")}
                        Text(item.title,Modifier.weight(1f),maxLines=1)
                        IconButton(onClick={stopSelection();sheet="SEARCH"},enabled=pdf!=null) {Icon(Icons.Default.Search,"Поиск в PDF")}
                        IconButton(onClick=onInfo) {Icon(Icons.Default.Info,"Карточка материала")}
                    }
                }
                Spacer(Modifier.weight(1f))
                if(pages>0) Surface(color=MaterialTheme.colorScheme.surface.copy(alpha=.96f)) {
                    Column(Modifier.fillMaxWidth().padding(8.dp)) {
                        if(selectingText) {
                            Text(selectionError ?: if(selectionBusy)"Читаем текст…" else if(textAnchor!=null)"Коснитесь последнего символа" else "Коснитесь первого символа",
                                style=MaterialTheme.typography.bodySmall)
                            Row {
                                TextButton(enabled=!selectionBusy && !textSelection?.context.isNullOrEmpty(),onClick={
                                    val text=textSelection?.context
                                    if(authorized() && !text.isNullOrEmpty()) {
                                        val clip=android.content.ClipData.newPlainText("PDF",text)
                                        if(android.os.Build.VERSION.SDK_INT>=33)clip.description.extras=android.os.PersistableBundle().apply {
                                            putBoolean("android.content.extra.IS_SENSITIVE",true)
                                        }
                                        (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(clip)
                                        stopSelection()
                                    }
                                }) {Text("Копировать")}
                                TextButton(onClick={stopSelection();sheet="TEXT"}) {Text("Текст страницы")}
                                CatalogAction(Icons.Outlined.Check,"Готово",onClick=::stopSelection)
                            }
                        }
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            TextButton(onClick={jump=(current+1).toString();sheet="JUMP"},modifier=Modifier.weight(1f)){Text("Страница ${current+1} из $pages",maxLines=1)}
                            IconButton(onClick={zoom=(zoom-.5f).coerceAtLeast(1f);if(zoom==1f && !horizontalLocked)pan=Offset.Zero},enabled=zoom>1f){Icon(Icons.Outlined.Remove,"Уменьшить")}
                            TextButton(onClick={zoom=1f;pan=Offset.Zero}){Text("${(zoom*100).roundToInt()}%")}
                            IconButton(onClick={zoom=(zoom+.5f).coerceAtMost(5f)},enabled=zoom<5f){Icon(Icons.Outlined.Add,"Увеличить")}
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            FilterChip(selected=horizontalLocked,onClick={horizontalLocked=!horizontalLocked},label={Text("Фиксация X")},leadingIcon={Icon(if(horizontalLocked)Icons.Outlined.Lock else Icons.Outlined.LockOpen,null,Modifier.size(18.dp))},modifier=Modifier.weight(1f))
                            FilterChip(selected=(pageCrops[current] ?: PdfCrop())!=PdfCrop(),onClick={stopSelection();sheet="CROP"},label={Text("Редактор")},leadingIcon={Icon(Icons.Outlined.Crop,null,Modifier.size(18.dp))},modifier=Modifier.weight(1f))
                        }
                        TextButton(onClick={stopSelection();sheet="PAGE_EDIT"},modifier=Modifier.fillMaxWidth(),enabled=restored && authorized()){Icon(Icons.Outlined.Edit,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text(if(hiddenPages.isEmpty())"Редактировать страницы" else "Редактировать страницы · скрыто: ${hiddenPages.size}")}
                        AppSlider(value=if(visiblePages.size>1)pdfVisibleIndex(visiblePages,current).toFloat()/(visiblePages.size-1) else 0f,onValueChange={if(visiblePages.size>1)go(visiblePages[(it*(visiblePages.size-1)).roundToInt().coerceIn(0,visiblePages.lastIndex)])},enabled=visiblePages.size>1,modifier=Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                            IconButton(onClick={val page=current;horizontal=!horizontal;prefs.edit().putBoolean("horizontal",horizontal).apply();scope.launch {(if(horizontal)row else list).scrollToItem(pdfVisibleIndex(visiblePages,page))}}) {Icon(Icons.Default.SwapHoriz,"Вертикально / горизонтально")}
                            IconButton(onClick={night=!night;prefs.edit().putBoolean("night",night).apply()}) {Icon(Icons.Default.DarkMode,"Ночной / оригинальный режим")}
                            IconButton(onClick={rotation=(rotation+90)%360;pan=Offset.Zero}) {Icon(Icons.Default.RotateRight,"Повернуть")}
                            IconButton(onClick={sheet="OUTLINE"}) {Icon(Icons.Default.List,"Оглавление")}
                            IconButton(onClick={sheet="THUMBS"}) {Icon(Icons.Default.GridView,"Миниатюры страниц")}
                            IconButton(onClick={sheet="BOOKMARKS"}) {Icon(Icons.Default.Bookmarks,"Закладки")}
                            IconButton(onClick={
                                if(selectingText)stopSelection() else {selectingText=true;controls=true;selectionError=null}
                            }) {Icon(Icons.Default.TextFields,"Выделить текст на странице")}
                        }
                    }
                }
            }
        }
        if(sheet=="JUMP") ArcanumAlertDialog(onDismissRequest={sheet=null},title={Text("Перейти к странице")},
            text={OutlinedTextField(jump,{jump=it.filter(Char::isDigit).take(9)},singleLine=true)},
            confirmButton={PrimaryAction(enabled=jump.toIntOrNull()?.let {it in 1..pages}==true,onClick={go(jump.toInt()-1);sheet=null}) {Text("Перейти")}},
            dismissButton={SecondaryAction(onClick={sheet=null}) {Text("Отмена")}})
        val pdf=session
        if(pdf!=null && pages>0 && restored && sheet in setOf("CROP","PAGE_EDIT","COVER"))PdfDocumentEditor(pdf,pages,current,rotation,pageCrops,hiddenPages,coverSpec,
            initialMode=when(sheet){"PAGE_EDIT"->"PAGES";"COVER"->"COVER";else->"CROP"},authorized=authorized,persistent=catalog!=null && item.trashedAt==null,onClose={sheet=null},
            onSave={nextCrops,nextHidden,nextCover->
                val anchor=current
                requireCatalogAccess(authorized)
                if(catalog!=null && item.trashedAt==null)catalog.withTransaction{
                    val changes=(pageCrops.keys+nextCrops.keys).filter{pageCrops[it]!=nextCrops[it]}.map{p->
                        val c=nextCrops[p] ?: PdfCrop()
                        PdfPageCropEntity(item.id,p,c.left,c.top,c.right,c.bottom)
                    }
                    if(changes.isNotEmpty())catalog.pdfReadingDao().savePageCrops(item.id,pages,changes,authorized)
                    if(nextHidden!=hiddenPages)catalog.pdfReadingDao().saveHiddenPages(item.id,pages,nextHidden,authorized)
                    if(nextCover!=coverSpec){
                        val live=requireNotNull(catalog.mediaDao().find(item.id))
                        require(live.sha256==item.sha256 && live.sizeBytes==item.sizeBytes && (nextCover==null || nextCover.page in 0 until pages))
                        check(catalog.mediaDao().updatePdfCover(item.id,live.sha256,live.sizeBytes,live.coverRevision,nextCover?.encode())==1)
                    }
                    requireCatalogAccess(authorized)
                }
                requireCatalogAccess(authorized)
                pageCrops=nextCrops;hiddenPages=nextHidden;coverSpec=nextCover
                zoom=1f;pan=Offset.Zero;horizontal=false;sheet=null
                val shown=pdfVisiblePages(pages,nextHidden)
                scope.launch{withFrameNanos{};list.scrollToItem(pdfVisibleIndex(shown,anchor))}
            })
        hiddenTarget?.let{target->
            ArcanumAlertDialog(onDismissRequest={if(!pageEditBusy)hiddenTarget=null},
                title={Text("Страница ${target+1} скрыта")},
                text={Column{Text("Восстановить страницу в области чтения?");if(pageEditError)ErrorNotice("Не удалось сохранить изменение")}},
                confirmButton={PrimaryAction(enabled=!pageEditBusy && authorized(),onClick={
                    pageEditBusy=true;pageEditError=false
                    scope.launch{try{applyHidden(hiddenPages-target,target);hiddenTarget=null}
                        catch(c:CancellationException){throw c}catch(_:Exception){pageEditError=true}finally{pageEditBusy=false}}
                }){Text("Восстановить")}},dismissButton={SecondaryAction(enabled=!pageEditBusy,onClick={hiddenTarget=null}){Text("Отмена")}})
        }
        if(pdf!=null && sheet in setOf("SEARCH","OUTLINE","THUMBS","TEXT","BOOKMARKS")) {
            ModalBottomSheet(onDismissRequest={sheet=null},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
                when(sheet) {
                    "SEARCH"->PdfSearchPanel(pdf,pages,authorized) {match->selectedMatch=match;go(match.page);sheet=null}
                    "OUTLINE"->PdfOutlinePanel(pdf) {page->go(page);sheet=null}
                    "THUMBS"->Column{
                        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
                            Text("Страницы · ${visiblePages.size}",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                            TextButton(onClick={sheet="PAGE_EDIT"},enabled=restored && authorized()){
                                Icon(Icons.Outlined.Edit,null,Modifier.size(18.dp));Spacer(Modifier.width(4.dp))
                                Text(if(hiddenPages.isEmpty())"Править" else "Скрыто: ${hiddenPages.size}")
                            }
                        }
                        LazyVerticalGrid(GridCells.Fixed(3),Modifier.fillMaxWidth().heightIn(max=480.dp)){
                            items(visiblePages.size,key={visiblePages[it]}){slot->
                                val index=visiblePages[slot]
                                Column(Modifier.padding(6.dp).clickable{go(index);sheet=null},horizontalAlignment=Alignment.CenterHorizontally){
                                    PdfNativeThumbnail(pdf,index);Text("${index+1}")
                                }
                            }
                        }
                    }
                    "TEXT"->PdfTextPanel(pdf,current)
                    "BOOKMARKS"->if(catalog!=null)PdfBookmarksPanel(catalog,item,pages,authorized,
                        onAdd={bookmarkEditor=PdfBookmarkEntity(UUID.randomUUID().toString(),item.id,"Страница ${current+1}",current,fraction,zoom,panX=pan.x,panY=pan.y,createdAt=System.currentTimeMillis())},
                        onEdit={bookmarkEditor=it},onGo={b->go(b.page,b.offset,b.zoom,Offset(b.panX,b.panY));sheet=null})
                    else->Unit
                }
                Spacer(Modifier.height(16.dp))
            }
        }
        bookmarkEditor?.let {bookmark->if(catalog!=null)PdfBookmarkEditor(catalog,bookmark,pages,authorized,onClose={bookmarkEditor=null})}
    }
}

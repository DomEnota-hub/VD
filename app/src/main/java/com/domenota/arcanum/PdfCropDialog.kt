package com.domenota.arcanum

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.designsystem.AppSlider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun PdfDocumentEditor(pdf:NativePdfSession,count:Int,initialPage:Int,rotation:Int,
    initialCrops:Map<Int,PdfCrop>,initialHidden:Set<Int>,initialCover:PdfCoverSpec?,
    initialMode:String,authorized:()->Boolean,persistent:Boolean,onClose:()->Unit,
    onSave:suspend(Map<Int,PdfCrop>,Set<Int>,PdfCoverSpec?)->Unit,
    onPhysicalEdit:(()->Unit)?=null){
    var crops by remember(pdf){mutableStateOf(initialCrops)}
    var hidden by remember(pdf){mutableStateOf(initialHidden)}
    var cover by remember(pdf){mutableStateOf(initialCover)}
    var mode by remember(pdf){mutableStateOf(initialMode)}
    var page by remember(pdf){mutableIntStateOf(initialPage.coerceIn(0,count-1))}
    var cropEpoch by remember(pdf){mutableIntStateOf(0)}
    var busy by remember(pdf){mutableStateOf(false)}
    var error by remember(pdf){mutableStateOf(false)}
    var discard by remember(pdf){mutableStateOf(false)}
    var pick by remember(pdf){mutableStateOf<String?>(null)}
    var precision by remember(pdf){mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val shown=remember(count,hidden){pdfVisiblePages(count,hidden)}
    val dirty=crops!=initialCrops || hidden!=initialHidden || cover!=initialCover
    fun close(){if(!busy){if(dirty)discard=true else onClose()}}
    if(!authorized())return
    val coverMode=mode=="COVER"
    val activePage=if(coverMode)cover?.page ?: 0 else page
    val shownRotation=if(coverMode)0 else rotation
    val target=pdfEditorCropTarget(mode,page,cover,rotation,cropEpoch)
    val area=target?.let{PdfEditorCropDraft(crops,cover).area(it)} ?: PdfCrop()
    // Read the live state at delivery, but never redirect a stale event.
    val applyArea:(PdfEditorCropTarget,PdfCrop)->Unit={event,next->
        if(authorized() && !busy && pick==null && !discard){
            val live=pdfEditorCropTarget(mode,page,cover,rotation,cropEpoch)
            val edited=PdfEditorCropDraft(crops,cover).apply(live,event,next,count)
            crops=edited.crops;cover=edited.cover
        }
    }
    val setArea:(PdfCrop)->Unit={next->target?.let{applyArea(it,next)}}
    if(pick==null && !discard)AssignmentDialog(onDismissRequest=::close,expanded=true,fullEditor=true,
        title={Row(verticalAlignment=Alignment.CenterVertically){Text("Редактор PDF",Modifier.weight(1f));if(dirty)Text("Изменено",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)}},
        text={
            Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    listOf("CROP" to "Обрезка","PAGES" to "Страницы","COVER" to "Обложка").forEach{(key,label)->
                        FilterChip(selected=mode==key,onClick={if(mode!=key){cropEpoch++;mode=key;precision=false;if(key=="CROP" && page in hidden)page=shown.first()}},
                            label={Text(label,maxLines=1)},enabled=!busy && (key!="COVER" || persistent),modifier=Modifier.weight(1f))
                    }
                }
                if(error)ErrorNotice("Не удалось сохранить изменения.")
                if(mode=="PAGES"){
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        Text("Скрыто: ${hidden.size} · Осталось: ${count-hidden.size}",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                        TextButton(enabled=!busy && hidden.isNotEmpty(),onClick={hidden=emptySet()}){Text("Восстановить все")}
                    }
                    PdfEditorGrid(pdf,(0 until count).toList(),hidden,!busy,Modifier.weight(1f),hiddenMode=true){p->
                        if(p in hidden)hidden=hidden-p else if(hidden.size<count-1)hidden=hidden+p
                    }
                    if(onPhysicalEdit!=null)OutlinedButton(enabled=!busy && !dirty && authorized(),onClick=onPhysicalEdit,modifier=Modifier.fillMaxWidth()){
                        Icon(Icons.Outlined.Edit,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text("Изменить сам PDF")
                    }
                }else{
                    val candidates=if(coverMode)(0 until count).toList() else shown
                    val index=candidates.indexOf(activePage).coerceAtLeast(0)
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                        IconButton(enabled=!busy && index>0,onClick={val p=candidates[index-1];cropEpoch++;if(coverMode)cover=PdfCoverSpec(p) else page=p}){Icon(Icons.Outlined.ChevronLeft,"Предыдущая страница")}
                        TextButton(enabled=!busy,onClick={pick=if(coverMode)"COVER" else "PAGE"}){Text("Страница ${activePage+1} из $count")}
                        IconButton(enabled=!busy && index<candidates.lastIndex,onClick={val p=candidates[index+1];cropEpoch++;if(coverMode)cover=PdfCoverSpec(p) else page=p}){Icon(Icons.Outlined.ChevronRight,"Следующая страница")}
                    }
                    val previewTarget=requireNotNull(target)
                    key(previewTarget){
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()){
                            if(maxWidth>maxHeight*1.35f && precision){
                                Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    PdfCropPreview(pdf,previewTarget,area,!busy,Modifier.weight(1f).fillMaxHeight(),applyArea)
                                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){PdfPrecision(area,setArea)}
                                }
                            }else if(precision){
                                Column(Modifier.fillMaxSize()){
                                    PdfCropPreview(pdf,previewTarget,area,!busy,Modifier.weight(1f).fillMaxWidth(),applyArea)
                                    Column(Modifier.heightIn(max=140.dp).verticalScroll(rememberScrollState())){PdfPrecision(area,setArea)}
                                }
                            }else PdfCropPreview(pdf,previewTarget,area,!busy,Modifier.fillMaxSize(),applyArea)
                        }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                        TextButton(enabled=!busy,onClick={setArea(area.copy(left=0f,right=.5f))}){Text("Левая")}
                        TextButton(enabled=!busy,onClick={setArea(area.copy(left=.5f,right=1f))}){Text("Правая")}
                        TextButton(enabled=!busy,onClick={if(coverMode){cropEpoch++;cover=null}else setArea(PdfCrop())}){Text("Сброс")}
                        IconButton(enabled=!busy,onClick={precision=!precision}){Icon(Icons.Outlined.Tune,"Точная настройка",tint=if(precision)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)}
                    }
                    if(!coverMode)OutlinedButton(enabled=!busy,onClick={pick="BATCH"},modifier=Modifier.fillMaxWidth()){Text("Применить к страницам")}
                }
                Text(if(persistent)"Настройки чтения и обложка сохраняются. Исходный PDF не меняется." else "Настройки только на время просмотра.",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },confirmButton={PrimaryAction(enabled=dirty && !busy && authorized(),onClick={
            busy=true;error=false
            scope.launch{try{onSave(crops,hidden,cover)}catch(c:CancellationException){throw c}catch(_:Exception){error=true}finally{busy=false}}
        }){Text("Сохранить")}},dismissButton={SecondaryAction(enabled=!busy,onClick=::close){Text("Отмена")}})
    if(discard)ArcanumAlertDialog(onDismissRequest={discard=false},title={Text("Не сохранять изменения?")},
        text={Text("Изменения в редакторе будут отменены.")},confirmButton={PrimaryAction(onClick=onClose){Text("Не сохранять")}},
        dismissButton={SecondaryAction(onClick={discard=false}){Text("Вернуться")}})
    pick?.let{kind->
        PdfEditorPagePicker(pdf,if(kind=="COVER")(0 until count).toList() else shown,
            if(kind=="BATCH")setOf(page) else setOf(activePage),kind=="BATCH",authorized,onClose={pick=null},onApply={selected->
                when(kind){
                    "BATCH"->crops=applyPdfCrop(crops,selected,area.rotated(-shownRotation),count)
                    "COVER"->{cropEpoch++;cover=PdfCoverSpec(selected.first())}
                    else->{cropEpoch++;page=selected.first()}
                }
                pick=null
            },count=count)
    }
}
@Composable
private fun PdfEditorPagePicker(pdf:NativePdfSession,pages:List<Int>,initial:Set<Int>,multiple:Boolean,authorized:()->Boolean,
    onClose:()->Unit,onApply:(Set<Int>)->Unit,count:Int){
    var selected by remember{mutableStateOf(initial.intersect(pages.toSet()))}
    var range by remember{mutableStateOf("")}
    val parsed=remember(range,count){pdfPageRange(range,count)}
    AssignmentDialog(onDismissRequest=onClose,expanded=true,fullEditor=true,title={Text(if(multiple)"Выбрать страницы · ${selected.size}" else "Выбрать страницу")},text={
        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(4.dp)){
            if(multiple){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                    TextButton(onClick={selected=pages.toSet()}){Text("Все")}
                    TextButton(onClick={selected=emptySet()}){Text("Снять")}
                    TextButton(onClick={selected=pages.filter{it%2==0}.toSet()}){Text("Нечёт.")}
                    TextButton(onClick={selected=pages.filter{it%2==1}.toSet()}){Text("Чёт.")}
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    OutlinedTextField(range,{range=it.take(200)},singleLine=true,placeholder={Text("1, 3-8")},modifier=Modifier.weight(1f),isError=range.isNotBlank() && parsed==null)
                    TextButton(enabled=parsed!=null,onClick={selected=selected+parsed.orEmpty().intersect(pages.toSet())}){Text("Добавить")}
                }
            }
            PdfEditorGrid(pdf,pages,selected,authorized(),Modifier.weight(1f)){p->selected=if(multiple){if(p in selected)selected-p else selected+p}else setOf(p)}
        }
    },confirmButton={PrimaryAction(enabled=selected.isNotEmpty() && authorized(),onClick={if(authorized())onApply(selected)}){Text("Применить")}},
        dismissButton={SecondaryAction(onClick=onClose){Text("Отмена")}})
}
@Composable
private fun PdfEditorGrid(pdf:NativePdfSession,pages:List<Int>,selected:Set<Int>,enabled:Boolean,modifier:Modifier,hiddenMode:Boolean=false,onToggle:(Int)->Unit){
    LazyVerticalGrid(GridCells.Adaptive(100.dp),modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        items(pages,key={it}){p->
            val checked=p in selected
            OutlinedCard(Modifier.fillMaxWidth().clickable(enabled=enabled){onToggle(p)},border=androidx.compose.foundation.BorderStroke(1.dp,if(checked)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)){
                Box(Modifier.fillMaxWidth().padding(4.dp)){
                    Box(Modifier.alpha(if(hiddenMode && checked).35f else 1f)){PdfNativeThumbnail(pdf,p)}
                    Checkbox(checked=checked,onCheckedChange={onToggle(p)},enabled=enabled,modifier=Modifier.align(Alignment.TopEnd))
                }
                Text(if(hiddenMode && checked)"${p+1} · скрыта" else "${p+1}",Modifier.padding(6.dp),style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}
@Composable
private fun PdfCropPreview(pdf:NativePdfSession,target:PdfEditorCropTarget,area:PdfCrop,enabled:Boolean,modifier:Modifier,
    onChange:(PdfEditorCropTarget,PdfCrop)->Unit){
    var image by remember(pdf,target.page){mutableStateOf<Bitmap?>(null)}
    LaunchedEffect(pdf,target.page){try{image=pdf.page(target.page,1536)}catch(c:CancellationException){throw c}catch(_:Exception){}}
    PdfCropCanvas(image,target,area,enabled,modifier,onChange)
}

/** The actual gesture surface is testable without opening a native PDF. */
@Composable
internal fun PdfCropCanvas(image:Bitmap?,target:PdfEditorCropTarget,area:PdfCrop,enabled:Boolean,modifier:Modifier,
    onChange:(PdfEditorCropTarget,PdfCrop)->Unit){
    val rotation=target.rotation
    val latest by rememberUpdatedState(area)
    val update by rememberUpdatedState(onChange)
    val accent=MaterialTheme.colorScheme.primary
    Canvas(modifier.pointerInput(image,target,enabled){
        val b=image ?: return@pointerInput
        if(!enabled)return@pointerInput
        val turned=rotation%180!=0
        val a=if(turned)b.height.toFloat()/b.width else b.width.toFloat()/b.height
        awaitEachGesture{
            val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
            if(down.isConsumed)return@awaitEachGesture
            // Pointer coroutine may outlive a measurement. Resolve bounds at
            // the actual down event, not when the coroutine was launched.
            val measured=size
            val bounds=pdfCropPreviewBounds(measured.width.toFloat(),measured.height.toFloat(),a,24.dp.toPx())
                ?: return@awaitEachGesture
            val original=latest
            val handle=bounds.handle(original,down.position.x,down.position.y,40.dp.toPx())
                ?: return@awaitEachGesture
            down.consume()
            while(true){
                val event=awaitPointerEvent(PointerEventPass.Initial)
                val change=event.changes.firstOrNull{it.id==down.id} ?: break
                if(!change.pressed || change.isConsumed || size!=measured)break
                val delta=change.position-down.position
                change.consume()
                update(target,original.drag(handle,delta.x/bounds.width,delta.y/bounds.height))
            }
        }
    }){
        val b=image ?: return@Canvas
        val turned=rotation%180!=0
        val a=if(turned)b.height.toFloat()/b.width else b.width.toFloat()/b.height
        val bounds=pdfCropPreviewBounds(size.width,size.height,a,24.dp.toPx()) ?: return@Canvas
        val w=bounds.width;val h=bounds.height
        val x=bounds.x;val y=bounds.y
        val bw=if(turned)h else w;val bh=if(turned)w else h
        rotate(rotation.toFloat(),pivot=Offset(size.width/2f,size.height/2f)){
            drawImage(b.asImageBitmap(),dstOffset=IntOffset(((size.width-bw)/2f).roundToInt(),((size.height-bh)/2f).roundToInt()),
                dstSize=IntSize(bw.roundToInt().coerceAtLeast(1),bh.roundToInt().coerceAtLeast(1)))
        }
        val l=x+w*area.left;val r=x+w*area.right;val t=y+h*area.top;val bot=y+h*area.bottom
        val shade=Color.Black.copy(alpha=.65f)
        drawRect(shade,Offset(x,y),Size(w*area.left,h))
        drawRect(shade,Offset(r,y),Size(w*(1f-area.right),h))
        drawRect(shade,Offset(l,y),Size(r-l,h*area.top))
        drawRect(shade,Offset(l,bot),Size(r-l,h*(1f-area.bottom)))
        drawRect(accent,Offset(l,t),Size(r-l,bot-t),style=Stroke(2.dp.toPx()))
        for(px in listOf(l,(l+r)/2f,r))for(py in listOf(t,(t+bot)/2f,bot)){
            if(px==(l+r)/2f && py==(t+bot)/2f)continue
            drawCircle(accent,5.dp.toPx(),Offset(px,py))
        }
    }
}
@Composable
private fun PdfPrecision(area:PdfCrop,onChange:(PdfCrop)->Unit){
    PdfCropBoundary("Левая",area.left){onChange(area.withLeft(it))}
    PdfCropBoundary("Правая",area.right){onChange(area.withRight(it))}
    PdfCropBoundary("Верхняя",area.top){onChange(area.withTop(it))}
    PdfCropBoundary("Нижняя",area.bottom){onChange(area.withBottom(it))}
}
@Composable
private fun PdfCropBoundary(label:String,value:Float,onValue:(Float)->Unit){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text("$label: "+java.lang.String.format(java.util.Locale.forLanguageTag("ru"),"%.1f%%",value*100f),Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
        IconButton(onClick={onValue((value-.005f).coerceAtLeast(0f))}){Icon(Icons.Outlined.Remove,"$label: уменьшить на 0,5%")}
        IconButton(onClick={onValue((value+.005f).coerceAtMost(1f))}){Icon(Icons.Outlined.Add,"$label: увеличить на 0,5%")}
    }
    AppSlider(value=value,onValueChange=onValue,valueRange=0f..1f,modifier=Modifier.fillMaxWidth())
}

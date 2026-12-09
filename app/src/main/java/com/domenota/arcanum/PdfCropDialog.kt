package com.domenota.arcanum

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.designsystem.AppSlider
import kotlinx.coroutines.CancellationException
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun PdfCropDialog(pdf:NativePdfSession,page:Int,rotation:Int,current:PdfCrop,authorized:()->Boolean,
    onClose:()->Unit,onApply:(PdfCrop,Boolean)->Unit){
    var draft by remember(pdf,page){mutableStateOf(current)}
    var all by remember(pdf,page){mutableStateOf(false)}
    var verticalEdges by remember{mutableStateOf(false)}
    var image by remember(pdf,page){mutableStateOf<Bitmap?>(null)}
    val latestDraft by rememberUpdatedState(draft)
    LaunchedEffect(pdf,page){
        try{if(authorized()){val frame=pdf.page(page,1024);if(authorized())image=frame}}
        catch(c:CancellationException){throw c}catch(_:Exception){}
    }
    AssignmentDialog(onDismissRequest=onClose,expanded=true,title={Text("Область чтения · ${page+1}")},text={
        BoxWithConstraints(Modifier.fillMaxSize()){
            val compact=maxHeight<430.dp
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(3.dp)){
                val accent=MaterialTheme.colorScheme.primary
                Canvas(Modifier.fillMaxWidth().height(if(compact)118.dp else 218.dp).pointerInput(image,rotation,verticalEdges){
                    val b=image ?: return@pointerInput
                    val turned=rotation%180!=0
                    val a=if(turned)b.height.toFloat()/b.width else b.width.toFloat()/b.height
                    val w=minOf(size.width.toFloat(),size.height*a);val h=w/a
                    if(w<=0f || h<=0f)return@pointerInput
                    val x=(size.width-w)/2f;val y=(size.height-h)/2f
                    var first=true
                    detectDragGestures(onDragStart={point->
                        val f=if(verticalEdges)((point.y-y)/h).coerceIn(0f,1f) else ((point.x-x)/w).coerceIn(0f,1f)
                        first=if(verticalEdges)abs(f-latestDraft.top)<=abs(f-latestDraft.bottom) else abs(f-latestDraft.left)<=abs(f-latestDraft.right)
                    }){change,_->
                        change.consume()
                        val f=if(verticalEdges)((change.position.y-y)/h).coerceIn(0f,1f) else ((change.position.x-x)/w).coerceIn(0f,1f)
                        draft=if(verticalEdges){if(first)latestDraft.withTop(f) else latestDraft.withBottom(f)}
                            else if(first)latestDraft.withLeft(f) else latestDraft.withRight(f)
                    }
                }){
                    val b=image
                    if(b!=null){
                        val turned=rotation%180!=0
                        val a=if(turned)b.height.toFloat()/b.width else b.width.toFloat()/b.height
                        val w=minOf(size.width,size.height*a);val h=w/a
                        val x=(size.width-w)/2f;val y=(size.height-h)/2f
                        val bw=if(turned)h else w;val bh=if(turned)w else h
                        rotate(rotation.toFloat(),pivot=Offset(size.width/2f,size.height/2f)){
                            drawImage(b.asImageBitmap(),dstOffset=IntOffset(((size.width-bw)/2f).roundToInt(),((size.height-bh)/2f).roundToInt()),
                                dstSize=IntSize(bw.roundToInt().coerceAtLeast(1),bh.roundToInt().coerceAtLeast(1)))
                        }
                        val shade=Color.Black.copy(alpha=.65f)
                        drawRect(shade,Offset(x,y),Size(w*draft.left,h))
                        drawRect(shade,Offset(x+w*draft.right,y),Size(w*(1f-draft.right),h))
                        drawRect(shade,Offset(x+w*draft.left,y),Size(w*draft.width,h*draft.top))
                        drawRect(shade,Offset(x+w*draft.left,y+h*draft.bottom),Size(w*draft.width,h*(1f-draft.bottom)))
                        for(edge in listOf(draft.left,draft.right))drawLine(accent.copy(alpha=if(verticalEdges).5f else 1f),Offset(x+w*edge,y+h*draft.top),Offset(x+w*edge,y+h*draft.bottom),strokeWidth=2.dp.toPx())
                        for(edge in listOf(draft.top,draft.bottom))drawLine(accent.copy(alpha=if(verticalEdges)1f else .5f),Offset(x+w*draft.left,y+h*edge),Offset(x+w*draft.right,y+h*edge),strokeWidth=2.dp.toPx())
                    }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                    TextButton(onClick={draft=draft.copy(left=0f,right=.5f);verticalEdges=false}){Text("Левая")}
                    TextButton(onClick={draft=draft.copy(left=.5f,right=1f);verticalEdges=false}){Text("Правая")}
                    TextButton(onClick={draft=PdfCrop()}){Text("Сброс")}
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    FilterChip(selected=!verticalEdges,onClick={verticalEdges=false},label={Text("Слева / справа")},modifier=Modifier.weight(1f))
                    FilterChip(selected=verticalEdges,onClick={verticalEdges=true},label={Text("Сверху / снизу")},modifier=Modifier.weight(1f))
                }
                Text("Перетащите границы или уточните положение с шагом 0,5%.",style=MaterialTheme.typography.bodySmall)
                if(verticalEdges){
                    PdfCropBoundary("Верхняя",draft.top){draft=draft.withTop(it)}
                    PdfCropBoundary("Нижняя",draft.bottom){draft=draft.withBottom(it)}
                }else{
                    PdfCropBoundary("Левая",draft.left){draft=draft.withLeft(it)}
                    PdfCropBoundary("Правая",draft.right){draft=draft.withRight(it)}
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(checked=all,onCheckedChange={all=it});Text("Применить ко всем страницам",style=MaterialTheme.typography.bodyMedium)
                }
                Text("Только для текущего просмотра. Исходный PDF не меняется.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    },confirmButton={PrimaryAction(enabled=authorized(),onClick={if(authorized())onApply(draft,all)}){Text("Применить")}},
    dismissButton={SecondaryAction(onClick=onClose){Text("Отмена")}})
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

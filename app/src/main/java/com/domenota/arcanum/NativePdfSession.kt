package com.domenota.arcanum

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.pdf.PdfEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

/** A single seekable document, bounded bitmaps and serialized native access.
 * Passwords are only used for open; they are never saved or logged. */
internal class NativePdfSession private constructor(private val engine: PdfEngine,private val authorized: ()->Boolean) {
    private val closed=AtomicBoolean(false)
    private val mutex=Mutex()
    private val cache=object: LruCache<String,Bitmap>(16*1024*1024) {
        override fun sizeOf(key: String,value: Bitmap)=value.allocationByteCount
    }
    private fun access() {if(closed.get() || !authorized())throw ImportAccessDenied()}
    private suspend fun <T> read(block: (PdfEngine)->T): T=withContext(Dispatchers.IO) {
        mutex.withLock {
            currentCoroutineContext().ensureActive();access()
            val result=block(engine)
            try {currentCoroutineContext().ensureActive();access();result}
            catch(error: Throwable) {if(result is Bitmap)result.recycle();throw error}
        }
    }
    suspend fun count()=read {it.pageCount()}
    suspend fun size(index: Int)=read {it.pageSize(index)}
    suspend fun textLength(index: Int)=read {it.textLength(index)}
    suspend fun text(index: Int,start: Int,length: Int)=read {it.textRange(index,start,length)}
    suspend fun search(page: Int,query: String,start: Int,limit: Int)=read {it.search(page,query,start,limit)}
    suspend fun outline()=read {it.outline()}
    suspend fun characterAt(index: Int,x: Float,y: Float)=read {it.characterAt(index,x,y)}
    suspend fun selection(index: Int,anchor: Int,end: Int)=read {it.select(index,anchor,end)}
    suspend fun page(index: Int,maxSide: Int=1536): Bitmap {
        access();val key="$index:$maxSide"
        cache.get(key)?.let {access();return it}
        val result=read {it.render(index,maxSide,false)}
        access();cache.put(key,result);return result
    }
    suspend fun tile(index: Int,width: Int,height: Int,fullWidth: Int,fullHeight: Int,x: Int,y: Int): Bitmap=
        read {it.renderTile(index,width,height,fullWidth,fullHeight,x,y,false)}
    private var closeJob: Job?=null
    @Synchronized private fun beginClose():Job {
        closeJob?.let{return it}
        closed.set(true)
        cache.evictAll()
        // Cleanup only; the physical editor awaits this exact job before swapping.
        return closer.launch {mutex.withLock {engine.close()}}.also{closeJob=it}
    }
    fun close() {beginClose()}
    suspend fun closeAndJoin() {beginClose().join()}
    companion object {
        private val closer=CoroutineScope(SupervisorJob()+Dispatchers.IO)
        suspend fun open(context: Context,item: MediaEntity,password: String?,authorized: ()->Boolean): NativePdfSession=withContext(Dispatchers.IO) {
            if(!authorized())throw ImportAccessDenied()
            val file=ownedViewerFile(context,item,"PDF")
            val engine=PdfEngine(context.applicationContext,file,password)
            try {
                currentCoroutineContext().ensureActive();if(!authorized())throw ImportAccessDenied()
                NativePdfSession(engine,authorized)
            } catch(error: Throwable) {engine.close();throw error}
        }
    }
}

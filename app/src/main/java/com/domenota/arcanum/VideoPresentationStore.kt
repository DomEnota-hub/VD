package com.domenota.arcanum

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.domenota.arcanum.database.*
import androidx.room.withTransaction
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import kotlin.random.Random

internal data class PreviewInterval(val startMs:Long,val lengthMs:Long)
internal fun sampleVideoIntervals(duration:Long,random:Random=Random.Default):List<PreviewInterval>{
    require(duration>0)
    if(duration<=4000)return listOf(PreviewInterval(0,duration))
    val (count,length)=when {
        duration<=15000->2 to 2000L
        duration<=60000->3 to 2000L
        duration<=300000->4 to 3000L
        duration<=1800000->5 to 3000L
        else->6 to 3000L
    }
    return List(count){i->
        val low=duration/count*i+(duration%count*i)/count
        val high=duration/count*(i+1)+(duration%count*(i+1))/count
        val last=high-length
        require(last>=low)
        PreviewInterval(if(last==low)low else random.nextLong(low,last+1),length)
    }
}
internal fun videoIdentity(item:MediaEntity):String="${item.id}|${requireNotNull(item.sha256)}|${item.sizeBytes}"
internal fun videoDigest(value:String):String=MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
internal fun encodeVideoPlan(item:MediaEntity,duration:Long,intervals:List<PreviewInterval>):String =
    "1|${videoDigest(videoIdentity(item))}|$duration|"+intervals.joinToString(";"){"${it.startMs},${it.lengthMs}"}
internal fun decodeVideoPlan(item:MediaEntity,duration:Long,encoded:String?):List<PreviewInterval>? = runCatching {
    val parts=requireNotNull(encoded).split('|',limit=4)
    require(parts.size==4 && parts[0]=="1" && parts[1]==videoDigest(videoIdentity(item)) && parts[2].toLong()==duration)
    val intervals=parts[3].split(';').map{val pair=it.split(',');require(pair.size==2);PreviewInterval(pair[0].toLong(),pair[1].toLong())}
    val expected=sampleVideoIntervals(duration,Random(0))
    require(intervals.size==expected.size && intervals.zip(expected).all{(actual,reference)->actual.lengthMs==reference.lengthMs})
    var end=0L
    intervals.forEach{require(it.startMs>=end && it.lengthMs>0 && it.startMs<=duration-it.lengthMs);end=it.startMs+it.lengthMs}
    intervals
}.getOrNull()

internal fun videoDerivedDirectory(context:Context,cache:Boolean,create:Boolean=true):File {
    val parent=(if(cache)context.cacheDir else context.filesDir).canonicalFile
    val root=File(parent,if(cache)"video-previews" else "video-covers")
    if(create && !root.isDirectory)root.mkdirs()
    check(root.canonicalFile==root.absoluteFile && (!root.exists() || Files.isDirectory(root.toPath(),NOFOLLOW_LINKS)))
    return root
}
internal fun preparedPreviewDirectory(context:Context,create:Boolean=true):File {
    val parent=context.filesDir.canonicalFile
    val root=File(parent,"prepared-video-previews")
    if(create && !root.isDirectory)check(root.mkdirs() || root.isDirectory)
    check(root.canonicalFile==root.absoluteFile && (!root.exists() || Files.isDirectory(root.toPath(),NOFOLLOW_LINKS)))
    return root
}
internal fun coverFile(context:Context,item:MediaEntity,revision:Long):File =
    File(videoDerivedDirectory(context,false),"${videoDigest(item.id)}-${videoDigest(videoIdentity(item))}-$revision.jpg")

internal object VideoPresentationStore {
    private val lock=Mutex()
    suspend fun save(context:Context,catalog:CatalogDatabase,item:MediaEntity,timeMs:Long?,bitmap:Bitmap?,authorized:()->Boolean):MediaEntity =
        withContext(Dispatchers.IO){lock.withLock{
            requireCatalogAccess(authorized);val current=requireNotNull(catalog.mediaDao().find(item.id))
            check(current.trashedAt==null && videoIdentity(current)==videoIdentity(item) && current.coverRevision==item.coverRevision)
            ownedViewerFile(context,current,"VIDEO")
            if(timeMs!=null)require(timeMs>=0 && timeMs<(current.durationMs ?: Long.MAX_VALUE) && bitmap!=null)
            if(bitmap!=null)require(bitmap.width in 1..1024 && bitmap.height in 1..1024)
            val revision=maxOf(System.currentTimeMillis(),Math.addExact(current.coverRevision,1L))
            val output=if(bitmap!=null)coverFile(context,current,revision)else null
            var committed=false
            try {
                if(output!=null){
                    val temp=File.createTempFile("cover-", ".tmp",output.parentFile)
                    try {
                        FileOutputStream(temp).use{check(requireNotNull(bitmap).compress(Bitmap.CompressFormat.JPEG,94,it));it.fd.sync()}
                        requireCatalogAccess(authorized)
                        check(temp.renameTo(output))
                    }finally{temp.delete()}
                }
                catalog.withTransaction {
                    requireCatalogAccess(authorized)
                    check(catalog.mediaDao().updateVideoCover(current.id,requireNotNull(current.sha256),current.sizeBytes,current.coverRevision,timeMs,revision)==1)
                    requireCatalogAccess(authorized)
                }
                committed=true
                val prefix=videoDigest(current.id)+"-"
                videoDerivedDirectory(context,false).listFiles()?.filter{it.name.startsWith(prefix) && it!=output && Files.isRegularFile(it.toPath(),NOFOLLOW_LINKS)}?.forEach{it.delete()}
                requireNotNull(catalog.mediaDao().find(current.id))
            }finally{if(!committed)output?.delete()}
        }}
    fun read(context:Context,item:MediaEntity,maxSide:Int):Bitmap? {
        if(item.coverRevision<=0 || item.sha256==null)return null
        val file=coverFile(context,item,item.coverRevision)
        if(!Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS))return null
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeFile(file.path,bounds)
        if(bounds.outWidth !in 1..1024 || bounds.outHeight !in 1..1024)return null
        val sample=when {maxSide<=320 && maxOf(bounds.outWidth,bounds.outHeight)>=640->2;else->1}
        return BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply{inSampleSize=sample})
    }
    suspend fun remove(context:Context,id:String,authorized:()->Boolean)=withContext(Dispatchers.IO){lock.withLock{
        requireCatalogAccess(authorized)
        val prefix=videoDigest(id)+"-"
        for(root in listOf(videoDerivedDirectory(context,false,false),videoDerivedDirectory(context,true,false),preparedPreviewDirectory(context,false))){
            root.listFiles()?.filter{it.name.startsWith(prefix) && Files.isRegularFile(it.toPath(),NOFOLLOW_LINKS)}?.forEach{
                requireCatalogAccess(authorized);check(it.delete() || !it.exists())
            }
        }
    }}
}

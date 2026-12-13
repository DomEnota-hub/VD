package com.domenota.arcanum

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.storage.PrivateFileStore
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal enum class IntegrityLevel { QUICK, DEEP }
internal enum class IntegrityStatus { OK, DAMAGED, REVIEW }
internal enum class IntegrityCode {
    OK, MISSING, EMPTY, SIZE_MISMATCH, HASH_MISMATCH, NO_HASH,
    NO_VIDEO, NO_SAMPLES, ENCRYPTED, CONTAINER, DECODER, NO_OUTPUT, EARLY_END, STALLED, CHANGED, UNREADABLE
}
internal data class IntegrityStamp(val length:Long,val modified:Long)
internal data class IntegrityResult(
    val storage:String, val sha:String?, val expectedSize:Long, val stamp:IntegrityStamp,
    val level:IntegrityLevel, val status:IntegrityStatus, val code:IntegrityCode,
    val positionMs:Long?=null, val checkedAt:Long=System.currentTimeMillis()
) {
    fun matches(row:MediaEntity,actual:IntegrityStamp?=null) =
        row.storageName==storage && row.sha256==sha && row.sizeBytes==expectedSize &&
            (actual==null || actual==stamp)
    fun covers(level:IntegrityLevel)=this.level==IntegrityLevel.DEEP || level==IntegrityLevel.QUICK
}
internal fun integrityStamp(file:File)=if(file.isFile)IntegrityStamp(file.length(),file.lastModified())
    else IntegrityStamp(-1,-1)
internal fun integrityHashStatus(expected:Long,actual:Long,sha:String?,hash:String):IntegrityCode = when {
    actual==0L -> IntegrityCode.EMPTY
    actual!=expected -> IntegrityCode.SIZE_MISMATCH
    sha!=null && !sha.equals(hash,ignoreCase=true) -> IntegrityCode.HASH_MISMATCH
    sha==null -> IntegrityCode.NO_HASH
    else -> IntegrityCode.OK
}
internal fun integrityEarlyEnd(durationUs:Long,firstUs:Long,lastUs:Long):Boolean {
    if(durationUs<=0 || firstUs<0 || lastUs<firstUs)return false
    val covered=maxOf(lastUs,lastUs-firstUs)
    return durationUs-covered>maxOf(2_000_000L,durationUs/50)
}
private class IntegrityIssue(val code:IntegrityCode,val position:Long?=null):Exception()

/** Read-only, single-decoder scan. No frame files, player, network, or original writes.
 * A platform decoder may conceal damage: ambiguous failures are REVIEW, not proof.
 */
internal class VideoIntegrityScanner(context:Context) {
    private val files=PrivateFileStore(context.applicationContext)
    fun stamp(row:MediaEntity):IntegrityStamp?=try{integrityStamp(files.fileByStorageName(row.storageName))}
        catch(_:Exception){null}

    suspend fun check(row:MediaEntity,level:IntegrityLevel,gate:()->Unit,
        progress:(Int)->Unit={}):IntegrityResult {
        val coroutine=currentCoroutineContext()
        fun access(){coroutine.ensureActive();gate()}
        access()
        val file=try{files.fileByStorageName(row.storageName)}catch(_:Exception){null}
        val before=file?.let(::integrityStamp) ?: IntegrityStamp(-1,-1)
        fun result(status:IntegrityStatus,code:IntegrityCode,position:Long?=null)=
            IntegrityResult(row.storageName,row.sha256,row.sizeBytes,before,level,status,code,position)
        if(file==null)return result(IntegrityStatus.REVIEW,IntegrityCode.UNREADABLE)
        if(before.length<0)return result(IntegrityStatus.DAMAGED,IntegrityCode.MISSING)
        if(before.length==0L)return result(IntegrityStatus.DAMAGED,IntegrityCode.EMPTY)
        if(before.length!=row.sizeBytes)return result(IntegrityStatus.DAMAGED,IntegrityCode.SIZE_MISMATCH)
        var hashCode=IntegrityCode.OK
        var output:IntegrityResult
        try {
            // The import SHA is an independent byte-level baseline, not a proof of playable frames.
            val digest=MessageDigest.getInstance("SHA-256")
            var read=0L
            FileInputStream(file).use{input->
                val buffer=ByteArray(256*1024)
                while(true){
                    access()
                    val n=input.read(buffer)
                    if(n<0)break
                    if(n==0)continue
                    digest.update(buffer,0,n);read+=n
                    progress((read.toDouble()/before.length*20).toInt().coerceIn(0,20))
                }
            }
            access()
            val hash=digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
            hashCode=integrityHashStatus(row.sizeBytes,read,row.sha256,hash)
            if(hashCode in setOf(IntegrityCode.EMPTY,IntegrityCode.SIZE_MISMATCH,IntegrityCode.HASH_MISMATCH)){
                output=result(IntegrityStatus.DAMAGED,hashCode)
            }else{
                val tracks=try{tracks(file,::access)}catch(c:CancellationException){throw c}
                    catch(e:IntegrityIssue){throw e}catch(_:Exception){throw IntegrityIssue(IntegrityCode.CONTAINER)}
                tracks.forEachIndexed{index,track->
                    access()
                    val report:(Int)->Unit={percent->progress(20+((index+percent/100.0)*80/tracks.size).toInt().coerceIn(0,80))}
                    if(level==IntegrityLevel.QUICK)probe(file,track,::access) else decode(file,track,::access,report)
                    report(100)
                }
                output=if(hashCode==IntegrityCode.NO_HASH)result(IntegrityStatus.REVIEW,hashCode)
                    else result(IntegrityStatus.OK,IntegrityCode.OK)
            }
        }catch(c:CancellationException){throw c}
        catch(issue:IntegrityIssue){output=result(IntegrityStatus.REVIEW,issue.code,issue.position)}
        catch(_:Exception){output=result(IntegrityStatus.REVIEW,IntegrityCode.UNREADABLE)}
        access()
        // A concurrent replacement invalidates the verdict, even if a decoder completed.
        if(integrityStamp(file)!=before)return result(IntegrityStatus.REVIEW,IntegrityCode.CHANGED)
        progress(100)
        return output
    }
    private data class Track(val index:Int,val mime:String,val durationUs:Long)
    private fun <T> extractor(file:File,access:()->Unit,block:(MediaExtractor)->T):T {
        access()
        val extractor=MediaExtractor()
        try {
            return FileInputStream(file).use{input->
                extractor.setDataSource(input.fd)
                access();block(extractor)
            }
        }finally{extractor.release()}
    }
    private fun tracks(file:File,access:()->Unit):List<Track> = extractor(file,access){ex->
        val tracks=(0 until ex.trackCount).mapNotNull{index->
            val format=ex.getTrackFormat(index)
            val mime=format.getString(MediaFormat.KEY_MIME).orEmpty()
            if(!mime.startsWith("video/") && !mime.startsWith("audio/"))null
            else Track(index,mime,if(format.containsKey(MediaFormat.KEY_DURATION))format.getLong(MediaFormat.KEY_DURATION) else 0)
        }
        if(tracks.none{it.mime.startsWith("video/")})throw IntegrityIssue(IntegrityCode.NO_VIDEO)
        tracks
    }
    private fun probe(file:File,track:Track,access:()->Unit) {
        try {
            extractor(file,access){ex->
                ex.selectTrack(track.index)
                val format=ex.getTrackFormat(track.index)
                val capacity=if(format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE))
                    format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceIn(256*1024,16*1024*1024)
                    else 4*1024*1024
                val buffer=ByteBuffer.allocateDirect(capacity)
                val positions=if(track.durationUs>0)listOf(0L,track.durationUs/2,track.durationUs/10*9)else listOf(0L)
                for(position in positions){
                    access()
                    ex.seekTo(position,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    val pts=ex.sampleTime
                    if(pts<0 || ex.readSampleData(buffer,0)<=0)throw IntegrityIssue(IntegrityCode.NO_SAMPLES,position/1000)
                    if(ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED!=0)throw IntegrityIssue(IntegrityCode.ENCRYPTED,pts/1000)
                    buffer.clear()
                }
            }
        }catch(c:CancellationException){throw c}catch(e:IntegrityIssue){throw e}
        catch(_:Exception){throw IntegrityIssue(IntegrityCode.CONTAINER)}
    }
    private fun decode(file:File,track:Track,access:()->Unit,progress:(Int)->Unit) {
        var position:Long?=null
        try {
            extractor(file,access){ex->
                ex.selectTrack(track.index)
                val format=ex.getTrackFormat(track.index)
                if(track.mime.startsWith("video/"))format.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                    android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                val codec=MediaCodec.createDecoderByType(track.mime)
                try {
                    codec.configure(format,null,null,0)
                    codec.start()
                    val info=MediaCodec.BufferInfo()
                    var inputEnd=false;var outputEnd=false
                    var first=Long.MAX_VALUE;var last=-1L
                    var inputs=0L;var outputs=0L
                    var lastActivity=SystemClock.elapsedRealtime()
                    var reported=-1
                    while(!outputEnd){
                        access()
                        if(!inputEnd){
                            val slot=codec.dequeueInputBuffer(5_000)
                            if(slot>=0){
                                val buffer=checkNotNull(codec.getInputBuffer(slot))
                                buffer.clear()
                                val pts=ex.sampleTime
                                val count=if(pts<0)-1 else ex.readSampleData(buffer,0)
                                if(count<0){
                                    codec.queueInputBuffer(slot,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputEnd=true
                                }else{
                                    position=pts.coerceAtLeast(0)/1000
                                    val flags=ex.sampleFlags
                                    if(flags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED!=0)throw IntegrityIssue(IntegrityCode.ENCRYPTED,position)
                                    val codecFlags=if(flags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME!=0)MediaCodec.BUFFER_FLAG_PARTIAL_FRAME else 0
                                    codec.queueInputBuffer(slot,0,count,pts,codecFlags)
                                    first=minOf(first,pts);last=maxOf(last,pts);inputs++
                                    ex.advance()
                                }
                                lastActivity=SystemClock.elapsedRealtime()
                            }
                        }
                        val out=codec.dequeueOutputBuffer(info,5_000)
                        if(out>=0){
                            if(info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0)outputs++
                            outputEnd=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                            codec.releaseOutputBuffer(out,false)
                            lastActivity=SystemClock.elapsedRealtime()
                        }else if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)lastActivity=SystemClock.elapsedRealtime()
                        if(SystemClock.elapsedRealtime()-lastActivity>20_000)throw IntegrityIssue(IntegrityCode.STALLED,position)
                        if(track.durationUs>0 && last>=0){
                            val percent=(last.toDouble()/track.durationUs*100).toInt().coerceIn(0,99)
                            if(percent>reported){reported=percent;progress(percent)}
                        }
                    }
                    if(inputs==0L)throw IntegrityIssue(IntegrityCode.NO_SAMPLES,position)
                    if(outputs==0L)throw IntegrityIssue(IntegrityCode.NO_OUTPUT,position)
                    if(integrityEarlyEnd(track.durationUs,first,last))throw IntegrityIssue(IntegrityCode.EARLY_END,last/1000)
                }finally{runCatching{codec.stop()};codec.release()}
            }
        }catch(c:CancellationException){throw c}catch(e:IntegrityIssue){throw e}
        catch(_:Exception){throw IntegrityIssue(IntegrityCode.DECODER,position)}
    }
}

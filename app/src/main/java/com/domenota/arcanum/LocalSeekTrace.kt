package com.domenota.arcanum

import java.util.UUID
import kotlin.math.abs

/** Main-thread, latest-request-only diagnostic state. No file names or paths.
 * A seek discontinuity and a rendered-frame callback are distinct milestones.
 * Missing callbacks are reported as expired, not as successful fast seeks. */
internal class LocalSeekTrace {
    data class Request(val id:String,val target:Long,val started:Long,val precise:Boolean)
    data class Sample(val id:String,val elapsedMs:Long)
    private var request:Request?=null
    private var acknowledged=false
    private var readyReported=false
    fun begin(target:Long,now:Long,precise:Boolean):Request= Request(UUID.randomUUID().toString(),target,now,precise).also{
        request=it;acknowledged=false;readyReported=false
    }
    fun discontinuity(position:Long,now:Long):Sample?{
        val r=request ?: return null
        if(acknowledged || abs(position-r.target)>(if(r.precise)50L else 750L))return null
        acknowledged=true
        return sample(r,now)
    }
    fun ready(now:Long):Sample?{
        val r=request ?: return null
        if(!acknowledged || readyReported)return null
        readyReported=true
        return sample(r,now)
    }
    fun frame(now:Long):Sample?{
        val r=request ?: return null
        if(!acknowledged)return null
        clear();return sample(r,now)
    }
    fun expire(now:Long):Sample?{
        val r=request ?: return null
        if(now-r.started<2500L)return null
        clear();return sample(r,now)
    }
    fun clear(){request=null;acknowledged=false;readyReported=false}
    private fun sample(r:Request,now:Long)=Sample(r.id,(now-r.started).coerceAtLeast(0))
}

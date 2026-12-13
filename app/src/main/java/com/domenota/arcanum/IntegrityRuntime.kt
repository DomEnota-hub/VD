package com.domenota.arcanum

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import com.domenota.arcanum.database.MediaEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class IntegrityPlan(val id:String,val level:IntegrityLevel,val remaining:List<String>,
    val total:Int,val force:Boolean=false) {
    val completed get()=total-remaining.size
    companion object {
        fun create(level:IntegrityLevel,ids:List<String>,force:Boolean)=
            ids.distinct().let{IntegrityPlan(UUID.randomUUID().toString(),level,it,it.size,force)}
    }
}
internal data class IntegrityProgress(val running:Boolean=false,val starting:Boolean=false,
    val total:Int=0,val completed:Int=0,val percent:Int=0,val message:String?=null,val revision:Long=0)

/** No names, paths, or media bytes in notifications. One explicit memory-only start token.
 * The durable plan cannot authorize a worker by itself after process death. */
internal class IntegrityRuntime(private val now:()->Long=android.os.SystemClock::elapsedRealtime) {
    private data class Pending(val token:String,val plan:IntegrityPlan,val resume:Boolean,val at:Long)
    private var pending:Pending?=null
    private var active:String?=null
    private var stopping=false
    private var reason:String?=null
    private val mutable=MutableStateFlow(IntegrityProgress())
    val state=mutable.asStateFlow()
    @Synchronized fun issue(plan:IntegrityPlan,resume:Boolean,authorized:()->Boolean):String? {
        if(!authorized() || plan.remaining.isEmpty() || active!=null)return null
        pending?.let{if(now()-it.at in 0L..60_000L)return null}
        val token=UUID.randomUUID().toString()
        pending=Pending(token,plan,resume,now())
        mutable.value=mutable.value.copy(starting=true,message=null,total=plan.total,completed=plan.completed,percent=0)
        return token
    }
    @Synchronized fun take(token:String):Pair<IntegrityPlan,Boolean>? {
        val p=pending ?: return null
        if(p.token!=token)return null
        pending=null
        if(now()-p.at !in 0L..60_000L || active!=null){
            mutable.value=mutable.value.copy(starting=false,message="Запустите проверку повторно")
            return null
        }
        active=p.token;stopping=false;reason=null
        mutable.value=mutable.value.copy(starting=false,running=true,message=null)
        return p.plan to p.resume
    }
    @Synchronized fun startFailed(token:String){
        if(pending?.token!=token)return
        pending=null;mutable.value=mutable.value.copy(starting=false,message="Не удалось запустить проверку")
    }
    @Synchronized fun expirePending(){
        val p=pending ?:return
        if(now()-p.at>60_000)startFailed(p.token)
    }
    @Synchronized fun allowed(id:String)=active==id && !stopping
    @Synchronized fun pause(message:String="Проверка приостановлена"){
        if(active!=null){stopping=true;reason=message;mutable.value=mutable.value.copy(message=message)}
        else if(pending!=null){pending=null;mutable.value=mutable.value.copy(starting=false,message=message)}
    }
    @Synchronized fun progress(id:String,plan:IntegrityPlan,percent:Int,checkpoint:Boolean=false){
        if(active!=id)return
        val old=mutable.value
        mutable.value=old.copy(total=plan.total,completed=plan.completed,percent=percent.coerceIn(0,100),
            revision=old.revision+if(checkpoint)1 else 0)
    }
    @Synchronized fun finish(id:String,message:String?=null){
        if(active!=id)return
        active=null;stopping=false
        mutable.value=mutable.value.copy(running=false,starting=false,percent=0,
            message=reason ?: message,revision=mutable.value.revision+1)
        reason=null
    }
    @Synchronized fun busy()=active!=null || pending!=null
}

/** Private checkpoint storage. One synchronous commit advances the queue and saves the result.
 * Deliberately separate from catalog metadata: scanning never changes catalog rows. */
internal class IntegrityStore(context:Context) {
    private val prefs=context.applicationContext.getSharedPreferences("video_integrity_v1",Context.MODE_PRIVATE)
    private fun encodePlan(p:IntegrityPlan)=JSONObject().put("id",p.id).put("level",p.level.name)
        .put("remaining",JSONArray(p.remaining)).put("total",p.total).put("force",p.force).toString()
    private fun decodePlan(raw:String):IntegrityPlan {
        val o=JSONObject(raw);val ids=o.getJSONArray("remaining")
        val list=(0 until ids.length()).map{ids.getString(it)}
        val total=o.getInt("total")
        require(total>=list.size && list.distinct().size==list.size)
        return IntegrityPlan(o.getString("id"),IntegrityLevel.valueOf(o.getString("level")),list,total,o.optBoolean("force"))
    }
    fun plan():IntegrityPlan?=prefs.getString("plan",null)?.let(::decodePlan)
    fun begin(p:IntegrityPlan){check(prefs.edit().putString("plan",encodePlan(p)).commit())}
    fun clear(){check(prefs.edit().remove("plan").commit())}
    fun complete(p:IntegrityPlan,id:String,result:IntegrityResult?):IntegrityPlan {
        check(p.remaining.firstOrNull()==id)
        val next=p.copy(remaining=p.remaining.drop(1))
        val edit=prefs.edit()
        if(result!=null)edit.putString("result:"+id,encode(result))
        else edit.remove("result:"+id)
        if(next.remaining.isEmpty())edit.remove("plan") else edit.putString("plan",encodePlan(next))
        check(edit.commit())
        return next
    }
    fun result(id:String):IntegrityResult?=prefs.getString("result:"+id,null)?.let{runCatching{decode(it)}.getOrNull()}
    fun results(rows:List<MediaEntity>):Map<String,IntegrityResult> = rows.mapNotNull{row->
        result(row.id)?.takeIf{it.matches(row)}?.let{row.id to it}
    }.toMap()
    private fun encode(r:IntegrityResult)=JSONObject().put("storage",r.storage).put("sha",r.sha ?: JSONObject.NULL)
        .put("size",r.expectedSize).put("length",r.stamp.length).put("modified",r.stamp.modified)
        .put("level",r.level.name).put("status",r.status.name).put("code",r.code.name)
        .put("position",r.positionMs ?: JSONObject.NULL).put("checked",r.checkedAt).toString()
    private fun decode(raw:String):IntegrityResult {
        val o=JSONObject(raw)
        return IntegrityResult(o.getString("storage"),if(o.isNull("sha"))null else o.getString("sha"),
            o.getLong("size"),IntegrityStamp(o.getLong("length"),o.getLong("modified")),
            IntegrityLevel.valueOf(o.getString("level")),IntegrityStatus.valueOf(o.getString("status")),
            IntegrityCode.valueOf(o.getString("code")),if(o.isNull("position"))null else o.getLong("position"),o.getLong("checked"))
    }
}

package com.domenota.arcanum

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class ImportDuplicatePolicy { SKIP, KEEP_BOTH, ASK }

/**
 * Immutable, write-ahead choice keyed by the opaque enqueue request ID.
 * No names, URIs or authorization credentials are stored. Missing or legacy
 * decisions are ASK. This choice never authorizes external source deletion.
 */
internal class ImportPolicyStore(context: Context) {
    private val prefs=context.applicationContext.getSharedPreferences("import_batch_policy",Context.MODE_PRIVATE)
    suspend fun record(batch:String,policy:ImportDuplicatePolicy)=withContext(Dispatchers.IO) {
        require(batch.matches(Regex("[A-Za-z0-9_-]{1,100}")))
        synchronized(lock) {
            val existing=prefs.getString(batch,null)
            check(existing==null || existing==policy.name) {"BATCH_POLICY_CHANGED"}
            if(existing==null)check(prefs.edit().putString(batch,policy.name).commit())
        }
    }
    // A separate immutable override for a previously ASK batch; never affects another batch.
    suspend fun applyRemaining(batch:String,policy:ImportDuplicatePolicy)=withContext(Dispatchers.IO) {
        require(batch.matches(Regex("[A-Za-z0-9_-]{1,100}")) && policy!=ImportDuplicatePolicy.ASK)
        synchronized(lock) {
            check(read(batch)==ImportDuplicatePolicy.ASK || read(batch)==policy)
            check(prefs.edit().putString("remaining:"+batch,policy.name).commit())
        }
    }
    fun read(batch:String):ImportDuplicatePolicy =
        runCatching {ImportDuplicatePolicy.valueOf(prefs.getString("remaining:"+batch,null) ?: prefs.getString(batch,"ASK") ?: "ASK")}
            .getOrDefault(ImportDuplicatePolicy.ASK)
    private companion object {val lock=Any()}
}

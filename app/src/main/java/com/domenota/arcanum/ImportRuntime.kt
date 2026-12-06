package com.domenota.arcanum

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class RunningImport(val runId: String, val batchId: String, val progress: ImportProgress? = null)
internal data class ImportServiceError(val batchId: String?, val code: String)
internal data class ImportExecutionSnapshot(val generation:Long=0,val starting:Set<String> = emptySet(),val running:Set<String> = emptySet()){
    fun idle(batch:String)=batch !in starting && batch !in running
}

/** Small process-local execution registry. It contains no source names, bytes or URI grants. */
internal class ImportRuntime(private val diagnosticArea: DiagnosticArea = DiagnosticArea.IMPORT,
    private val clock:()->Long=android.os.SystemClock::elapsedRealtime,private val diagnostic: () -> DiagnosticJournal? = { null }) {
    private val active = linkedMapOf<String, RunningImport>()
    private val stopping = mutableSetOf<String>()
    private val mutableRuns = MutableStateFlow<List<RunningImport>>(emptyList())
    val runs = mutableRuns.asStateFlow()
    private val mutableError = MutableStateFlow<ImportServiceError?>(null)
    val error = mutableError.asStateFlow()
    private val pending=linkedMapOf<String,Long>()
    private val mutableExecution=MutableStateFlow(ImportExecutionSnapshot())
    val execution=mutableExecution.asStateFlow()
    private fun publishExecution(){mutableExecution.value=ImportExecutionSnapshot(mutableExecution.value.generation+1,pending.keys.toSet(),active.values.map{it.batchId}.toSet())}
    @Synchronized fun beginStart(batchId:String):Boolean{
        expireStarts()
        if(batchId in pending || active.values.any{it.batchId==batchId} || pending.size>=32)return false
        pending[batchId]=clock();if(mutableError.value?.batchId==batchId)mutableError.value=null;publishExecution();return true
    }
    @Synchronized fun expireStarts(){
        val now=clock();val expired=pending.filterValues{now<it || now-it>=60_000L}.keys.toList()
        if(expired.isNotEmpty()){expired.forEach{pending.remove(it)};publishExecution();mutableError.value=ImportServiceError(expired.last(),"IMPORT_START_TIMEOUT")}
    }

    @Synchronized fun register(runId: String, batchId: String): Boolean {
        if (active.size >= 32 || active.containsKey(runId) || active.values.any { it.batchId == batchId }) return false
        pending.remove(batchId)
        active[runId] = RunningImport(runId, batchId)
        diagnostic()?.record(diagnosticArea, DiagnosticEvent.RUN_STARTED, batchId)
        mutableError.value = null
        mutableRuns.value = active.values.toList()
        publishExecution()
        return true
    }
    @Synchronized fun isActive(runId: String) = active.containsKey(runId) && runId !in stopping
    // Keep ownership registered until the worker actually exits its critical section.
    @Synchronized fun requestStop(batchId: String) {
        active.values.filter {it.batchId==batchId}.forEach {stopping.add(it.runId)}
        diagnostic()?.record(diagnosticArea, DiagnosticEvent.STOP_REQUESTED, batchId)
    }
    @Synchronized fun progress(runId: String, value: ImportProgress?) {
        val previous = active[runId] ?: return // Late events cannot revive an old service run.
        active[runId] = previous.copy(progress = value)
        if (value != null) diagnostic()?.record(diagnosticArea,
            when(value.phase) {
                "VERIFIED"->DiagnosticEvent.COPY_VERIFIED
                "VERIFYING"->DiagnosticEvent.COPY_VERIFYING
                "SOURCE_CHECK"->DiagnosticEvent.EXPORT_SOURCE_CHECK
                "PUBLICATION_CHECK"->DiagnosticEvent.EXPORT_PUBLICATION_CHECK
                "REMOVING"->DiagnosticEvent.EXPORT_REMOVING
                else->DiagnosticEvent.COPY_PROGRESS
            },
            previous.batchId, value.copiedBytes, value.expectedBytes, durationMs=value.durationMs,verbose = value.phase != "VERIFIED")
        mutableRuns.value = active.values.toList()
    }
    @Synchronized fun finish(runId: String) {
        stopping.remove(runId)
        val ended = active.remove(runId)
        if (ended != null) {
            diagnostic()?.record(diagnosticArea, DiagnosticEvent.RUN_FINISHED, ended.batchId)
            mutableRuns.value = active.values.toList()
            publishExecution()
        }
    }
    @Synchronized fun report(batchId: String?, code: String) {
        if(batchId!=null && pending.remove(batchId)!=null)publishExecution()
        mutableError.value = ImportServiceError(batchId, code)
        diagnostic()?.record(diagnosticArea, DiagnosticEvent.RUN_FAILED, batchId)
    }
}

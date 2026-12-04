package com.domenota.arcanum

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class RunningImport(val runId: String, val batchId: String, val progress: ImportProgress? = null)
internal data class ImportServiceError(val batchId: String?, val code: String)

/** Small process-local execution registry. It contains no source names, bytes or URI grants. */
internal class ImportRuntime {
    private val active = linkedMapOf<String, RunningImport>()
    private val stopping = mutableSetOf<String>()
    private val mutableRuns = MutableStateFlow<List<RunningImport>>(emptyList())
    val runs = mutableRuns.asStateFlow()
    private val mutableError = MutableStateFlow<ImportServiceError?>(null)
    val error = mutableError.asStateFlow()

    @Synchronized fun register(runId: String, batchId: String): Boolean {
        if (active.size >= 32 || active.containsKey(runId) || active.values.any { it.batchId == batchId }) return false
        active[runId] = RunningImport(runId, batchId)
        mutableError.value = null
        mutableRuns.value = active.values.toList()
        return true
    }
    @Synchronized fun isActive(runId: String) = active.containsKey(runId) && runId !in stopping
    // Keep ownership registered until the worker actually exits its critical section.
    @Synchronized fun requestStop(batchId: String) {
        active.values.filter {it.batchId==batchId}.forEach {stopping.add(it.runId)}
    }
    @Synchronized fun progress(runId: String, value: ImportProgress?) {
        val previous = active[runId] ?: return // Late events cannot revive an old service run.
        active[runId] = previous.copy(progress = value)
        mutableRuns.value = active.values.toList()
    }
    @Synchronized fun finish(runId: String) {
        stopping.remove(runId)
        if (active.remove(runId) != null) mutableRuns.value = active.values.toList()
    }
    fun report(batchId: String?, code: String) { mutableError.value = ImportServiceError(batchId, code) }
}

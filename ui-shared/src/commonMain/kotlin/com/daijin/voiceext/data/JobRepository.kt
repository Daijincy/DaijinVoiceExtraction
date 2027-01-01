package com.daijin.voiceext.data

import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.platform.ModelFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 任务仓库：内存态 + 磁盘档案（退出后历史仍在）。 */
class JobRepository(private val store: JobStore? = null) {

    private val _jobs = MutableStateFlow(store?.load() ?: emptyList())
    val jobs: StateFlow<List<SeparationJob>> = _jobs.asStateFlow()

    private var lastPersistAt = 0L

    fun add(job: SeparationJob) {
        _jobs.update { it + job }
        persist(force = true)
    }

    fun update(id: String, transform: (SeparationJob) -> SeparationJob) {
        var statusChanged = false
        _jobs.update { list ->
            list.map { job ->
                if (job.id != id) job
                else transform(job).also { statusChanged = it.status != job.status }
            }
        }
        // 进度回调很密，只在状态跃迁时立刻落盘，其余节流
        persist(force = statusChanged)
    }

    fun remove(id: String) {
        _jobs.update { list -> list.filterNot { it.id == id } }
        persist(force = true)
    }

    private fun persist(force: Boolean) {
        val target = store ?: return
        val now = com.daijin.voiceext.platform.PlatformClock.nowMillis()
        if (!force && now - lastPersistAt < 800L) return
        lastPersistAt = now
        target.save(_jobs.value)
    }
}

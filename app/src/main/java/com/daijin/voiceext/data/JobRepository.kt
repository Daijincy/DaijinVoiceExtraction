package com.daijin.voiceext.data

import com.daijin.voiceext.core.model.SeparationJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 任务仓库。当前为内存态；后续接 Room 持久化。 */
class JobRepository {

    private val _jobs = MutableStateFlow<List<SeparationJob>>(emptyList())
    val jobs: StateFlow<List<SeparationJob>> = _jobs.asStateFlow()

    fun add(job: SeparationJob) {
        _jobs.update { it + job }
    }

    fun update(id: String, transform: (SeparationJob) -> SeparationJob) {
        _jobs.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    fun remove(id: String) {
        _jobs.update { list -> list.filterNot { it.id == id } }
    }
}

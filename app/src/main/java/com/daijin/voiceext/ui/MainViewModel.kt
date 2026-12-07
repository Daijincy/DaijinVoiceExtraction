package com.daijin.voiceext.ui

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.daijin.voiceext.core.audio.AudioDecoder
import com.daijin.voiceext.core.engine.EngineFactory
import com.daijin.voiceext.core.model.AudioSource
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.data.JobRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = JobRepository()
    private val engine = EngineFactory.create(app)

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    data class UiState(
        val jobs: List<SeparationJob> = emptyList(),
        val pendingAudio: AudioSource? = null,
        val selectedModelId: String = CatalogModels.all.first().id,
        val currentJobId: String? = null,
        val currentTab: Int = 0,
    )

    init {
        viewModelScope.launch {
            repository.jobs.collect { jobs ->
                _uiState.update { it.copy(jobs = jobs) }
            }
        }
    }

    /** SAF 选回音频后抽取元数据并暂存。 */
    fun pickAudio(uri: Uri) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val resolver = context.contentResolver
            val name = queryDisplayName(resolver, uri) ?: "未命名音频"
            val size = querySize(resolver, uri)
            val decoded = runCatching { AudioDecoder(context).decode(uri) }.getOrNull()
            val source = AudioSource(
                uri = uri,
                displayName = name,
                sizeBytes = size,
                durationSec = decoded?.durationSec ?: 0f,
                sampleRate = decoded?.clip?.sampleRate ?: 0,
                channels = decoded?.clip?.channels ?: 0,
            )
            _uiState.update { it.copy(pendingAudio = source) }
        }
    }

    fun selectModel(id: String) {
        _uiState.update { it.copy(selectedModelId = id) }
    }

    fun setTab(tab: Int) {
        _uiState.update { it.copy(currentTab = tab) }
    }

    fun pickAudioDismissed() {
        _uiState.update { it.copy(pendingAudio = null) }
    }

    /** 用暂存音频 + 选中模型创建任务并启动推理。 */
    fun confirmJob() {
        val state = _uiState.value
        val audio = state.pendingAudio ?: return
        val model = CatalogModels.byId(state.selectedModelId) ?: return
        val job = SeparationJob(
            id = UUID.randomUUID().toString(),
            audio = audio,
            modelId = model.id,
            status = JobStatus.QUEUED,
        )
        repository.add(job)
        _uiState.update { it.copy(currentJobId = job.id, pendingAudio = null) }
        viewModelScope.launch { runJob(job.id) }
    }

    private suspend fun runJob(id: String) {
        val job = repository.jobs.value.firstOrNull { it.id == id } ?: return
        repository.update(id) { it.copy(status = JobStatus.PROCESSING, progress = 0f) }
        try {
            val model = CatalogModels.byId(job.modelId) ?: return
            engine.prepare(model)
            val outputDir = File(getApplication<Application>().cacheDir, "stems/$id")
            val result = engine.split(job, outputDir) { progress ->
                repository.update(id) { it.copy(progress = progress) }
            }
            repository.update(id) {
                it.copy(status = JobStatus.DONE, stems = result.stems, progress = 1f)
            }
        } catch (e: CancellationException) {
            repository.update(id) { it.copy(status = JobStatus.CANCELED, error = e.message) }
            throw e
        } catch (e: Exception) {
            repository.update(id) {
                it.copy(status = JobStatus.FAILED, error = e.message ?: "分离失败")
            }
        }
    }

    fun cancelCurrent() {
        val id = _uiState.value.currentJobId ?: return
        repository.update(id) { it.copy(status = JobStatus.CANCELED) }
    }

    fun clearCurrent() {
        _uiState.update { it.copy(currentJobId = null) }
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        resolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) return cursor.getString(idx)
        }
        return null
    }

    private fun querySize(resolver: ContentResolver, uri: Uri): Long {
        resolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && cursor.moveToFirst()) return cursor.getLong(idx)
        }
        return 0L
    }
}

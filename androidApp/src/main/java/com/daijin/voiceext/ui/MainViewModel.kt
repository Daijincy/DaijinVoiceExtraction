package com.daijin.voiceext.ui

import android.app.Application
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.daijin.voiceext.core.engine.EngineConfig
import com.daijin.voiceext.core.engine.EngineFactory
import com.daijin.voiceext.core.engine.ModelVerifier
import com.daijin.voiceext.core.engine.SeparationEngine
import com.daijin.voiceext.core.CrashGuard
import com.daijin.voiceext.core.model.AudioSource
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemResult
import com.daijin.voiceext.data.AppSettings
import com.daijin.voiceext.data.JobRepository
import com.daijin.voiceext.data.JobStore
import com.daijin.voiceext.data.ModelStore
import com.daijin.voiceext.data.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = JobRepository(JobStore(app))
    private val modelStore = ModelStore(app)
    private val settingsStore = SettingsStore(app)

    val settings: StateFlow<AppSettings> = settingsStore.settings
    val modelStates: StateFlow<Map<String, ModelStore.State>> = modelStore.states

    private val runningJobs = mutableMapOf<String, Job>()

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    data class UiState(
        val jobs: List<SeparationJob> = emptyList(),
        val pendingAudio: AudioSource? = null,
        val selectedModelId: String = CatalogModels.all.first().id,
        val currentJobId: String? = null,
        val currentTab: Int = 0,
        val notice: String? = null,
        /** 模型单独检验：进行中的模型 id */
        val verifyingId: String? = null,
        /** 检验报告（弹出对话框） */
        val verifyReport: Pair<String, ModelVerifier.Report>? = null,
        val crashLog: String? = null,
    )

    init {
        viewModelScope.launch {
            repository.jobs.collect { jobs ->
                _uiState.update { it.copy(jobs = jobs) }
            }
        }
        val crash = CrashGuard.lastCrash(app)
        if (crash != null) {
            _uiState.update {
                it.copy(crashLog = crash, notice = "检测到上次崩溃日志，可在设置中查看")
            }
        }
    }

    // ── OOBE ─────────────────────────────────────────────
    fun finishOnboarding() = settingsStore.setOnboarded()

    // ── 模型单独检验 ──────────────────────────────────────
    fun verifyModel(id: String) {
        if (_uiState.value.verifyingId != null) return
        val spec = CatalogModels.byId(id) ?: return
        _uiState.update { it.copy(verifyingId = id) }
        viewModelScope.launch {
            val report = ModelVerifier.verify(getApplication(), spec, modelStore.fileFor(id))
            _uiState.update { it.copy(verifyingId = null, verifyReport = id to report) }
        }
    }

    fun dismissVerifyReport() {
        _uiState.update { it.copy(verifyReport = null) }
    }

    // ── 崩溃日志 ──────────────────────────────────────────
    fun clearCrashLog() {
        CrashGuard.clear(getApplication())
        _uiState.update { it.copy(crashLog = null) }
        notify("崩溃日志已清除")
    }

    // ── 设置 ──────────────────────────────────────────────
    fun setTheme(mode: Int) = settingsStore.setTheme(mode)
    fun setHaptic(enabled: Boolean) = settingsStore.setHaptic(enabled)
    fun setAutoVerify(enabled: Boolean) = settingsStore.setAutoVerify(enabled)
    fun setGlassOn(enabled: Boolean) = settingsStore.setGlassOn(enabled)
    fun setThreads(n: Int) = settingsStore.setThreads(n)
    fun setOverlap(level: Int) = settingsStore.setOverlap(level)

    /** 语言：写壳子 i18n 中枢并持久化，Compose 快照状态即时重组。 */
    fun setLanguage(prefName: String) {
        val pref = runCatching {
            com.haooz.chedule.i18n.LanguagePref.valueOf(prefName)
        }.getOrDefault(com.haooz.chedule.i18n.LanguagePref.SYSTEM)
        com.haooz.chedule.i18n.AppLanguage.set(pref)
        com.haooz.chedule.i18n.LanguageStore.save(pref)
    }

    /** 材质档位：走壳子材质中枢（自持久化 + 同步全部玻璃控件）。 */
    fun setMaterial(level: String) {
        com.haooz.chedule.ui.utils.AppMaterialSettings.apply(level)
    }

    // ── 重命名 ────────────────────────────────────────────
    /** 导入后、开始前：改待处理音频的显示名。 */
    fun renamePendingAudio(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        _uiState.update { st ->
            st.copy(pendingAudio = st.pendingAudio?.copy(displayName = clean))
        }
    }

    /** 分离后：改某条分轨的名字（持久化，导出文件名跟随）。 */
    fun renameStem(jobId: String, stemKey: String, label: String) {
        val clean = label.trim()
        if (clean.isEmpty()) return
        repository.update(jobId) { job ->
            job.copy(stems = job.stems.map {
                if (it.key == stemKey) it.copy(label = clean) else it
            })
        }
    }

    // ── 模型管理 ──────────────────────────────────────────
    fun downloadModel(id: String) {
        viewModelScope.launch { modelStore.download(id) }
    }

    fun importModel(id: String, uri: Uri) {
        viewModelScope.launch {
            modelStore.importFrom(id, uri)
            notify("模型导入完成")
        }
    }

    fun removeModel(id: String) {
        modelStore.remove(id)
        notify("已移除模型权重")
    }

    fun isModelReady(id: String): Boolean = modelStore.isReady(id)

    // ── 音频与任务 ────────────────────────────────────────
    fun pickAudio(uri: Uri) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            // 持久化读权限（重启后任务仍可访问）
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val name = queryDisplayName(uri) ?: "未命名音频"
            val size = querySize(uri)
            val duration = withContext(Dispatchers.IO) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()?.div(1000f) ?: 0f
                } catch (e: Exception) {
                    0f
                } finally {
                    runCatching { retriever.release() }
                }
            }
            val source = AudioSource(
                uri = uri,
                displayName = name,
                sizeBytes = size,
                durationSec = duration,
                sampleRate = 0,
                channels = 0,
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

    fun openJob(id: String) {
        _uiState.update { it.copy(currentJobId = id) }
    }

    fun confirmJob(trimStartSec: Float = 0f, trimEndSec: Float = 0f) {
        val state = _uiState.value
        val audio = state.pendingAudio?.copy(
            trimStartSec = trimStartSec.coerceAtLeast(0f),
            trimEndSec = trimEndSec,
        ) ?: return
        val model = CatalogModels.byId(state.selectedModelId) ?: return
        if (!modelStore.isReady(model.id)) {
            notify("模型未就绪，请先在模型库下载或导入")
            return
        }
        val job = SeparationJob(
            id = UUID.randomUUID().toString(),
            audio = audio,
            modelId = model.id,
            status = JobStatus.QUEUED,
        )
        repository.add(job)
        _uiState.update { it.copy(currentJobId = job.id, pendingAudio = null) }
        runningJobs[job.id] = viewModelScope.launch { runJob(job.id) }
    }

    private suspend fun runJob(id: String) {
        val job = repository.jobs.value.firstOrNull { it.id == id } ?: return
        val model = CatalogModels.byId(job.modelId) ?: return
        val s = settings.value
        val engine = EngineFactory.create(
            getApplication(),
            model,
            modelStore.fileFor(model.id),
            EngineConfig(
                threads = if (s.threads > 0) s.threads else SeparationEngine.autoThreads(),
                overlap = s.overlapFraction,
            ),
        )
        repository.update(id) {
            it.copy(status = JobStatus.PROCESSING, progress = 0f, stage = "加载模型")
        }
        try {
            engine.prepare(model)
            val outputDir = File(getApplication<Application>().filesDir, "separated/$id")
            val result = engine.split(
                job,
                outputDir,
                onProgress = { progress, stage ->
                    repository.update(id) { it.copy(progress = progress, stage = stage) }
                },
                onStats = { done, total, eta ->
                    repository.update(id) { it.copy(chunkDone = done, chunkTotal = total, etaSec = eta) }
                },
            )
            repository.update(id) {
                it.copy(status = JobStatus.DONE, stems = result.stems, progress = 1f, stage = "完成")
            }
            notify("分离完成：${job.audio.displayName}")
        } catch (e: CancellationException) {
            repository.update(id) { it.copy(status = JobStatus.CANCELED, stage = "已取消") }
            throw e
        } catch (e: Exception) {
            repository.update(id) {
                it.copy(status = JobStatus.FAILED, error = e.message ?: "分离失败", stage = "失败")
            }
        } finally {
            engine.close()
            runningJobs.remove(id)
        }
    }

    fun cancelCurrent() {
        val id = _uiState.value.currentJobId ?: return
        runningJobs[id]?.cancel()
    }

    fun clearCurrent() {
        _uiState.update { it.copy(currentJobId = null) }
    }

    fun deleteJob(id: String) {
        runningJobs[id]?.cancel()
        repository.remove(id)
        File(getApplication<Application>().cacheDir, "stems/$id").deleteRecursively()
        if (_uiState.value.currentJobId == id) clearCurrent()
    }

    // ── 导出与缓存 ────────────────────────────────────────
    fun exportStem(stem: StemResult, target: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver
                        .openOutputStream(target)?.use { out ->
                            File(stem.filePath).inputStream().use { it.copyTo(out) }
                        } ?: error("无法写入目标文件")
                }.isSuccess
            }
            notify(if (ok) "已导出「${stem.label}」" else "导出失败")
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            val dir = File(getApplication<Application>().cacheDir, "stems")
            val activeIds = repository.jobs.value
                .filter { it.isActive }.map { it.id }.toSet()
            var freed = 0L
            withContext(Dispatchers.IO) {
                dir.listFiles()?.forEach { sub ->
                    if (sub.name !in activeIds) {
                        sub.walkBottomUp().forEach { f ->
                            if (f.isFile) {
                                val l = f.length()
                                if (f.delete()) freed += l
                            } else {
                                f.delete()
                            }
                        }
                    }
                }
            }
            notify("已清理 ${freed / 1_048_576} MB 缓存")
        }
    }

    fun notify(message: String) {
        _uiState.update { it.copy(notice = message) }
    }

    fun consumeNotice() {
        _uiState.update { it.copy(notice = null) }
    }

    private fun queryDisplayName(uri: Uri): String? {
        getApplication<Application>().contentResolver
            .query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) return cursor.getString(idx)
            }
        return null
    }

    private fun querySize(uri: Uri): Long {
        getApplication<Application>().contentResolver
            .query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && cursor.moveToFirst()) return cursor.getLong(idx)
            }
        return 0L
    }
}
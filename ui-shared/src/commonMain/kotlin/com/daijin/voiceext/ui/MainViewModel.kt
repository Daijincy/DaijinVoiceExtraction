package com.daijin.voiceext.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daijin.voiceext.core.engine.EngineConfig
import com.daijin.voiceext.core.engine.ModelVerifier
import com.daijin.voiceext.core.engine.SeparationEngine
import com.daijin.voiceext.core.model.AudioSource
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemResult
import com.daijin.voiceext.core.ui.AppHaptics
import com.daijin.voiceext.core.ui.fmtBytes
import com.daijin.voiceext.data.AppSettings
import com.daijin.voiceext.data.JobRepository
import com.daijin.voiceext.data.JobStore
import com.daijin.voiceext.data.ModelStore
import com.daijin.voiceext.data.SettingsStore
import com.daijin.voiceext.platform.CrashGuard
import com.daijin.voiceext.platform.HapticNotify
import com.daijin.voiceext.platform.KeepAliveHooks
import com.daijin.voiceext.platform.PlatformKeepAlive
import com.daijin.voiceext.platform.PickedFile
import com.daijin.voiceext.platform.PlatformAudio
import com.daijin.voiceext.platform.PlatformAutoExport
import com.daijin.voiceext.platform.PlatformClock
import com.daijin.voiceext.platform.PlatformTranscode
import com.daijin.voiceext.platform.PlatformFs
import com.daijin.voiceext.platform.PlatformPaths
import com.daijin.voiceext.platform.createSeparationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.random.Random

class MainViewModel : ViewModel() {

    private val repository = JobRepository(JobStore())
    private val modelStore = ModelStore()
    private val settingsStore = SettingsStore()

    val settings: StateFlow<AppSettings> = settingsStore.settings
    val modelStates: StateFlow<Map<String, ModelStore.State>> = modelStore.states

    private val runningJobs = mutableMapOf<String, Job>()
    private val runningEngines = mutableMapOf<String, SeparationEngine>()
    private val deleteTimers = mutableMapOf<String, SeparationJob>()

    /**
     * 显式队列：Core ML / ONNX 重任务同一时刻只跑一个；QUEUED 任务按 queueOrder 顺序调度，
     * 支持暂停队列与上/下移重排（见 ensureScheduler / moveQueuedJob / toggleQueuePause）。
     */
    private val queueOrder = mutableListOf<String>()
    private var schedulerStarted = false

    /** 提示事件流：连发不覆盖、同文案可重复触发（替代原来的单值 notice 槽）。 */
    private val _notices = Channel<String>(Channel.BUFFERED)
    val notices: Flow<String> = _notices.receiveAsFlow()

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var pickToken = 0

    data class UiState(
        val jobs: List<SeparationJob> = emptyList(),
        val pendingAudio: AudioSource? = null,
        val selectedModelId: String = CatalogModels.visible.first().id,
        val currentJobId: String? = null,
        val currentTab: Int = 0,
        /** 设置覆盖层（原先是 MainShell 的局部 remember，移入状态后可从任意位置打开/恢复） */
        val settingsOpen: Boolean = false,
        /** 再点当前底栏 tab 的自增计数：各列表页据此滚回顶部 */
        val reselectTick: Int = 0,
        /** 模型单独检验：进行中的模型 id */
        val verifyingId: String? = null,
        /** 检验报告（弹出对话框） */
        val verifyReport: Pair<String, ModelVerifier.Report>? = null,
        val crashLog: String? = null,
        /** 刚删除、仍处于可撤销窗口的任务 id */
        val undoJobId: String? = null,
        /** 队列调度顺序（QUEUED 任务 id 列表，可重排） */
        val queueOrder: List<String> = emptyList(),
        /** 暂停队列：当前任务跑完后不再领取下一个排队任务 */
        val queuePaused: Boolean = false,
        /** 自动导出文件夹名称（空 = 未设置） */
        val autoExportFolder: String = "",
    )

    init {
        AppHaptics.enabled = settings.value.haptic
        modelStore.autoVerify = settings.value.autoVerify
        // 通知栏「取消」/ 灵动岛取消按钮 / 悬浮窗：统一回到当前任务的取消流程
        KeepAliveHooks.onCancel = { cancelCurrent() }
        viewModelScope.launch {
            repository.jobs.collect { jobs ->
                _uiState.update { it.copy(jobs = jobs) }
            }
        }
        // 启动：先廉价 prime（只看文件存在），再后台完整校验（不阻塞首帧）
        modelStore.prime()
        viewModelScope.launch { modelStore.refresh() }
        ensureScheduler()
        runCatching {
            _uiState.update { it.copy(autoExportFolder = PlatformAutoExport.folderName()) }
        }
        val crash = CrashGuard.lastCrash()
        if (crash != null) {
            _uiState.update { it.copy(crashLog = crash) }
            notify("检测到上次崩溃日志，可在设置中查看")
        }
    }

    // ── OOBE ─────────────────────────────────────────────
    fun finishOnboarding() = settingsStore.setOnboarded()

    // ── 模型单独检验 ──────────────────────────────────────
    fun verifyModel(id: String) {
        if (_uiState.value.verifyingId != null) return
        val spec = CatalogModels.visibleById(id) ?: return
        _uiState.update { it.copy(verifyingId = id) }
        viewModelScope.launch {
            val report = runCatching { ModelVerifier.verify(spec, modelStore.fileFor(id)) }
                .getOrElse { ModelVerifier.Report(false, "检验失败：${it.message ?: "未知错误"}") }
            _uiState.update { it.copy(verifyingId = null, verifyReport = id to report) }
        }
    }

    fun dismissVerifyReport() {
        _uiState.update { it.copy(verifyReport = null) }
    }

    // ── 崩溃日志 ──────────────────────────────────────────
    fun clearCrashLog() {
        CrashGuard.clear()
        _uiState.update { it.copy(crashLog = null) }
        notify("崩溃日志已清除")
    }

    // ── 设置 ──────────────────────────────────────────────
    fun openSettings() {
        _uiState.update { it.copy(settingsOpen = true) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(settingsOpen = false) }
    }

    fun setTheme(mode: Int) = settingsStore.setTheme(mode)
    fun setHaptic(enabled: Boolean) {
        settingsStore.setHaptic(enabled)
        AppHaptics.enabled = enabled
    }

    // ── 后台保活 / 进度外显 ────────────────────────────────
    fun setKeepAlive(enabled: Boolean) {
        settingsStore.setKeepAlive(enabled)
        if (!enabled) runCatching { PlatformKeepAlive.stop(false, "") }
    }

    fun setFloatingBubble(enabled: Boolean) {
        if (enabled && com.haooz.chedule.ui.utils.isIosPlatform) return
        settingsStore.setFloatingBubble(enabled)
        if (enabled && !PlatformKeepAlive.hasFloatingPermission()) {
            // 先记下偏好并跳系统授权页；授权回来后服务启动时会按偏好自动显示
            PlatformKeepAlive.requestFloatingPermission()
        }
    }

    fun setLiveActivity(enabled: Boolean) {
        settingsStore.setLiveActivity(enabled)
    }

    fun setBackgroundAudio(enabled: Boolean) {
        settingsStore.setBackgroundAudio(enabled)
    }

    fun cancelDownload(id: String) {
        AppHaptics.impact()
        modelStore.cancelDownload(id)
    }

    fun setAutoVerify(enabled: Boolean) {
        settingsStore.setAutoVerify(enabled)
        modelStore.autoVerify = enabled
        // 刚打开自动校验：立刻在后台补做一次完整校验
        if (enabled) viewModelScope.launch { modelStore.refresh() }
    }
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
        val clean = name.trim().take(80)
        if (clean.isEmpty()) return
        _uiState.update { st ->
            st.copy(pendingAudio = st.pendingAudio?.copy(displayName = clean))
        }
    }

    /** 分离后：改某条分轨的名字（持久化，导出文件名跟随）。 */
    fun renameStem(jobId: String, stemKey: String, label: String) {
        val clean = label.trim().take(60)
        if (clean.isEmpty()) return
        repository.update(jobId) { job ->
            job.copy(stems = job.stems.map {
                if (it.key == stemKey) it.copy(label = clean) else it
            })
        }
    }

    // ── 模型管理 ──────────────────────────────────────────
    fun downloadModel(id: String) {
        viewModelScope.launch {
            modelStore.download(id)
            val st = modelStates.value[id]
            if (st?.status == ModelStore.Status.READY) {
                AppHaptics.notify(HapticNotify.SUCCESS)
                notify("模型已就绪")
            } else {
                AppHaptics.notify(HapticNotify.ERROR)
                notify("下载失败：${st?.error ?: "未知错误"}")
            }
        }
    }

    fun importModel(id: String, file: PickedFile) {
        viewModelScope.launch {
            modelStore.importFrom(id, file)
            val st = modelStates.value[id]
            if (st?.status == ModelStore.Status.READY) {
                AppHaptics.notify(HapticNotify.SUCCESS)
                notify("模型导入完成")
            } else {
                AppHaptics.notify(HapticNotify.ERROR)
                notify("导入失败：${st?.error ?: "未知错误"}")
            }
        }
    }

    fun removeModel(id: String) {
        modelStore.remove(id)
        // 被移除的是当前选中模型 → 切到第一个可用模型（没有就回到默认首个）
        if (_uiState.value.selectedModelId == id) {
            val fallback = CatalogModels.visible.firstOrNull { modelStore.isReady(it.id) }?.id
                ?: CatalogModels.visible.first().id
            _uiState.update { it.copy(selectedModelId = fallback) }
        }
        notify("已移除模型权重")
    }

    fun isModelReady(id: String): Boolean = modelStore.isReady(id)

    // ── 音频与任务 ────────────────────────────────────────
    /** 选择器已把文件拷进沙盒：后台读时长并挂起新建任务弹窗；用 token 防止连续选文件时旧结果覆盖新结果。 */
    fun pickAudio(file: PickedFile) {
        val token = ++pickToken
        viewModelScope.launch {
            val duration = withContext(Dispatchers.Default) {
                runCatching { PlatformAudio.durationSec(file.path) }.getOrDefault(0f)
            }
            if (token != pickToken) {
                // 已被更新的选择覆盖：清理这份过期拷贝
                cleanupImported(file.path)
                return@launch
            }
            val source = AudioSource(
                path = file.path,
                displayName = file.displayName,
                sizeBytes = file.sizeBytes,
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

    /** 再点当前 tab：触发列表滚回顶部。 */
    fun reselectTab() {
        _uiState.update { it.copy(reselectTick = it.reselectTick + 1) }
    }

    fun pickAudioDismissed() {
        val pending = _uiState.value.pendingAudio
        _uiState.update { it.copy(pendingAudio = null) }
        pending?.let { cleanupImported(it.path) }
    }

    fun openJob(id: String) {
        _uiState.update { it.copy(currentJobId = id) }
    }

    fun confirmJob(trimStartSec: Float = 0f, trimEndSec: Float = 0f) {
        val state = _uiState.value
        val raw = state.pendingAudio ?: return
        val duration = raw.durationSec
        val audio = raw.copy(
            trimStartSec = trimStartSec.coerceAtLeast(0f).let { if (duration > 0f) it.coerceAtMost(duration) else it },
            trimEndSec = trimEndSec.let { end ->
                if (duration > 0f && end > 0f) end.coerceIn(0f, duration) else 0f
            },
        )
        if (audio.trimEndSec > 0f && audio.trimEndSec <= audio.trimStartSec) {
            notify("裁剪区间无效，请重新选择")
            return
        }
        val model = CatalogModels.visibleById(state.selectedModelId) ?: return
        if (!modelStore.isReady(model.id)) {
            notify("模型未就绪，请先在模型库下载或导入")
            return
        }
        val job = SeparationJob(
            id = newJobId(),
            audio = audio,
            modelId = model.id,
            status = JobStatus.QUEUED,
        )
        repository.add(job)
        if (job.id !in queueOrder) queueOrder.add(job.id)
        _uiState.update { it.copy(currentJobId = job.id, pendingAudio = null, queueOrder = queueOrder.toList()) }
    }

    /** 队列调度循环：串行执行 QUEUED 任务；队列暂停时只等待不领取。 */
    private fun ensureScheduler() {
        if (schedulerStarted) return
        schedulerStarted = true
        viewModelScope.launch {
            while (true) {
                if (_uiState.value.queuePaused) {
                    delay(200)
                    continue
                }
                val jobsNow = repository.jobs.value
                val byId = jobsNow.associateBy { it.id }
                // 清理已不存在 / 已非排队态的条目
                val before = queueOrder.size
                queueOrder.retainAll { byId[it]?.status == JobStatus.QUEUED }
                if (queueOrder.size != before || _uiState.value.queueOrder != queueOrder) {
                    _uiState.update { it.copy(queueOrder = queueOrder.toList()) }
                }
                val next = queueOrder.firstOrNull { byId[it]?.status == JobStatus.QUEUED }
                if (next == null) {
                    delay(200)
                    continue
                }
                queueOrder.remove(next)
                _uiState.update { it.copy(queueOrder = queueOrder.toList()) }
                val latch = CompletableDeferred<Unit>()
                runningJobs[next] = viewModelScope.launch {
                    try { runJob(next) } finally { latch.complete(Unit) }
                }
                latch.await()
            }
        }
    }

    private suspend fun runJob(id: String) {
        try {
            runJobLocked(id)
        } catch (e: CancellationException) {
            repository.update(id) {
                if (it.isActive) it.copy(status = JobStatus.CANCELED, stage = "已取消") else it
            }
            runCatching { PlatformKeepAlive.stop(false, "已取消") }
            throw e
        } finally {
            runningJobs.remove(id)
        }
    }

    fun toggleQueuePause() {
        _uiState.update { it.copy(queuePaused = !it.queuePaused) }
        notify(if (_uiState.value.queuePaused) "已暂停队列（当前任务跑完后停下）" else "已恢复队列")
    }

    /** 重排队列：delta = -1 上移（更早执行），+1 下移。 */
    fun moveQueuedJob(id: String, delta: Int) {
        val idx = queueOrder.indexOf(id)
        if (idx < 0) return
        val to = (idx + delta).coerceIn(0, queueOrder.size - 1)
        if (to == idx) return
        queueOrder.removeAt(idx)
        queueOrder.add(to, id)
        _uiState.update { it.copy(queueOrder = queueOrder.toList()) }
        AppHaptics.impact()
    }

    private suspend fun runJobLocked(id: String) {
        val job = repository.jobs.value.firstOrNull { it.id == id } ?: return
        val model = CatalogModels.visibleById(job.modelId)
        if (model == null) {
            repository.update(id) { it.copy(status = JobStatus.FAILED, error = "模型不存在", stage = "失败") }
            notify("分离失败：模型不存在")
            return
        }
        val s = settings.value
        val keepAlive = s.keepAlive && runCatching { PlatformKeepAlive.isSupported() }.getOrDefault(false)
        val engine = createSeparationEngine(
            model,
            modelStore.fileFor(model.id),
            EngineConfig(
                threads = if (s.threads > 0) s.threads else SeparationEngine.autoThreads(),
                overlap = s.overlapFraction,
                computeUnits = s.computeUnits,
            ),
        )
        runningEngines[id] = engine
        repository.update(id) {
            it.copy(status = JobStatus.PROCESSING, progress = 0f, stage = "加载模型")
        }
        var ended = false
        fun endKeepAlive(done: Boolean, message: String) {
            if (keepAlive && !ended) {
                ended = true
                runCatching { PlatformKeepAlive.stop(done, message) }
            }
        }
        if (keepAlive) {
            runCatching {
                val live = if (com.haooz.chedule.ui.utils.isIosPlatform) s.liveActivity else true
                val audio = s.backgroundAudio
                PlatformKeepAlive.configure(
                    floating = s.floatingBubble && PlatformKeepAlive.hasFloatingPermission(),
                    liveActivity = live,
                    keepAudio = audio,
                )
                PlatformKeepAlive.start(
                    if (s.privacyMode) "正在处理音频" else job.audio.displayName,
                    if (s.privacyMode) "" else model.displayName,
                )
            }
        }
        try {
            engine.prepare(model)
            val outputDir = PlatformPaths.filesDir() + "/separated/$id"
            PlatformFs.mkdirs(outputDir)
            val result = engine.split(
                job,
                outputDir,
                onProgress = { progress, stage ->
                    repository.update(id) { it.copy(progress = progress, stage = stage) }
                    if (keepAlive) {
                        runCatching {
                            PlatformKeepAlive.update(
                                progress,
                                stage,
                                repository.jobs.value.firstOrNull { it.id == id }?.etaSec ?: -1f,
                            )
                        }
                    }
                },
                onStats = { done, total, eta ->
                    repository.update(id) { it.copy(chunkDone = done, chunkTotal = total, etaSec = eta) }
                    if (keepAlive) {
                        runCatching {
                            PlatformKeepAlive.update(
                                repository.jobs.value.firstOrNull { it.id == id }?.progress ?: 0f,
                                repository.jobs.value.firstOrNull { it.id == id }?.stage ?: "",
                                eta,
                            )
                        }
                    }
                },
            )
            repository.update(id) {
                it.copy(status = JobStatus.DONE, stems = result.stems, progress = 1f, stage = "完成")
            }
            endKeepAlive(true, if (s.privacyMode) "分轨已生成" else job.audio.displayName)
            AppHaptics.notify(HapticNotify.SUCCESS)
            notify("分离完成：${job.audio.displayName}")
            autoExportIfEnabled(id, s)
        } catch (e: CancellationException) {
            repository.update(id) { it.copy(status = JobStatus.CANCELED, stage = "已取消") }
            endKeepAlive(false, "已取消")
            notify("已取消：${job.audio.displayName}")
            throw e
        } catch (e: Throwable) {
            repository.update(id) {
                it.copy(status = JobStatus.FAILED, error = e.message ?: "分离失败", stage = "失败")
            }
            endKeepAlive(false, e.message ?: "分离失败")
            AppHaptics.notify(HapticNotify.ERROR)
            notify("分离失败：${e.message ?: "未知错误"}")
        } finally {
            runningEngines.remove(id)
            engine.close()
            endKeepAlive(false, "")
            cleanupImported(job.audio.path)
        }
    }

    // ── 完成后自动导出到文件夹 ──────────────────────────────
    private suspend fun autoExportIfEnabled(jobId: String, s: AppSettings) {
        if (!s.autoExport) return
        if (!PlatformAutoExport.isSupported() || !PlatformAutoExport.hasFolder()) return
        val job = repository.jobs.value.firstOrNull { it.id == jobId } ?: return
        val stems = job.stems
        if (stems.isEmpty()) return
        val out = runCatching { withContext(Dispatchers.Default) { writeAutoExport(job, stems, s) } }.getOrDefault(false)
        if (out) {
            notify("已自动导出到「${PlatformAutoExport.folderName()}」")
        } else {
            notify("自动导出失败，可在结果页手动导出")
        }
    }

    private suspend fun writeAutoExport(job: SeparationJob, stems: List<StemResult>, s: AppSettings): Boolean {
        val base = safeExportName(job.audio.displayName.substringBeforeLast('.'))
        val tmpDir = PlatformPaths.cacheDir() + "/autoexport/${job.id}"
        PlatformFs.mkdirs(tmpDir)
        val paths = mutableListOf<String>()
        val names = mutableListOf<String>()
        try {
            stems.forEachIndexed { i, stem ->
                val rawLabel = stem.label.ifBlank {
                    when (i) {
                        0 -> "人声"
                        1 -> "伴奏"
                        else -> "轨${i + 1}"
                    }
                }
                val baseName = if (s.exportNameOrder == 0) "${base}_$rawLabel" else "${rawLabel}_$base"
                var path = stem.filePath
                var fname = "$baseName.wav"
                if (s.exportFormat == 1) {
                    val m4a = "$tmpDir/$baseName.m4a"
                    if (PlatformTranscode.toM4A(stem.filePath, m4a) && PlatformFs.exists(m4a)) {
                        path = m4a
                        fname = "$baseName.m4a"
                    }
                }
                paths.add(path)
                names.add(fname)
            }
            return PlatformAutoExport.exportFiles(paths, names)
        } finally {
            runCatching { PlatformFs.deleteRecursive(tmpDir) }
        }
    }

    private fun safeExportName(raw: String): String {
        val cleaned = raw.map { ch ->
            if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == ' ' || ch == '(' || ch == ')') ch else '_'
        }.joinToString("").trim().trim('.').ifEmpty { "audio" }
        return cleaned.take(60)
    }

    fun pickExportFolder() {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                runCatching { PlatformAutoExport.pickFolder() }.getOrDefault(false)
            }
            if (ok) {
                settingsStore.setAutoExport(true)
                val name = runCatching { PlatformAutoExport.folderName() }.getOrDefault("")
                _uiState.update { it.copy(autoExportFolder = name) }
                notify("已设置自动导出文件夹：$name")
            } else {
                notify("未选择文件夹")
            }
        }
    }

    fun clearExportFolder() {
        runCatching { PlatformAutoExport.clearFolder() }
        settingsStore.setAutoExport(false)
        _uiState.update { it.copy(autoExportFolder = "") }
        notify("已清除自动导出文件夹")
    }

    /** 自动导出开关：打开但没有选过文件夹时，直接弹出选择器。 */
    fun setAutoExport(enabled: Boolean) {
        if (!enabled) {
            settingsStore.setAutoExport(false)
            return
        }
        val has = runCatching { PlatformAutoExport.hasFolder() }.getOrDefault(false)
        if (!has) {
            pickExportFolder()
        } else {
            settingsStore.setAutoExport(true)
            _uiState.update { it.copy(autoExportFolder = runCatching { PlatformAutoExport.folderName() }.getOrDefault("")) }
        }
    }

    fun setPrivacyMode(enabled: Boolean) = settingsStore.setPrivacyMode(enabled)
    fun setPerfMode(mode: Int) = settingsStore.setPerfMode(mode)
    fun setExportFormat(fmt: Int) = settingsStore.setExportFormat(fmt)
    fun setExportNameOrder(order: Int) = settingsStore.setExportNameOrder(order)

    fun cancelCurrent() {
        // 优先取消当前打开的任务；若从通知栏/灵动岛点「取消」时界面已不在该任务上，则取消排队/处理中的那个
        val id = _uiState.value.currentJobId ?: _uiState.value.jobs
            .firstOrNull { it.status == JobStatus.PROCESSING || it.status == JobStatus.QUEUED }?.id
            ?: return
        // 先让引擎中止底层推理（iOS: 取消 Swift Task；SourceSeparator 在块边界 checkCancellation），再取消协程
        runCatching { runningEngines[id]?.cancel() }
        val job = repository.jobs.value.firstOrNull { it.id == id }
        if (job?.status == JobStatus.QUEUED) {
            // 排队中的任务还没有协程：直接出队并标记取消
            queueOrder.remove(id)
            repository.update(id) { it.copy(status = JobStatus.CANCELED, stage = "已取消") }
            runCatching { PlatformKeepAlive.stop(false, "已取消") }
            _uiState.update { it.copy(queueOrder = queueOrder.toList()) }
            notify("已取消：${job.audio.displayName}")
            return
        }
        runningJobs[id]?.cancel()
    }

    fun clearCurrent() {
        _uiState.update { it.copy(currentJobId = null) }
    }

    fun deleteJob(id: String) {
        queueOrder.remove(id)
        _uiState.update { it.copy(queueOrder = queueOrder.toList()) }
        runningJobs[id]?.cancel()
        val job = repository.jobs.value.firstOrNull { it.id == id } ?: return
        repository.remove(id)
        if (_uiState.value.currentJobId == id) clearCurrent()
        deleteTimers[id] = job
        _uiState.update { it.copy(undoJobId = id) }
        AppHaptics.impact()
        // 延迟 3.5 秒真正删文件，窗口内可撤销
        viewModelScope.launch {
            delay(3500)
            val removed = deleteTimers.remove(id)
            if (removed != null) {
                withContext(Dispatchers.Default) {
                    PlatformFs.deleteRecursive(PlatformPaths.cacheDir() + "/stems/$id")
                    PlatformFs.deleteRecursive(PlatformPaths.filesDir() + "/separated/$id")
                    cleanupImportedNow(job.audio.path)
                }
            }
            _uiState.update { st -> if (st.undoJobId == id) st.copy(undoJobId = null) else st }
        }
    }

    fun undoDelete(): Boolean {
        val id = _uiState.value.undoJobId ?: return false
        val job = deleteTimers.remove(id) ?: return false
        repository.add(job)
        _uiState.update { it.copy(undoJobId = null) }
        notify("已恢复任务")
        return true
    }

    // ── 导出与缓存 ────────────────────────────────────────
    /** 导出结果回执（真正的文件拷贝在选择器回调里完成）。 */
    fun notifyExportResult(ok: Boolean, label: String) {
        if (ok) {
            AppHaptics.notify(HapticNotify.SUCCESS)
            notify("已导出「$label」")
        } else {
            AppHaptics.notify(HapticNotify.WARNING)
            notify("导出失败")
        }
    }

    /** 设置页展示用：后台统计可清理缓存大小。 */
    suspend fun estimateCacheBytes(): Long = withContext(Dispatchers.Default) {
        val activeIds = repository.jobs.value.filter { it.isActive }.map { it.id }.toSet()
        val referencedImports = repository.jobs.value.map { it.audio.path }.toSet()
        var total = 0L
        listOf(
            PlatformPaths.cacheDir() + "/stems",
            PlatformPaths.filesDir() + "/separated",
        ).forEach { dir ->
            PlatformFs.list(dir).forEach { name ->
                if (name !in activeIds) total += PlatformFs.size("$dir/$name")
            }
        }
        val importedDir = PlatformPaths.cacheDir() + "/imported"
        PlatformFs.list(importedDir).forEach { name ->
            val dir = "$importedDir/$name"
            if (referencedImports.none { it.startsWith(dir) }) total += PlatformFs.size(dir)
        }
        total
    }

    fun clearCache() {
        viewModelScope.launch {
            val activeIds = repository.jobs.value.filter { it.isActive }.map { it.id }.toSet()
            val referencedImports = repository.jobs.value.map { it.audio.path }.toSet()
            var freed = 0L
            withContext(Dispatchers.Default) {
                listOf(
                    PlatformPaths.cacheDir() + "/stems",
                    PlatformPaths.filesDir() + "/separated",
                ).forEach { dir ->
                    PlatformFs.list(dir).forEach { name ->
                        if (name !in activeIds) {
                            val sub = "$dir/$name"
                            freed += PlatformFs.size(sub)
                            PlatformFs.deleteRecursive(sub)
                        }
                    }
                }
                val importedDir = PlatformPaths.cacheDir() + "/imported"
                PlatformFs.list(importedDir).forEach { name ->
                    val dir = "$importedDir/$name"
                    if (referencedImports.none { it.startsWith(dir) }) {
                        freed += PlatformFs.size(dir)
                        PlatformFs.deleteRecursive(dir)
                    }
                }
            }
            notify(if (freed <= 0L) "缓存已是空的" else "已清理 ${fmtBytes(freed)} 缓存")
        }
    }

    fun notify(message: String) {
        _notices.trySend(message)
    }

    /** 导入到 cache/imported/<ts>/ 的源文件在任务结束/取消选择后清理，避免长期占盘。 */
    private fun cleanupImported(path: String) {
        viewModelScope.launch(Dispatchers.Default) { cleanupImportedNow(path) }
    }

    private fun cleanupImportedNow(path: String) {
        val marker = "/imported/"
        val idx = path.indexOf(marker)
        if (idx < 0) return
        val dir = path.substring(0, idx + marker.length) + path.substring(idx + marker.length).substringBefore('/')
        runCatching { PlatformFs.deleteRecursive(dir) }
    }

    private fun newJobId(): String {
        val chars = "0123456789abcdef"
        val sb = StringBuilder(32)
        repeat(8) { sb.append(chars[Random.nextInt(16)]) }
        sb.append('-')
        repeat(4) { sb.append(chars[Random.nextInt(16)]) }
        sb.append('-')
        repeat(4) { sb.append(chars[Random.nextInt(16)]) }
        sb.append('-')
        repeat(12) { sb.append(chars[Random.nextInt(16)]) }
        return sb.toString()
    }
}

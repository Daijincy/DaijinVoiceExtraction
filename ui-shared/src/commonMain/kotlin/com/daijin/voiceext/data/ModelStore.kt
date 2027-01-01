package com.daijin.voiceext.data

import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.platform.ModelFiles
import com.daijin.voiceext.platform.PickedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * 模型仓库：下载（校验 SHA256）+ 导入 + 移除，状态以 [State] 暴露给模型页。
 * 启动时先 [prime] 做廉价的存在性检查（主线程安全），再在后台线程 [refresh] 做完整 SHA256 校验，
 * 避免冷启动首帧被 33MB 权重的哈希阻塞。
 */
class ModelStore {

    enum class Status { ABSENT, DOWNLOADING, READY, FAILED }

    data class State(
        val status: Status = Status.ABSENT,
        val progress: Float = 0f,
        val error: String? = null,
        val sizeMb: Int = 0,
        /** 当前尝试的源描述（下载中展示） */
        val source: String = "",
        /** 下载中已接收 / 总字节（用于 MB 显示） */
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L,
        /** 后台正在做全量校验 */
        val verifying: Boolean = false,
    )

    private val _states = MutableStateFlow(
        CatalogModels.visible.associate { it.id to State() },
    )
    val states: StateFlow<Map<String, State>> = _states.asStateFlow()

    /** 是否在启动/切换设置时做完整 SHA 校验（设置页「启动时自动校验权重」）。关闭时只做存在性检查。 */
    var autoVerify: Boolean = true

    /** 当前正在下载的模型 id（用于取消下载）。 */
    private var downloadingId: String? = null

    /** 廉价预热：只看文件是否存在，不读盘哈希。 */
    fun prime() {
        _states.update { map ->
            map.mapValues { (id, old) ->
                if (old.status == Status.DOWNLOADING) old
                else {
                    val spec = CatalogModels.visibleById(id)
                    if (spec != null && ModelFiles.isInstalled(spec)) {
                        State(status = Status.READY, sizeMb = ModelFiles.sizeMb(spec), verifying = true)
                    } else State()
                }
            }
        }
    }

    /** 完整校验（后台线程）：存在但哈希不符则自愈删除并标 FAILED。 */
    suspend fun refresh() = withContext(Dispatchers.Default) {
        val verified = CatalogModels.visible.associate { spec ->
            val installed = ModelFiles.isInstalled(spec)
            if (!installed) {
                spec.id to State()
            } else if (!autoVerify) {
                // 用户关闭了自动校验：只确认存在，不读盘哈希
                spec.id to State(status = Status.READY, sizeMb = ModelFiles.sizeMb(spec))
            } else {
                val bad = ModelFiles.checkLocal(spec)
                if (bad != null) {
                    ModelFiles.remove(spec)
                    spec.id to State(status = Status.FAILED, error = "本地权重损坏：$bad，请重新下载")
                } else {
                    spec.id to State(status = Status.READY, sizeMb = ModelFiles.sizeMb(spec))
                }
            }
        }
        _states.update { map ->
            map.mapValues { (id, old) ->
                if (old.status == Status.DOWNLOADING) old else verified[id] ?: old
            }
        }
    }

    fun fileFor(id: String): String =
        CatalogModels.visibleById(id)?.let { ModelFiles.pathOf(it) } ?: ""

    fun isReady(id: String): Boolean = _states.value[id]?.status == Status.READY

    private fun setState(id: String, state: State) {
        _states.update { it + (id to state) }
    }

    /** 下载权重：成功后自动校验（由 ModelFiles 内部完成），此处只更新界面状态。 */
    suspend fun download(id: String) {
        val spec = CatalogModels.visibleById(id) ?: return
        if (_states.value[id]?.status == Status.DOWNLOADING) return
        if (!spec.downloadable && spec.coreMl == null) {
            setState(id, State(status = Status.FAILED, error = "该模型需导入 ONNX 权重"))
            return
        }
        val totalBytes = spec.coreMl?.assets?.sumOf { it.bytes } ?: 0L
        downloadingId = id
        setState(id, State(status = Status.DOWNLOADING, totalBytes = totalBytes))
        val error = withContext(Dispatchers.Default) {
            try {
                ModelFiles.download(spec) { progress, source ->
                    setState(
                        id,
                        State(
                            status = Status.DOWNLOADING,
                            progress = progress,
                            source = source,
                            downloadedBytes = (progress * totalBytes).toLong(),
                            totalBytes = totalBytes,
                        ),
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                setState(id, State(status = Status.FAILED, error = "已取消"))
                throw e
            } catch (e: Throwable) {
                e.message ?: "网络错误"
            }
        }
        if (downloadingId == id) downloadingId = null
        if (error == null) {
            setState(
                id,
                State(status = Status.READY, sizeMb = ModelFiles.sizeMb(spec)),
            )
        } else {
            setState(id, State(status = Status.FAILED, error = error))
        }
    }

    /** 取消正在进行的下载：底层 abort 连接/取消 URLSession，download() 会以「已取消」收尾。 */
    fun cancelDownload(id: String) {
        if (downloadingId != id) return
        runCatching { ModelFiles.cancelDownload() }
    }

    /** 从选择器选中的文件导入权重（先拷入沙盒再验真与 SHA256）。 */
    suspend fun importFrom(id: String, file: PickedFile) {
        val spec = CatalogModels.visibleById(id) ?: return
        val error = withContext(Dispatchers.Default) {
            try {
                ModelFiles.importFile(spec, file)
            } catch (e: Throwable) {
                e.message ?: "导入失败"
            }
        }
        if (error == null) {
            setState(
                id,
                State(status = Status.READY, sizeMb = ModelFiles.sizeMb(spec), source = "已导入"),
            )
        } else {
            setState(id, State(status = Status.FAILED, error = error))
        }
    }

    fun remove(id: String) {
        val spec = CatalogModels.visibleById(id) ?: return
        ModelFiles.remove(spec)
        setState(id, State())
    }
}

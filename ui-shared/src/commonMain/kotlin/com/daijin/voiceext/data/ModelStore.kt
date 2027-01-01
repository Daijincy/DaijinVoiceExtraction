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
 * 平台差异（Android: ONNX + 多源并行下载；iOS: Core ML .mlpackage 逐文件下载）全部收在 [ModelFiles]。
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
    )

    private val _states = MutableStateFlow(
        CatalogModels.visible.associate { it.id to State() },
    )
    val states: StateFlow<Map<String, State>> = _states.asStateFlow()

    init {
        refresh()
    }

    fun fileFor(id: String): String =
        CatalogModels.visibleById(id)?.let { ModelFiles.pathOf(it) } ?: ""

    fun isReady(id: String): Boolean = _states.value[id]?.status == Status.READY

    fun refresh() {
        _states.update { map ->
            map.mapValues { (id, old) ->
                if (old.status == Status.DOWNLOADING) old
                else {
                    val spec = CatalogModels.visibleById(id)
                    if (spec == null || !ModelFiles.isInstalled(spec)) {
                        State()
                    } else {
                        val bad = ModelFiles.checkLocal(spec)
                        if (bad != null) {
                            // 旧版本可能把 HTML 错误页/截断内容当成权重落盘，这里自愈
                            ModelFiles.remove(spec)
                            State(status = Status.FAILED, error = "本地权重损坏：$bad，请重新下载或导入")
                        } else {
                            State(status = Status.READY, sizeMb = ModelFiles.sizeMb(spec))
                        }
                    }
                }
            }
        }
    }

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
        setState(id, State(status = Status.DOWNLOADING))
        val error = withContext(Dispatchers.Default) {
            try {
                ModelFiles.download(spec) { progress, source ->
                    setState(
                        id,
                        State(status = Status.DOWNLOADING, progress = progress, source = source),
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                setState(id, State(status = Status.FAILED, error = "已取消"))
                throw e
            } catch (e: Throwable) {
                e.message ?: "网络错误"
            }
        }
        if (error == null) {
            setState(
                id,
                State(status = Status.READY, sizeMb = ModelFiles.sizeMb(spec)),
            )
        } else {
            setState(id, State(status = Status.FAILED, error = error))
        }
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

package com.daijin.voiceext.data

import android.content.Context
import android.net.Uri
import com.daijin.voiceext.core.model.CatalogModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 模型仓库：HQ3 官方 ONNX 在线下载（带进度），其余模型 SAF 导入。
 * 权重落盘 filesDir/models/<id>.onnx；就绪 = 文件存在且 > 1MB。
 */
class ModelStore(private val context: Context) {

    enum class Status { ABSENT, DOWNLOADING, READY, FAILED }

    data class State(
        val status: Status = Status.ABSENT,
        val progress: Float = 0f,
        val error: String? = null,
        val sizeMb: Int = 0,
    )

    private val _states = MutableStateFlow(
        CatalogModels.all.associate { it.id to State() },
    )
    val states: StateFlow<Map<String, State>> = _states.asStateFlow()

    init {
        refresh()
    }

    fun fileFor(id: String): File = File(context.filesDir, "models/$id.onnx")

    fun isReady(id: String): Boolean = _states.value[id]?.status == Status.READY

    fun refresh() {
        _states.update { map ->
            map.mapValues { (id, old) ->
                if (old.status == Status.DOWNLOADING) old
                else {
                    val f = fileFor(id)
                    if (f.exists() && f.length() > 1_000_000) {
                        State(status = Status.READY, sizeMb = (f.length() / 1_048_576).toInt())
                    } else State()
                }
            }
        }
    }

    private fun setState(id: String, state: State) {
        _states.update { it + (id to state) }
    }

    /** 在线下载官方 ONNX（仅 downloadUrl 非空的模型）。 */
    suspend fun download(id: String): Unit = withContext(Dispatchers.IO) {
        val spec = CatalogModels.byId(id) ?: return@withContext
        val url = spec.downloadUrl
        if (url == null) {
            setState(id, State(status = Status.FAILED, error = "该模型需导入 ONNX 权重"))
            return@withContext
        }
        if (_states.value[id]?.status == Status.DOWNLOADING) return@withContext
        setState(id, State(status = Status.DOWNLOADING))
        val target = fileFor(id)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        target.parentFile?.mkdirs()
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 20_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "DaijinVoiceExtraction")
            conn.connect()
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            val total = conn.contentLengthLong.coerceAtLeast(1L)
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(128 * 1024)
                    var read = 0L
                    var lastEmit = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (read - lastEmit > 512 * 1024) {
                            lastEmit = read
                            setState(
                                id,
                                State(
                                    status = Status.DOWNLOADING,
                                    progress = (read.toFloat() / total).coerceIn(0f, 1f),
                                ),
                            )
                        }
                    }
                }
            }
            check(tmp.length() > 1_000_000) { "下载文件过小，可能不完整" }
            tmp.renameTo(target)
            setState(id, State(status = Status.READY, sizeMb = (target.length() / 1_048_576).toInt()))
        } catch (e: Exception) {
            tmp.delete()
            setState(id, State(status = Status.FAILED, error = e.message ?: "下载失败"))
        } finally {
            conn?.disconnect()
        }
    }

    /** 从 SAF uri 导入 ONNX 权重。 */
    suspend fun importFrom(id: String, uri: Uri): Unit = withContext(Dispatchers.IO) {
        val target = fileFor(id)
        target.parentFile?.mkdirs()
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out -> input.copyTo(out, 128 * 1024) }
            } ?: error("无法读取所选文件")
            check(target.length() > 1_000_000) { "文件过小，不是有效的 ONNX 权重" }
            setState(id, State(status = Status.READY, sizeMb = (target.length() / 1_048_576).toInt()))
        } catch (e: Exception) {
            target.delete()
            setState(id, State(status = Status.FAILED, error = e.message ?: "导入失败"))
        }
    }

    fun remove(id: String) {
        fileFor(id).delete()
        setState(id, State())
    }
}
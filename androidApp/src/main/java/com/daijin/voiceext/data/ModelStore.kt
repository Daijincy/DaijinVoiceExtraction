package com.daijin.voiceext.data

import android.content.Context
import android.net.Uri
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.probeOnnxFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 模型仓库：多源下载（GH proxy 优先 → 自有仓库直连 → 上游直连），
 * 下载后 SHA256 校验；支持 SAF 导入与移除。
 * 权重落盘 filesDir/models/<id>.onnx。
 */
class ModelStore(private val context: Context) {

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
                    if (!f.exists()) {
                        State()
                    } else {
                        val bad = probeOnnx(f)
                        if (bad != null) {
                            // 旧版本可能把 HTML 错误页/截断内容当成权重落盘，这里自愈
                            f.delete()
                            State(status = Status.FAILED, error = "本地权重损坏：$bad，请重新下载或导入")
                        } else {
                            State(status = Status.READY, sizeMb = (f.length() / 1_048_576).toInt())
                        }
                    }
                }
            }
        }
    }

    private fun setState(id: String, state: State) {
        _states.update { it + (id to state) }
    }

    /** 候选源：proxy(镜像) → proxy(上游) → 直连镜像 → 直连上游。 */
    private fun candidateUrls(id: String): List<Pair<String, String>> {
        val spec = CatalogModels.byId(id) ?: return emptyList()
        val urls = listOfNotNull(spec.mirrorUrl, spec.upstreamUrl)
        val out = mutableListOf<Pair<String, String>>()
        for (proxy in PROXIES) {
            urls.forEach { out += ("${proxyName(proxy)}" to proxy + it) }
        }
        urls.forEach { out += ("直连" to it) }
        return out
    }

    private fun proxyName(proxy: String): String = when {
        proxy.contains("gh-proxy.org") -> "gh-proxy.org"
        proxy.contains("ghproxy.net") -> "ghproxy.net"
        else -> "代理"
    }

    /**
     * 快速判定文件是否为 ONNX ModelProto。
     * 返回 null 表示通过，否则返回可展示的失败原因。
     * ONNX 首字段固定是 ir_version（field 1，varint），故首字节必须是 0x08。
     */
    fun probeOnnx(f: File): String? = probeOnnxFile(f)

    private fun sha256Of(f: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * 下载权重。v0.8：支持 Range 的源走 4 线程分段并行下载（RandomAccessFile
     * 定位写 + 原子进度），失败自动回退单流；不支持 Range 的源直接单流。
     * 落盘后统一 SHA256 校验，多源依次尝试。
     */
    suspend fun download(id: String): Unit = withContext(Dispatchers.IO) {
        val spec = CatalogModels.byId(id) ?: return@withContext
        if (!spec.downloadable) {
            setState(id, State(status = Status.FAILED, error = "该模型需导入 ONNX 权重"))
            return@withContext
        }
        if (_states.value[id]?.status == Status.DOWNLOADING) return@withContext

        val target = fileFor(id)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        target.parentFile?.mkdirs()
        var lastError = "下载失败"

        for ((sourceName, url) in candidateUrls(id)) {
            currentCoroutineContext().ensureActive()
            setState(id, State(status = Status.DOWNLOADING, source = sourceName))
            try {
                // 探测源：状态码 / Content-Type / 长度 / Range 支持
                var total = 0L
                var ranged = false
                (URL(url).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", UA)
                    connect()
                    check(responseCode == 200) { "HTTP $responseCode" }
                    val ctype = contentType?.lowercase().orEmpty()
                    check(!ctype.contains("text/html")) { "该源返回网页而非模型（Content-Type: $ctype）" }
                    total = contentLengthLong.coerceAtLeast(1L)
                    ranged = getHeaderField("Accept-Ranges")?.contains("bytes") == true
                    disconnect()
                }
                if (ranged && total > 8L * 1_048_576) {
                    try {
                        downloadParallel(url, tmp, total, id, sourceName)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // 并行失败（如代理剥离 Range）回退单流
                        tmp.delete()
                        downloadSingle(url, tmp, total, id, sourceName)
                    }
                } else {
                    downloadSingle(url, tmp, total, id, sourceName)
                }
                check(tmp.length() > 1_000_000) { "文件过小，可能不完整" }
                if (total > 1_000_000) check(tmp.length() == total) { "下载不完整：${tmp.length()}/$total" }
                probeOnnx(tmp)?.let { reason -> error(reason) }
                val sha = sha256Of(tmp)
                if (spec.sha256 != null && !sha.equals(spec.sha256, ignoreCase = true)) {
                    tmp.delete()
                    lastError = "SHA256 不符：期望 ${spec.sha256.take(12)}…，实际 ${sha.take(12)}…（文件被代理改写或下载不完整）"
                    continue
                }
                tmp.renameTo(target)
                setState(
                    id,
                    State(status = Status.READY, sizeMb = (target.length() / 1_048_576).toInt()),
                )
                return@withContext
            } catch (e: kotlinx.coroutines.CancellationException) {
                tmp.delete()
                setState(id, State(status = Status.FAILED, error = "已取消"))
                throw e
            } catch (e: Exception) {
                tmp.delete()
                lastError = "${e.message ?: "网络错误"}（源：$sourceName）"
            }
        }
        setState(id, State(status = Status.FAILED, error = "所有源均失败：$lastError"))
    }

    private fun emitProgress(id: String, read: Long, total: Long, sourceName: String) {
        setState(
            id,
            State(
                status = Status.DOWNLOADING,
                progress = (read.toFloat() / total).coerceIn(0f, 1f),
                source = sourceName,
            ),
        )
    }

    /** 单流下载（不支持 Range 的源 / 并行回退）。 */
    private suspend fun downloadSingle(url: String, tmp: File, total: Long, id: String, sourceName: String) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", UA)
            conn.connect()
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(128 * 1024)
                    var read = 0L
                    var lastEmit = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (read - lastEmit > 512 * 1024) {
                            lastEmit = read
                            emitProgress(id, read, total, sourceName)
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    /** 4 线程分段并行下载：各段独立连接 + 断点续传重试，定位写同一临时文件。 */
    private suspend fun downloadParallel(url: String, tmp: File, total: Long, id: String, sourceName: String) {
        val threads = 4
        val seg = total / threads
        val done = java.util.concurrent.atomic.AtomicLong(0)
        val raf = java.io.RandomAccessFile(tmp, "rw")
        raf.setLength(total)
        try {
            kotlinx.coroutines.coroutineScope {
                (0 until threads).map { i ->
                    kotlinx.coroutines.async(Dispatchers.IO) {
                        val segEnd = if (i == threads - 1) total - 1 else (i + 1) * seg - 1
                        var pos = i * seg
                        var attempt = 0
                        while (pos <= segEnd) {
                            currentCoroutineContext().ensureActive()
                            var conn: HttpURLConnection? = null
                            try {
                                conn = URL(url).openConnection() as HttpURLConnection
                                conn.instanceFollowRedirects = true
                                conn.connectTimeout = 15_000
                                conn.readTimeout = 30_000
                                conn.setRequestProperty("User-Agent", UA)
                                conn.setRequestProperty("Range", "bytes=$pos-$segEnd")
                                conn.connect()
                                check(conn.responseCode == 206) { "源不支持 Range（HTTP ${conn.responseCode}）" }
                                conn.inputStream.use { input ->
                                    val buf = ByteArray(128 * 1024)
                                    while (pos <= segEnd) {
                                        currentCoroutineContext().ensureActive()
                                        val want = minOf(buf.size.toLong(), segEnd - pos + 1).toInt()
                                        val n = input.read(buf, 0, want)
                                        if (n < 0) break
                                        synchronized(raf) {
                                            raf.seek(pos)
                                            raf.write(buf, 0, n)
                                        }
                                        pos += n
                                        val d = done.addAndGet(n.toLong())
                                        if (d % (512 * 1024) < n) emitProgress(id, d, total, sourceName)
                                    }
                                }
                                attempt = 0
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                attempt++
                                if (attempt > 3) throw e
                            } finally {
                                conn?.disconnect()
                            }
                        }
                    }
                }.awaitAll()
            }
        } finally {
            raf.close()
        }
        emitProgress(id, total, total, sourceName)
    }

    /** 从 SAF uri 导入 ONNX 权重：先落临时文件，验头部与 SHA256 通过才转正。 */
    suspend fun importFrom(id: String, uri: Uri): Unit = withContext(Dispatchers.IO) {
        val target = fileFor(id)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.importing")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { out -> input.copyTo(out, 256 * 1024) }
            } ?: error("无法读取所选文件")
            probeOnnx(tmp)?.let { error("导入失败：$it") }
            val sha = sha256Of(tmp)
            val expect = CatalogModels.byId(id)?.sha256
            if (expect != null && !sha.equals(expect, ignoreCase = true)) {
                error(
                    "导入失败：SHA256 与官方权重不一致，文件可能下错、被代理改写或未下载完整。\n" +
                        "实际 ${sha.take(16)}…\n期望 ${expect.take(16)}…",
                )
            }
            if (target.exists()) target.delete()
            check(tmp.renameTo(target)) { "写入失败，请检查存储空间" }
            setState(
                id,
                State(
                    status = Status.READY,
                    sizeMb = (target.length() / 1_048_576).toInt(),
                    source = "已导入 · ${sha.take(8)}",
                ),
            )
        } catch (e: Exception) {
            tmp.delete()
            setState(id, State(status = Status.FAILED, error = e.message ?: "导入失败"))
        }
    }

    fun remove(id: String) {
        fileFor(id).delete()
        setState(id, State())
    }

    companion object {
        private const val UA = "DaijinVoiceExtraction"

        /** GH 加速前缀：按 gh-proxy 官方规范，直接拼在完整 GitHub URL 前面。 */
        val PROXIES = listOf(
            "https://gh-proxy.org/",
            "https://ghproxy.net/",
        )
    }
}
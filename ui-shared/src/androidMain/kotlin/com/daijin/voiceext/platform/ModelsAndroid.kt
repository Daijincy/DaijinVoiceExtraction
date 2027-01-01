package com.daijin.voiceext.platform

import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.probeOnnxFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong

/**
 * Android 权重布局：`filesDir/models/<id>.onnx`（ONNX Runtime）。
 * 多源下载：GH proxy 镜像 → 上游直连；支持 Range 的源走 4 线程分段并行，
 * 失败回退单流；落盘后 SHA256 校验；支持 SAF 导入（导入文件已由选择器拷入沙盒）。
 */
actual object ModelFiles {

    private const val UA = "DaijinVoiceExtraction"

    private val cancelFlag = java.util.concurrent.atomic.AtomicBoolean(false)

    private class DownloadCanceled : RuntimeException("已取消")

    private fun checkCanceled() {
        if (cancelFlag.get()) throw DownloadCanceled()
    }

    actual fun cancelDownload() {
        cancelFlag.set(true)
    }

    private fun fileOf(spec: ModelSpec): File =
        File(DaijinAndroid.app.filesDir, "models/${spec.id}.onnx")

    actual fun pathOf(spec: ModelSpec): String = fileOf(spec).absolutePath

    actual fun isInstalled(spec: ModelSpec): Boolean = fileOf(spec).exists()

    actual fun checkLocal(spec: ModelSpec): String? = probeOnnxFile(pathOf(spec))

    actual fun sizeMb(spec: ModelSpec): Int = (fileOf(spec).length() / 1_048_576).toInt()

    actual fun remove(spec: ModelSpec) {
        val f = fileOf(spec)
        runCatching { f.delete() }
        runCatching { File(f.parentFile, "${f.name}.tmp").delete() }
    }

    /** 候选源：proxy(镜像) → proxy(上游) → 直连镜像 → 直连上游。 */
    private fun candidateUrls(spec: ModelSpec): List<Pair<String, String>> {
        val urls = listOfNotNull(spec.mirrorUrl, spec.upstreamUrl)
        val out = mutableListOf<Pair<String, String>>()
        for (proxy in PROXIES) {
            urls.forEach { out += (proxyName(proxy) to proxy + it) }
        }
        urls.forEach { out += ("直连" to it) }
        return out
    }

    private fun proxyName(proxy: String): String = when {
        proxy.contains("gh-proxy.org") -> "gh-proxy.org"
        proxy.contains("ghproxy.net") -> "ghproxy.net"
        else -> "代理"
    }

    actual suspend fun download(spec: ModelSpec, onProgress: (Float, String) -> Unit): String? =
        withContext(Dispatchers.IO) {
            if (!spec.downloadable) return@withContext "该模型需导入 ONNX 权重"
            cancelFlag.set(false)
            val target = fileOf(spec)
            val tmp = File(target.parentFile, "${target.name}.tmp")
            target.parentFile?.mkdirs()
            var lastError = "下载失败"

            for ((sourceName, url) in candidateUrls(spec)) {
                currentCoroutineContext().ensureActive()
                checkCanceled()
                onProgress(0f, sourceName)
                try {
                    // 探测源：状态码 / Content-Type / 长度 / Range 支持
                    var total: Long
                    var ranged: Boolean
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
                            downloadParallel(url, tmp, total, sourceName, onProgress)
                        } catch (e: DownloadCanceled) {
                            throw e
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // 并行失败（如代理剥离 Range）回退单流
                            tmp.delete()
                            downloadSingle(url, tmp, total, sourceName, onProgress)
                        }
                    } else {
                        downloadSingle(url, tmp, total, sourceName, onProgress)
                    }
                    check(tmp.length() > 1_000_000) { "文件过小，可能不完整" }
                    if (total > 1_000_000) check(tmp.length() == total) { "下载不完整：${tmp.length()}/$total" }
                    probeOnnxFile(tmp.absolutePath)?.let { reason -> error(reason) }
                    val sha = sha256OfFile(tmp.absolutePath)
                    if (spec.sha256 != null && !sha.equals(spec.sha256, ignoreCase = true)) {
                        tmp.delete()
                        lastError = "SHA256 不符：期望 ${spec.sha256.take(12)}…，实际 ${sha.take(12)}…（文件被代理改写或下载不完整）"
                        continue
                    }
                    if (target.exists()) target.delete()
                    check(tmp.renameTo(target)) { "写入失败，请检查存储空间" }
                    return@withContext null
                } catch (e: DownloadCanceled) {
                    tmp.delete()
                    return@withContext "已取消"
                } catch (e: kotlinx.coroutines.CancellationException) {
                    tmp.delete()
                    throw e
                } catch (e: Exception) {
                    tmp.delete()
                    lastError = "${e.message ?: "网络错误"}（源：$sourceName）"
                }
            }
            "所有源均失败：$lastError"
        }

    /** 单流下载（不支持 Range 的源 / 并行回退）。 */
    private suspend fun downloadSingle(
        url: String,
        tmp: File,
        total: Long,
        sourceName: String,
        onProgress: (Float, String) -> Unit,
    ) {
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
                        checkCanceled()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (read - lastEmit > 512 * 1024) {
                            lastEmit = read
                            onProgress((read.toFloat() / total).coerceIn(0f, 1f), sourceName)
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    /** 4 线程分段并行下载：各段独立连接 + 断点续传重试，定位写同一临时文件。 */
    private suspend fun downloadParallel(
        url: String,
        tmp: File,
        total: Long,
        sourceName: String,
        onProgress: (Float, String) -> Unit,
    ) {
        val threads = 4
        val seg = total / threads
        val done = AtomicLong(0)
        val raf = RandomAccessFile(tmp, "rw")
        raf.setLength(total)
        try {
            kotlinx.coroutines.coroutineScope {
                (0 until threads).map { i ->
                    async(Dispatchers.IO) {
                        val segEnd = if (i == threads - 1) total - 1 else (i + 1) * seg - 1
                        var pos = i * seg
                        var attempt = 0
                        while (pos <= segEnd) {
                            currentCoroutineContext().ensureActive()
                            checkCanceled()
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
                                        if (d % (512 * 1024) < n) {
                                            onProgress((d.toFloat() / total).coerceIn(0f, 1f), sourceName)
                                        }
                                    }
                                }
                                attempt = 0
                            } catch (e: DownloadCanceled) {
                                throw e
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
        onProgress(1f, sourceName)
    }

    /** 导入用户自备的 ONNX 权重（选择器已把文件拷进沙盒）：验头部与 SHA256 通过才转正。 */
    actual suspend fun importFile(spec: ModelSpec, file: PickedFile): String? =
        withContext(Dispatchers.IO) {
            val target = fileOf(spec)
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.importing")
            try {
                val src = File(file.path)
                check(src.exists()) { "无法读取所选文件" }
                src.inputStream().use { input ->
                    tmp.outputStream().use { out -> input.copyTo(out, 256 * 1024) }
                }
                probeOnnxFile(tmp.absolutePath)?.let { error("导入失败：$it") }
                val sha = sha256OfFile(tmp.absolutePath)
                val expect = spec.sha256
                if (expect != null && !sha.equals(expect, ignoreCase = true)) {
                    error(
                        "导入失败：SHA256 与官方权重不一致，文件可能下错、被代理改写或未下载完整。\n" +
                            "实际 ${sha.take(16)}…\n期望 ${expect.take(16)}…",
                    )
                }
                if (target.exists()) target.delete()
                check(tmp.renameTo(target)) { "写入失败，请检查存储空间" }
                null
            } catch (e: Exception) {
                runCatching { tmp.delete() }
                e.message ?: "导入失败"
            }
        }

    private val PROXIES = listOf(
        "https://gh-proxy.org/",
        "https://ghproxy.net/",
    )
}

@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.daijin.voiceext.platform

import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.util.Sha256
import com.haooz.chedule.data.platform.toByteArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time

/**
 * iOS 权重布局：`Documents/models/<id>/<dirName>.mlpackage/...`（Core ML，原生推理，不走 ONNX Runtime）。
 * 逐文件下载（aduoer-uvr 发布的 FP16 Core ML 包，与 Android 同一份上游 UVR 权重），
 * 每个文件单独 SHA256 校验；iOS 暂不支持手动导入 .mlpackage。
 */
actual object ModelFiles {

    private fun pkgDir(spec: ModelSpec): String = PlatformPaths.filesDir() + "/models/" + spec.id

    actual fun pathOf(spec: ModelSpec): String {
        val coreMl = spec.coreMl ?: return ""
        return pkgDir(spec) + "/" + coreMl.dirName
    }

    actual fun isInstalled(spec: ModelSpec): Boolean {
        val coreMl = spec.coreMl ?: return false
        return PlatformFs.exists(pkgDir(spec) + "/" + coreMl.dirName + "/Manifest.json")
    }

    actual fun checkLocal(spec: ModelSpec): String? {
        val coreMl = spec.coreMl ?: return "该模型没有 Core ML 权重"
        val root = pathOf(spec)
        if (root.isEmpty()) return "该模型没有 Core ML 权重"
        for (asset in coreMl.assets) {
            val p = root + "/" + asset.path
            if (!PlatformFs.exists(p)) return "缺少权重文件 ${asset.path}"
            val sha = sha256OfFile(p)
            if (!sha.equals(asset.sha256, ignoreCase = true)) {
                return "权重文件 ${asset.path} 校验失败（SHA256 不符）"
            }
        }
        return null
    }

    actual fun sizeMb(spec: ModelSpec): Int {
        val root = pathOf(spec)
        if (root.isEmpty()) return 0
        return (PlatformFs.size(root) / 1048576L).toInt()
    }

    actual suspend fun download(spec: ModelSpec, onProgress: (Float, String) -> Unit): String? =
        withContext(Dispatchers.Default) {
            val coreMl = spec.coreMl ?: return@withContext "该模型没有 Core ML 权重"
            val root = pathOf(spec)
            PlatformFs.deleteRecursive(pkgDir(spec))
            val total = coreMl.assets.sumOf { it.bytes }.coerceAtLeast(1L)
            var done = 0L
            for (asset in coreMl.assets) {
                onProgress((done.toFloat() / total).coerceIn(0f, 1f), "aduoer-uvr")
                val data = fetchSync(asset.url, 30.0)
                    ?: return@withContext fail(pkgDir(spec), "下载失败：${asset.url}")
                val bytes = data.toByteArray()
                if (bytes.size.toLong() != asset.bytes) {
                    return@withContext fail(pkgDir(spec), "文件大小不符（${asset.path}：${bytes.size}/${asset.bytes}）")
                }
                val sha = Sha256.hex(Sha256().also { it.update(bytes) }.digest())
                if (!sha.equals(asset.sha256, ignoreCase = true)) {
                    return@withContext fail(pkgDir(spec), "SHA256 不符（${asset.path}）")
                }
                val ok = PlatformFs.writeBytes(root + "/" + asset.path, bytes)
                if (!ok) return@withContext fail(pkgDir(spec), "写入失败，请检查存储空间")
                done += bytes.size
                onProgress((done.toFloat() / total).coerceIn(0f, 1f), "aduoer-uvr")
            }
            onProgress(1f, "aduoer-uvr")
            null
        }

    private fun fail(dir: String, message: String): String {
        PlatformFs.deleteRecursive(dir)
        return message
    }

    actual suspend fun importFile(spec: ModelSpec, file: PickedFile): String? =
        "iOS 版请直接在模型库下载官方 Core ML 权重（暂不支持手动导入）"

    actual fun remove(spec: ModelSpec) {
        if (spec.coreMl == null) return
        PlatformFs.deleteRecursive(pkgDir(spec))
    }

    /** 同步 HTTPS 拉取（后台线程调用）：带请求超时，非 2xx 视为失败。 */
    private fun fetchSync(url: String, timeoutSec: Double): NSData? {
        val nsUrl = NSURL.URLWithString(url) ?: return null
        val config = NSURLSessionConfiguration.ephemeralSessionConfiguration()
        config.timeoutIntervalForRequest = timeoutSec
        val session = NSURLSession.sessionWithConfiguration(config)
        val semaphore = dispatch_semaphore_create(0)
        var out: NSData? = null
        session.dataTaskWithURL(nsUrl) { data, response, _ ->
            val http = response as? NSHTTPURLResponse
            val code = http?.statusCode?.toInt() ?: 0
            if (code in 200..299) out = data
            dispatch_semaphore_signal(semaphore)
        }.resume()
        val timeoutNs = (timeoutSec * 1000000000.0).toLong()
        dispatch_semaphore_wait(semaphore, dispatch_time(DISPATCH_TIME_NOW, timeoutNs))
        runCatching { session.finishTasksAndInvalidate() }
        return out
    }
}

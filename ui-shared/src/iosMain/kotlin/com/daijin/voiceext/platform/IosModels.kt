@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.daijin.voiceext.platform

import com.daijin.voiceext.core.model.ModelSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * iOS 权重布局：`Documents/models/<id>/<dirName>.mlpackage/...`（Core ML，原生推理）。
 * 下载走 Swift 桥的流式 URLSession（按字节回调进度 + 超时 120s + 失败重试 2 次）；
 * 先落到 `<id>.tmp/` 临时目录，逐文件校验通过后原子替换正式目录——失败不破坏已有可用权重。
 * 每个文件单独 SHA256 校验；iOS 不支持手动导入 .mlpackage。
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
            val downloader = DaijinIosNative.downloader
                ?: return@withContext "下载桥未注册（Swift 侧未注入 DaijinDownloadBridge）"
            val tmpRoot = pkgDir(spec) + ".tmp"
            PlatformFs.deleteRecursive(tmpRoot)
            val total = coreMl.assets.sumOf { it.bytes }.coerceAtLeast(1L)
            var done = 0L
            val throttled = ProgressThrottle { bytes, len ->
                val frac = ((done + bytes).toFloat() / total).coerceIn(0f, 1f)
                onProgress(frac, "aduoer-uvr")
            }
            for (asset in coreMl.assets) {
                val dest = tmpRoot + "/" + asset.path
                PlatformFs.mkdirs(dest.substringBeforeLast('/', tmpRoot))
                var attempt = 0
                var lastError = ""
                var ok = false
                while (attempt < 3 && !ok) {
                    if (attempt > 0) delay(800L * attempt)
                    throttled.reset()
                    val err = downloader.download(
                        url = asset.url,
                        destPath = dest,
                        listener = object : DaijinDownloadListener {
                            override fun onProgress(bytes: Long, total: Long) {
                                throttled.report(bytes)
                            }
                        },
                    )
                    if (err.isNotEmpty()) {
                        lastError = err
                        attempt++
                        continue
                    }
                    // 大小 + SHA 校验
                    val size = PlatformFs.size(dest)
                    if (size != asset.bytes) {
                        lastError = "文件大小不符（${asset.path}：$size/${asset.bytes}）"
                        PlatformFs.delete(dest)
                        attempt++
                        continue
                    }
                    val sha = sha256OfFile(dest)
                    if (!sha.equals(asset.sha256, ignoreCase = true)) {
                        lastError = "SHA256 不符（${asset.path}）"
                        PlatformFs.delete(dest)
                        attempt++
                        continue
                    }
                    ok = true
                }
                if (!ok) {
                    PlatformFs.deleteRecursive(tmpRoot)
                    return@withContext "下载失败（${asset.path}）：$lastError"
                }
                done += asset.bytes
                throttled.reset()
                onProgress((done.toFloat() / total).coerceIn(0f, 1f), "aduoer-uvr")
            }
            // 原子替换（带备份回滚）：旧目录先改名成 .bak，临时目录转正；失败则把旧目录恢复回来。
            val finalRoot = pkgDir(spec)
            val backupRoot = finalRoot + ".bak"
            PlatformFs.deleteRecursive(backupRoot)
            PlatformFs.mkdirs(finalRoot.substringBeforeLast('/', ""))
            val hadOld = PlatformFs.exists(finalRoot)
            if (hadOld && !PlatformFs.rename(finalRoot, backupRoot)) {
                PlatformFs.deleteRecursive(tmpRoot)
                return@withContext "写入失败：无法替换旧权重，请检查存储空间"
            }
            if (!PlatformFs.rename(tmpRoot, finalRoot)) {
                PlatformFs.deleteRecursive(tmpRoot)
                if (hadOld) PlatformFs.rename(backupRoot, finalRoot)
                return@withContext "写入失败，请检查存储空间"
            }
            PlatformFs.deleteRecursive(backupRoot)
            runCatching { DaijinIosNative.engine?.clearCompiledModels() }
            onProgress(1f, "aduoer-uvr")
            null
        }

    actual suspend fun importFile(spec: ModelSpec, file: PickedFile): String? =
        "iOS 版请直接在模型库下载官方 Core ML 权重（暂不支持手动导入）"

    actual fun remove(spec: ModelSpec) {
        if (spec.coreMl == null) return
        PlatformFs.deleteRecursive(pkgDir(spec))
        PlatformFs.deleteRecursive(pkgDir(spec) + ".tmp")
        PlatformFs.deleteRecursive(pkgDir(spec) + ".bak")
        runCatching { DaijinIosNative.engine?.clearCompiledModels() }
    }

    actual fun cancelDownload() {
        runCatching { DaijinIosNative.downloader?.cancel() }
    }

    /** 进度节流：60ms 内多次字节回调合并成一次 UI 更新。 */
    private class ProgressThrottle(private val sink: (bytes: Long, total: Long) -> Unit) {
        private var lastEmit = 0L
        private var pending = 0L

        fun report(bytes: Long) {
            pending = bytes
            val now = PlatformClock.elapsedRealtimeMs()
            if (now - lastEmit >= 60L) {
                lastEmit = now
                sink(pending, 0L)
            }
        }

        fun reset() {
            pending = 0L
        }
    }
}

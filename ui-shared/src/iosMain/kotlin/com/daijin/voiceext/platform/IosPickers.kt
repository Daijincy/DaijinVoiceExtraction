@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.daijin.voiceext.platform

import androidx.compose.runtime.Composable
import com.haooz.chedule.ui.utils.IosUiHost
import platform.Foundation.NSURL
import platform.Foundation.NSTemporaryDirectory
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeAudio
import platform.UniformTypeIdentifiers.UTTypeMovie
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT


/**
 * iOS 文件选择/导出（对应 Android 的 SAF）：
 *  - 导入音频 → `UIDocumentPickerViewController(forOpeningContentTypes=[audio, movie], asCopy=true)`，
 *    选中后在后台线程把文件拷进 `Caches/imported/<时间戳>/`（原样文件名），业务只认沙盒路径。
 *  - 导出分轨 → 后台拷到独立临时目录再 `forExportingURLs:` 让系统另存；结束后清理该目录。
 * delegate 是弱引用，必须由顶层字段强引用，否则 picker 弹出后回调丢失。
 */
private var audioPickerDelegate: Any? = null
private var exporterDelegate: Any? = null
private var pickerPresenting = false

private fun background(block: () -> Unit) {
    dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) { block() }
}

private fun onMain(block: () -> Unit) {
    dispatch_async(dispatch_get_main_queue()) { block() }
}

private fun copyInto(url: NSURL, subdir: String): PickedFile? {
    val scoped = url.startAccessingSecurityScopedResource()
    try {
        val srcPath = url.path ?: return null
        val name = url.lastPathComponent ?: "imported.wav"
        val destDir = PlatformPaths.cacheDir() + "/" + subdir + "/" + PlatformClock.nowMillis()
        PlatformFs.mkdirs(destDir)
        val destPath = destDir + "/" + name
        val copied = PlatformFs.copy(srcPath, destPath)
        if (!copied) return null
        return PickedFile(path = destPath, displayName = name, sizeBytes = PlatformFs.size(destPath))
    } finally {
        if (scoped) url.stopAccessingSecurityScopedResource()
    }
}

@Composable
actual fun rememberAudioPicker(onPicked: (PickedFile?) -> Unit): () -> Unit {
    return {
        if (pickerPresenting) {
            // 已弹出一个选择器时忽略重复触发（防止双击连弹两层）
        } else {
            val picker = UIDocumentPickerViewController(
                forOpeningContentTypes = listOf(UTTypeAudio, UTTypeMovie),
                asCopy = true,
            )
            val delegate = PickerDelegate(
                onPicked = { urls ->
                    audioPickerDelegate = null
                    pickerPresenting = false
                    val url = urls.firstOrNull()
                    if (url == null) {
                        onPicked(null)
                    } else {
                        background {
                            val file = runCatching { copyInto(url, "imported") }.getOrNull()
                            onMain { onPicked(file) }
                        }
                    }
                },
                onCancelled = {
                    audioPickerDelegate = null
                    pickerPresenting = false
                    onPicked(null)
                },
            )
            picker.delegate = delegate
            audioPickerDelegate = delegate
            val host = IosUiHost.topViewController()
            if (host == null) {
                audioPickerDelegate = null
                onPicked(null)
            } else {
                pickerPresenting = true
                host.presentViewController(picker, animated = true, completion = null)
            }
        }
    }
}

/** iOS 版不支持手动导入模型权重（UI 上已隐藏入口），保留实现以对齐契约。 */
@Composable
actual fun rememberModelImporter(onPicked: (PickedFile?) -> Unit): () -> Unit {
    return { onPicked(null) }
}

@Composable
actual fun rememberStemExporter(onDone: (Boolean) -> Unit): (String, String) -> Unit {
    return { sourcePath, suggestedName ->
        val safeName = suggestedName.ifBlank { "stem.wav" }
        val exportDir = NSTemporaryDirectory() + "export-" + PlatformClock.nowMillis()
        val tmpPath = exportDir + "/" + safeName
        PlatformFs.mkdirs(exportDir)
        if (pickerPresenting || !PlatformFs.copy(sourcePath, tmpPath)) {
            PlatformFs.deleteRecursive(exportDir)
            onDone(false)
        } else {
            val url = NSURL.fileURLWithPath(tmpPath)
            val picker = UIDocumentPickerViewController(forExportingURLs = listOf(url))
            val delegate = PickerDelegate(
                onPicked = {
                    exporterDelegate = null
                    pickerPresenting = false
                    background { PlatformFs.deleteRecursive(exportDir) }
                    onDone(true)
                },
                onCancelled = {
                    exporterDelegate = null
                    pickerPresenting = false
                    background { PlatformFs.deleteRecursive(exportDir) }
                    onDone(false)
                },
            )
            picker.delegate = delegate
            exporterDelegate = delegate
            val host = IosUiHost.topViewController()
            if (host == null) {
                exporterDelegate = null
                PlatformFs.deleteRecursive(exportDir)
                onDone(false)
            } else {
                pickerPresenting = true
                host.presentViewController(picker, animated = true, completion = null)
            }
        }
    }
}

private class PickerDelegate(
    private val onPicked: (List<NSURL>) -> Unit,
    private val onCancelled: () -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {

    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        onPicked(didPickDocumentsAtURLs.filterIsInstance<NSURL>())
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        onCancelled()
    }
}

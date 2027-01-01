package com.daijin.voiceext.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** iOS：WAV → M4A（AAC 256k）由 Swift 桥 `AVAssetExportSession` 完成。 */
actual object PlatformTranscode {
    actual suspend fun toM4A(sourcePath: String, destPath: String): Boolean = withContext(Dispatchers.Default) {
        val engine = DaijinIosNative.engine ?: return@withContext false
        runCatching { engine.transcodeToM4A(sourcePath, destPath) }.getOrDefault(false)
    }
}

/** iOS：「完成后自动导出到文件夹」，由 Swift 桥的文件夹选择器 + security-scoped bookmark 实现。 */
actual object PlatformAutoExport {
    actual fun isSupported(): Boolean = DaijinIosNative.autoExport != null
    actual fun pickFolder(): Boolean = runCatching { DaijinIosNative.autoExport?.pickFolder() == true }.getOrDefault(false)
    actual fun hasFolder(): Boolean = runCatching { DaijinIosNative.autoExport?.hasFolder() == true }.getOrDefault(false)
    actual fun folderName(): String = runCatching { DaijinIosNative.autoExport?.folderName() ?: "" }.getOrDefault("")
    actual fun clearFolder() { runCatching { DaijinIosNative.autoExport?.clearFolder() } }
    actual suspend fun exportFiles(paths: List<String>, names: List<String>): Boolean = withContext(Dispatchers.Default) {
        val bridge = DaijinIosNative.autoExport ?: return@withContext false
        runCatching { bridge.exportFiles(paths, names) }.getOrDefault(false)
    }
}

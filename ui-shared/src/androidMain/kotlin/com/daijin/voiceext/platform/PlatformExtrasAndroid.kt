package com.daijin.voiceext.platform

/** Android 暂不支持 M4A 转码（保留契约，iOS 已实现）。 */
actual object PlatformTranscode {
    actual suspend fun toM4A(sourcePath: String, destPath: String): Boolean = false
}

/** Android 暂不支持「完成后自动导出到文件夹」（iOS 已实现）。 */
actual object PlatformAutoExport {
    actual fun isSupported(): Boolean = false
    actual fun pickFolder(): Boolean = false
    actual fun hasFolder(): Boolean = false
    actual fun folderName(): String = ""
    actual fun clearFolder() {}
    actual suspend fun exportFiles(paths: List<String>, names: List<String>): Boolean = false
}

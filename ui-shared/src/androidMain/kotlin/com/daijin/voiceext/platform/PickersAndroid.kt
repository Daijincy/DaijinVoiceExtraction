package com.daijin.voiceext.platform

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 把 SAF 选中的 uri 拷进应用沙盒：之后所有业务只认普通文件路径，
 * 不再依赖临时授权（重启/清理后仍可读取）。
 */
private suspend fun copyUriToSandbox(context: Context, uri: Uri, dirPath: String): PickedFile =
    withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var displayName = "imported_${System.currentTimeMillis()}"
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
            }
        }
        val safeName = displayName.replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), "_").ifBlank { "imported" }
        // 每次导入独立子目录：同名文件不会相互覆盖（历史任务的音频路径继续有效）
        val dest = File(File(dirPath, System.currentTimeMillis().toString()).apply { mkdirs() }, safeName)
        resolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { out -> input.copyTo(out, 256 * 1024) }
        } ?: error("无法读取所选文件")
        PickedFile(path = dest.absolutePath, displayName = displayName, sizeBytes = dest.length())
    }

@Composable
actual fun rememberAudioPicker(onPicked: (PickedFile?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            onPicked(null)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val picked = runCatching {
                copyUriToSandbox(context, uri, PlatformPaths.cacheDir() + "/imported")
            }.getOrNull()
            onPicked(picked)
        }
    }
    return { launcher.launch(arrayOf("audio/*", "video/*")) }
}

@Composable
actual fun rememberModelImporter(onPicked: (PickedFile?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            onPicked(null)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val picked = runCatching {
                copyUriToSandbox(context, uri, PlatformPaths.cacheDir() + "/imported_models")
            }.getOrNull()
            onPicked(picked)
        }
    }
    return { launcher.launch(arrayOf("*/*")) }
}

@Composable
actual fun rememberStemExporter(onDone: (Boolean) -> Unit): (String, String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingSource by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/wav"),
    ) { uri ->
        val src = pendingSource
        pendingSource = null
        if (uri == null || src == null) {
            onDone(false)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        File(src).inputStream().use { input -> input.copyTo(out, 256 * 1024) }
                        out.flush()
                    } ?: error("无法写入目标文件")
                }
                true
            }.getOrDefault(false)
            onDone(ok)
        }
    }
    return { sourcePath, suggestedName ->
        pendingSource = sourcePath
        launcher.launch(suggestedName)
    }
}

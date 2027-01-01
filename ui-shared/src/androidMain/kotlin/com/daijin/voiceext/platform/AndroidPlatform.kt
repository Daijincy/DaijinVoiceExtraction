package com.daijin.voiceext.platform

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import java.io.File
import java.security.MessageDigest

// ── 设备与系统 ────────────────────────────────────────────────────────────

actual object PlatformInfo {
    actual fun appVersionName(): String = runCatching {
        val app = DaijinAndroid.app
        app.packageManager.getPackageInfo(app.packageName, 0).versionName
    }.getOrNull().orEmpty()

    actual fun openUrl(url: String) {
        runCatching {
            DaijinAndroid.app.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    actual fun copyToClipboard(text: String) {
        runCatching {
            val clipboard = DaijinAndroid.app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("daijin", text))
        }
    }

    actual fun deviceSummary(): String {
        val runtime = Runtime.getRuntime()
        return buildString {
            append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            append(" (API ").append(Build.VERSION.SDK_INT).append(')')
            append(" abi=").append(Build.SUPPORTED_ABIS.joinToString())
            append(" heapMax=").append(runtime.maxMemory() / 1_048_576).append("MB")
        }
    }

    actual fun openAppSettings() {
        runCatching {
            val app = DaijinAndroid.app
            val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", app.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(intent)
        }
    }
}

actual object PlatformClock {
    actual fun nowMillis(): Long = System.currentTimeMillis()
    actual fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
}

actual object PlatformPaths {
    actual fun filesDir(): String = DaijinAndroid.app.filesDir.absolutePath
    actual fun cacheDir(): String = DaijinAndroid.app.cacheDir.absolutePath
    actual fun tempDir(): String = DaijinAndroid.app.cacheDir.absolutePath
}

actual object PlatformFs {
    actual fun exists(path: String): Boolean = File(path).exists()

    actual fun size(path: String): Long {
        val f = File(path)
        return if (f.isDirectory) dirSize(f) else if (f.exists()) f.length() else 0L
    }

    actual fun mkdirs(path: String) {
        runCatching { File(path).mkdirs() }
    }

    actual fun readText(path: String): String? = runCatching {
        val f = File(path)
        if (f.exists()) f.readText() else null
    }.getOrNull()

    actual fun writeText(path: String, text: String): Boolean = runCatching {
        val f = File(path)
        f.parentFile?.mkdirs()
        f.writeText(text)
        true
    }.getOrDefault(false)

    actual fun writeBytes(path: String, bytes: ByteArray): Boolean = runCatching {
        val f = File(path)
        f.parentFile?.mkdirs()
        f.writeBytes(bytes)
        true
    }.getOrDefault(false)

    actual fun readFile(path: String): ByteArray? = runCatching {
        val f = File(path)
        if (f.exists()) f.readBytes() else null
    }.getOrNull()

    actual fun readHead(path: String, count: Int): ByteArray = runCatching {
        File(path).inputStream().use { input ->
            val buf = ByteArray(count)
            var off = 0
            while (off < count) {
                val n = input.read(buf, off, count - off)
                if (n < 0) break
                off += n
            }
            if (off == count) buf else buf.copyOf(off)
        }
    }.getOrDefault(ByteArray(0))

    actual fun delete(path: String): Boolean = runCatching { File(path).delete() }.getOrDefault(false)

    actual fun deleteRecursive(path: String) {
        runCatching { File(path).deleteRecursively() }
    }

    actual fun rename(from: String, to: String): Boolean = runCatching {
        val src = File(from)
        val dst = File(to)
        dst.parentFile?.mkdirs()
        if (dst.exists()) dst.delete()
        src.renameTo(dst)
    }.getOrDefault(false)

    actual fun list(path: String): List<String> {
        val f = File(path)
        return if (f.isDirectory) f.list()?.toList() ?: emptyList() else emptyList()
    }

    actual fun copy(from: String, to: String): Boolean = runCatching {
        val src = File(from)
        val dst = File(to)
        dst.parentFile?.mkdirs()
        src.inputStream().use { input -> dst.outputStream().use { out -> input.copyTo(out, 256 * 1024) } }
        true
    }.getOrDefault(false)

    private fun dirSize(dir: File): Long {
        var total = 0L
        dir.walkBottomUp().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }
}

actual fun sha256OfFile(path: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    File(path).inputStream().use { input ->
        val buf = ByteArray(256 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            digest.update(buf, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

actual fun cpuCount(): Int = Runtime.getRuntime().availableProcessors()

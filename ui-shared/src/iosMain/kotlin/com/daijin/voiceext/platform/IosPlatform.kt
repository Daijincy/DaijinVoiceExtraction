@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.daijin.voiceext.platform

import com.daijin.voiceext.core.util.Sha256
import com.haooz.chedule.data.platform.toByteArray
import com.haooz.chedule.data.platform.toNSData
import platform.Foundation.NSBundle
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSFileType
import platform.Foundation.NSFileTypeDirectory
import platform.Foundation.NSNumber
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.closeFile
import platform.Foundation.fileHandleForReadingAtPath
import platform.Foundation.readDataOfLength
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard
import platform.UIKit.UIDevice


// ── 设备与系统 ────────────────────────────────────────────────────────────

actual object PlatformInfo {
    actual fun appVersionName(): String =
        (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String)
            ?: "1.0.0"

    actual fun openUrl(url: String) {
        val nsUrl = NSURL.URLWithString(url) ?: return
        UIApplication.sharedApplication.openURL(
            nsUrl,
            options = emptyMap<Any?, Any>(),
            completionHandler = null,
        )
    }

    actual fun copyToClipboard(text: String) {
        UIPasteboard.generalPasteboard.string = text
    }

    actual fun deviceSummary(): String {
        val info = NSProcessInfo.processInfo
        val device = UIDevice.currentDevice
        return buildString {
            append(device.model).append(" / ").append(device.systemName)
            append(' ').append(device.systemVersion)
            append(" cores=").append(info.processorCount)
            append(" mem=").append(info.physicalMemory / 1048576UL).append("MB")
        }
    }

    actual fun openAppSettings() {
        runCatching {
            val url = NSURL.URLWithString(platform.UIKit.UIApplicationOpenSettingsURLString) ?: return
            UIApplication.sharedApplication.openURL(
                url,
                options = emptyMap<Any?, Any>(),
                completionHandler = null,
            )
        }
    }
}

actual object PlatformClock {
    actual fun nowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

    actual fun elapsedRealtimeMs(): Long =
        (NSProcessInfo.processInfo.systemUptime * 1000.0).toLong()
}

actual object PlatformPaths {
    actual fun filesDir(): String =
        (NSSearchPathForDirectoriesInDomains(
            NSDocumentDirectory, NSUserDomainMask, true,
        ).firstOrNull() as? String) ?: NSTemporaryDirectory()

    actual fun cacheDir(): String =
        (NSSearchPathForDirectoriesInDomains(
            NSCachesDirectory, NSUserDomainMask, true,
        ).firstOrNull() as? String) ?: NSTemporaryDirectory()

    actual fun tempDir(): String = NSTemporaryDirectory()
}

actual object PlatformFs {

    private val fm: NSFileManager get() = NSFileManager.defaultManager

    actual fun exists(path: String): Boolean = fm.fileExistsAtPath(path)

    actual fun size(path: String): Long = sizeInternal(path)

    private fun sizeInternal(path: String): Long {
        val attrs = fm.attributesOfItemAtPath(path, null) ?: return 0L
        val type = attrs[NSFileType] as? String
        if (type == NSFileTypeDirectory) {
            var total = 0L
            val names = fm.contentsOfDirectoryAtPath(path, null)?.filterIsInstance<String>() ?: return 0L
            names.forEach { total += sizeInternal("$path/$it") }
            return total
        }
        return (attrs[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
    }

    actual fun mkdirs(path: String) {
        fm.createDirectoryAtPath(
            path,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
    }

    actual fun readText(path: String): String? =
        fm.contentsAtPath(path)?.toByteArray()?.decodeToString()

    actual fun writeText(path: String, text: String): Boolean =
        writeBytes(path, text.encodeToByteArray())

    actual fun writeBytes(path: String, bytes: ByteArray): Boolean {
        val parent = path.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) mkdirs(parent)
        return runCatching { bytes.toNSData().writeToFile(path, atomically = true) }.getOrDefault(false)
    }

    actual fun readFile(path: String): ByteArray? =
        fm.contentsAtPath(path)?.toByteArray()

    actual fun readHead(path: String, count: Int): ByteArray {
        val handle = NSFileHandle.fileHandleForReadingAtPath(path) ?: return ByteArray(0)
        return try {
            val data: NSData = handle.readDataOfLength(count.toULong())
            data.toByteArray()
        } catch (e: Throwable) {
            ByteArray(0)
        } finally {
            runCatching { handle.closeFile() }
        }
    }

    actual fun delete(path: String): Boolean = fm.removeItemAtPath(path, null)

    actual fun deleteRecursive(path: String) {
        runCatching { fm.removeItemAtPath(path, null) }
    }

    actual fun rename(from: String, to: String): Boolean {
        runCatching { if (exists(to)) fm.removeItemAtPath(to, null) }
        val parent = to.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) mkdirs(parent)
        return fm.moveItemAtPath(from, to, null)
    }

    actual fun list(path: String): List<String> =
        fm.contentsOfDirectoryAtPath(path, null)?.filterIsInstance<String>() ?: emptyList()

    actual fun copy(from: String, to: String): Boolean {
        runCatching { if (exists(to)) fm.removeItemAtPath(to, null) }
        val parent = to.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) mkdirs(parent)
        return fm.copyItemAtPath(from, to, null)
    }
}

actual fun sha256OfFile(path: String): String {
    val handle = NSFileHandle.fileHandleForReadingAtPath(path) ?: return ""
    val sha = Sha256()
    try {
        val chunkSize = 256 * 1024
        while (true) {
            val data: NSData = handle.readDataOfLength(chunkSize.toULong())
            val bytes = data.toByteArray()
            if (bytes.isEmpty()) break
            sha.update(bytes)
            if (bytes.size < chunkSize) break
        }
    } catch (e: Throwable) {
        return ""
    } finally {
        runCatching { handle.closeFile() }
    }
    return Sha256.hex(sha.digest())
}

actual fun cpuCount(): Int = NSProcessInfo.processInfo.processorCount.toInt()

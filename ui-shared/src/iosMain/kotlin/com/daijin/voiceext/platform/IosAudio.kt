@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.daijin.voiceext.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioPlayerDelegateProtocol
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.addObserverForName
import platform.Foundation.removeObserver
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.darwin.NSObject

actual object PlatformAudio {
    /** 波形峰值：Swift 桥按 bucket 抽取绝对值峰值（CSV 字符串）；桥未注册时返回空表。 */
    actual suspend fun waveformPeaks(path: String, buckets: Int): List<Float> =
        withContext(Dispatchers.Default) {
            val engine = DaijinIosNative.engine ?: return@withContext emptyList()
            val csv = runCatching { engine.waveformPeaks(path, buckets.coerceIn(16, 600)) }.getOrDefault("")
            if (csv.isEmpty()) emptyList() else csv.split(',').mapNotNull { it.trim().toFloatOrNull() }
        }

    /** 时长由 Swift 桥（AVAudioFile / AVAudioPlayer）读取；桥未注册时返回 0。 */
    actual suspend fun durationSec(path: String): Float = withContext(Dispatchers.Default) {
        val engine = DaijinIosNative.engine ?: return@withContext 0f
        runCatching { engine.audioDuration(path).toFloat() }.getOrDefault(0f)
    }

    /** iOS 版音频解码在 Swift 桥（AVAudioFile → PCM）里完成，不经过这条通用通道。 */
    actual suspend fun decode(path: String): DecodedAudio =
        error("iOS 版由 Core ML 推理桥内部解码，不经过 PlatformAudio.decode")
}

/** 播放器：AVAudioPlayer 包装（试听选段 / 分轨回放）；支持暂停后继续、位置/时长查询、进后台自动暂停。 */
actual class PlatformPlayer actual constructor() {

    private var player: AVAudioPlayer? = null
    private var bgToken: Any? = null

    actual var onCompletion: (() -> Unit)? = null

    private val delegate = PlayerDelegate { onCompletion?.invoke() }

    actual fun load(path: String): Boolean = runCatching {
        player?.stop()
        val url = NSURL.fileURLWithPath(path)
        val p = AVAudioPlayer(contentsOfURL = url, error = null)
        p.delegate = delegate
        p.prepareToPlay()
        player = p
        true
    }.getOrDefault(false)

    actual fun play() {
        runCatching {
            if (bgToken == null) observeBackground()
            player?.play()
        }
    }

    private fun observeBackground() {
        runCatching {
            bgToken = NSNotificationCenter.defaultCenter.addObserverForName(
                name = UIApplicationDidEnterBackgroundNotification,
                `object` = null,
                queue = NSOperationQueue.mainQueue,
            ) {
                runCatching { if (player?.playing == true) player?.pause() }
            }
        }
    }

    actual fun pause() {
        runCatching { player?.pause() }
    }

    actual fun stop() {
        runCatching {
            player?.stop()
            player = null
        }
    }

    actual fun release() {
        stop()
        runCatching {
            bgToken?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
            bgToken = null
        }
    }

    actual fun seekTo(ms: Int) {
        runCatching { player?.currentTime = (ms.coerceAtLeast(0)) / 1000.0 }
    }

    actual fun currentPositionMs(): Int {
        val p = player ?: return 0
        return runCatching { (p.currentTime * 1000.0).toInt() }.getOrDefault(0)
    }

    actual fun durationMs(): Int {
        val p = player ?: return 0
        return runCatching { (p.duration * 1000.0).toInt() }.getOrDefault(0)
    }

    actual fun setVolume(volume: Float) {
        runCatching { player?.volume = volume.coerceIn(0f, 1f) }
    }
}

private class PlayerDelegate(private val onFinish: () -> Unit) : NSObject(), AVAudioPlayerDelegateProtocol {
    override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) {
        onFinish()
    }
}

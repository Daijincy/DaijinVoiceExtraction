@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.daijin.voiceext.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioPlayerDelegateProtocol
import platform.Foundation.NSURL
import platform.darwin.NSObject

actual object PlatformAudio {
    /** 时长由 Swift 桥（AVAudioFile / AVURLAsset）读取；桥未注册时返回 0。 */
    actual suspend fun durationSec(path: String): Float = withContext(Dispatchers.Default) {
        val engine = DaijinIosNative.engine ?: return@withContext 0f
        runCatching { engine.audioDuration(path).toFloat() }.getOrDefault(0f)
    }

    /** iOS 版音频解码在 Swift 桥（AVAudioFile → PCM）里完成，不经过这条通用通道。 */
    actual suspend fun decode(path: String): DecodedAudio =
        error("iOS 版由 Core ML 推理桥内部解码，不经过 PlatformAudio.decode")
}

/** 极简播放器：AVAudioPlayer 包装（试听选段 / 分轨回放）。 */
actual class PlatformPlayer actual constructor() {

    private var player: AVAudioPlayer? = null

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
        runCatching { player?.play() }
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
    }

    actual fun seekTo(ms: Int) {
        runCatching { player?.currentTime = (ms.coerceAtLeast(0)) / 1000.0 }
    }
}

private class PlayerDelegate(private val onFinish: () -> Unit) : NSObject(), AVAudioPlayerDelegateProtocol {
    override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) {
        onFinish()
    }
}

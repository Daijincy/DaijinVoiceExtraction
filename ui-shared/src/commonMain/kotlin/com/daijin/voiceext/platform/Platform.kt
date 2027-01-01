package com.daijin.voiceext.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.daijin.voiceext.core.audio.PcmClip
import com.daijin.voiceext.core.engine.EngineConfig
import com.daijin.voiceext.core.engine.SeparationEngine
import com.daijin.voiceext.core.model.ModelSpec
import com.haooz.softglass.backdrop.GlassBackdrop

/**
 * 跨平台层（commonMain 声明，androidMain / iosMain 各自实现）。
 *
 * 约定：路径一律用字符串（Android 侧可能是 content:// uri 或文件路径，iOS 侧是沙盒内文件路径）。
 */

/** 用户选中的文件（已拷入应用沙盒，可直接握手路径）。 */
data class PickedFile(
    val path: String,
    val displayName: String,
    val sizeBytes: Long,
)

/** HTTP 探测结果（下载前的源体检）。 */
class HttpProbe(
    val ok: Boolean,
    val status: Int = 0,
    val contentType: String = "",
    val contentLength: Long = 0L,
    val acceptsRanges: Boolean = false,
    val error: String? = null,
)

// ── 设备与系统 ────────────────────────────────────────────────────────────

expect object PlatformInfo {
    fun appVersionName(): String
    fun openUrl(url: String)
    fun copyToClipboard(text: String)
    /** 崩溃日志里的设备摘要（机型 / 系统 / 内存）。 */
    fun deviceSummary(): String
    /** 打开本应用的系统设置页（通知/存储/权限）。 */
    fun openAppSettings()
}

expect object PlatformClock {
    fun nowMillis(): Long
    /** 单调时钟（毫秒），用于 ETA 计算。 */
    fun elapsedRealtimeMs(): Long
}

expect object PlatformPaths {
    fun filesDir(): String
    fun cacheDir(): String
    fun tempDir(): String
}

/** 文件系统最小封装（java.io / NSFileManager）。 */
expect object PlatformFs {
    fun exists(path: String): Boolean
    fun size(path: String): Long
    fun mkdirs(path: String)
    fun readText(path: String): String?
    fun writeText(path: String, text: String): Boolean
    fun writeBytes(path: String, bytes: ByteArray): Boolean
    fun readFile(path: String): ByteArray?
    fun readHead(path: String, count: Int): ByteArray
    fun delete(path: String): Boolean
    fun deleteRecursive(path: String)
    fun rename(from: String, to: String): Boolean
    /** 目录下的直接子项名称（不存在返回空表）。 */
    fun list(path: String): List<String>
    fun copy(from: String, to: String): Boolean
}

expect fun sha256OfFile(path: String): String

expect fun cpuCount(): Int

/** 系统是否开启「减弱动态效果 / 移除动画」。 */
expect fun isReduceMotionEnabled(): Boolean

// ── 触感反馈（统一受设置开关控制，见 AppHaptics）────────────────────────────

enum class HapticKind { LIGHT, MEDIUM, RIGID, SOFT }

enum class HapticNotify { SUCCESS, WARNING, ERROR }

expect object PlatformHaptics {
    fun impact(kind: HapticKind)
    fun notify(kind: HapticNotify)
    fun selection()
}

// ── 模型权重布局 / 下载 / 导入 ────────────────────────────────────────────

/**
 * 权重在磁盘上的形态各平台不同：
 *  - Android：单个 `<id>.onnx`（ONNX Runtime）
 *  - iOS：`<id>/<Package>.mlpackage` 目录（Core ML，原生推理）
 */
expect object ModelFiles {
    fun pathOf(spec: ModelSpec): String
    fun isInstalled(spec: ModelSpec): Boolean
    /** 本地权重完整性检查；返回 null 表示正常（或不存在）。 */
    fun checkLocal(spec: ModelSpec): String?
    fun sizeMb(spec: ModelSpec): Int
    /** 下载并校验权重；返回 null 表示成功，否则为可展示错误。回调 (进度, 源名)。 */
    suspend fun download(spec: ModelSpec, onProgress: (Float, String) -> Unit): String?
    /** 导入用户自备权重（已拷入沙盒的文件）；返回 null 表示成功。 */
    suspend fun importFile(spec: ModelSpec, file: PickedFile): String?
    fun remove(spec: ModelSpec)
    /** 取消正在进行的权重下载（Android 协程取消 + 连接断开；iOS 取消 URLSession 任务）。 */
    fun cancelDownload()
}

// ── 音频 ────────────────────────────────────────────────────────────────

data class DecodedAudio(
    val clip: PcmClip,
    val durationSec: Float,
)

expect object PlatformAudio {
    /** 读取时长（秒）；失败返回 0。 */
    suspend fun durationSec(path: String): Float
    /** 解码为交错 float PCM（Android 用 MediaCodec；iOS 引擎自带解码，不走这里）。 */
    suspend fun decode(path: String): DecodedAudio
    /** 波形峰值（0..1，按 bucket 取绝对值峰值）；不支持的平台返回空表（UI 不画波形）。 */
    suspend fun waveformPeaks(path: String, buckets: Int): List<Float>
}

/** 极简播放器（MediaPlayer / AVAudioPlayer）。 */
expect class PlatformPlayer() {
    fun load(path: String): Boolean
    fun play()
    fun pause()
    fun stop()
    fun release()
    fun seekTo(ms: Int)
    /** 当前播放位置（毫秒）；未加载返回 0。 */
    fun currentPositionMs(): Int
    /** 媒体总时长（毫秒）；未知返回 0。 */
    fun durationMs(): Int
    /** 音量 0..1（混音台 / A/B 试听用）。 */
    fun setVolume(volume: Float)
    var onCompletion: (() -> Unit)?
}

// ── 崩溃日志 ─────────────────────────────────────────────────────────────

expect object CrashGuard {
    fun install()
    fun lastCrash(): String?
    fun clear()
}

// ── 引擎 ────────────────────────────────────────────────────────────────

expect fun createSeparationEngine(
    model: ModelSpec,
    modelFile: String,
    config: EngineConfig,
): SeparationEngine

class ModelProbeResult(
    val ok: Boolean,
    val message: String,
    val inputShape: String = "",
    val outputShape: String = "",
    val elapsedMs: Long = 0L,
)

/** 模型单独检验里的「真加载 + 一次 dummy 推理」（Android: ORT；iOS: Core ML）。 */
expect suspend fun runModelProbe(model: ModelSpec, modelFile: String): ModelProbeResult

// ── Compose 文档选择 / 导出（SAF / UIDocumentPicker）─────────────────────────

/** 导入音频或视频；返回 null 表示用户取消。 */
@Composable
expect fun rememberAudioPicker(onPicked: (PickedFile?) -> Unit): () -> Unit

/** 导入模型权重文件；返回 null 表示用户取消。 */
@Composable
expect fun rememberModelImporter(onPicked: (PickedFile?) -> Unit): () -> Unit

/** 导出分轨：返回 (源文件路径, 建议文件名) -> Unit 的触发函数。 */
@Composable
expect fun rememberStemExporter(onDone: (Boolean) -> Unit): (String, String) -> Unit

// ── 底部导航栏（Android: 自绘液态玻璃底栏；iOS: 原生 UITabBar）───────────────

/**
 * 底栏一项：文案 + Android 侧图标 + iOS 侧 SF Symbol 名。
 * 两端各用本平台最合适的呈现：Android 保持原版液态玻璃自绘底栏不动，
 * iOS 交给系统 UITabBar（原生玻璃材质、原生点击反馈、VoiceOver 原生可达）。
 */
data class BottomTabItem(
    val label: String,
    val icon: ImageVector,
    val symbol: String,
)

/**
 * 底栏。[modifier] 只负责外层对齐（`align(BottomCenter)`），
 * 具体尺寸/安全区由各平台 actual 自行处理。
 */
@Composable
expect fun PlatformBottomBar(
    tabs: List<BottomTabItem>,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onTabReselected: () -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier,
)

// ── 后台保活 / 进度外显（Android：前台服务 + 悬浮窗进度球；iOS：实时活动 + 灵动岛 + 后台音频） ──────

/**
 * 分离任务运行期间的后台保活与系统级进度展示：
 *  - Android：`DaijinKeepAliveService`（前台服务，通知带进度条与「取消」按钮），可选悬浮窗进度球（需 SYSTEM_ALERT_WINDOW）。
 *  - iOS：ActivityKit 实时活动（锁屏 + 灵动岛）经 `DaijinKeepAliveBridge.swift`，并可选后台音频保活。
 * 所有方法在主线程调用、失败静默（runCatching），不阻塞业务。
 */
expect object PlatformKeepAlive {
    /** 平台是否具备该能力（两端均为 true；桌面/测试环境返回 false）。 */
    fun isSupported(): Boolean
    /** 是否需要用户额外授权（Android 悬浮窗权限）。 */
    fun requiresFloatingPermission(): Boolean
    fun hasFloatingPermission(): Boolean
    /** 跳转系统授权页（Android：悬浮窗设置；iOS：打开本应用设置页）。 */
    fun requestFloatingPermission()
    /** 配置能力偏好：floating = 悬浮窗进度球（Android），liveActivity = 灵动岛/实时活动（iOS），keepAudio = 后台音频保活（iOS）。 */
    fun configure(floating: Boolean, liveActivity: Boolean, keepAudio: Boolean)
    /** 任务开始：拉起前台服务 / 启动实时活动。 */
    fun start(title: String, detail: String)
    /** 更新进度（0..1）、阶段文案与预计剩余秒（<0 表示未知）。 */
    fun update(progress: Float, stage: String, etaSec: Float)
    /** 任务结束（done=true 完成，false 取消/失败）。 */
    fun stop(done: Boolean, message: String)
}

/** 系统侧（通知「取消」按钮 / 灵动岛取消按钮 / 悬浮窗）请求取消当前任务的回调；由 MainViewModel 注册。 */
object KeepAliveHooks {
    var onCancel: (() -> Unit)? = null
}

// ── 导出增强（仅 iOS 全量实现，Android 为安全桩）────────────────────────────────

/** 分轨转码（WAV → M4A/AAC）。Android 暂未实现，返回 false。 */
expect object PlatformTranscode {
    suspend fun toM4A(sourcePath: String, destPath: String): Boolean
}

/**
 * 「完成后自动导出到文件夹」：
 *  - iOS：用户用系统文件夹选择器选一次目录，保存 security-scoped bookmark，之后任务完成自动把分轨拷进去。
 *  - Android：暂未实现（isSupported=false）。
 */
expect object PlatformAutoExport {
    fun isSupported(): Boolean
    /** 弹出系统文件夹选择器；返回是否选择成功。 */
    fun pickFolder(): Boolean
    fun hasFolder(): Boolean
    fun folderName(): String
    fun clearFolder()
    /** 把若干源文件按给定文件名拷入已选目录（失败/无权限返回 false）。 */
    suspend fun exportFiles(paths: List<String>, names: List<String>): Boolean
}

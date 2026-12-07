package com.daijin.voiceext.core.model

/** 模型档位标签：推荐 / 高质量 / 多轨 */
enum class ModelTier(val label: String) {
    RECOMMENDED("推荐"),
    HIGH_QUALITY("高质量"),
    MULTI_STEM("多轨"),
}

/** 推理域：频域复数张量（需外部 STFT）或波形域（模型内含 STFT） */
enum class ModelDomain { FREQUENCY_DOMAIN, WAVEFORM }

/**
 * 内置分离模型规格。性能数字为中端设备估算，仅作界面提示；
 * 真实峰值内存与 RTF 以真机实测为准。
 */
data class ModelSpec(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val tier: ModelTier,
    val domain: ModelDomain,
    /** 分块长度（秒） */
    val segmentSec: Float,
    /** 重叠率 0~1 */
    val overlap: Float,
    /** 估算峰值内存（MB） */
    val peakMemoryMb: Int,
    /** 估算实时率（人读字符串） */
    val estRtf: String,
    /** 可输出分轨 */
    val stems: List<String>,
    val description: String,
    /** 自有仓库镜像直链（首选）；null 表示暂无镜像 */
    val mirrorUrl: String? = null,
    /** 上游官方直链（镜像失效时回退） */
    val upstreamUrl: String? = null,
    /** 官方权重 SHA256（下载后校验）；null 表示不校验 */
    val sha256: String? = null,
    /** 下载体积提示 */
    val downloadSizeMb: Int = 0,
) {
    val downloadable: Boolean get() = mirrorUrl != null || upstreamUrl != null
}

object CatalogModels {

    /** 权重源仓库（模型页展示，下载失效时用户可去这里手动下载） */
    const val WEIGHTS_REPO = "https://github.com/Daijincy/DaijinVoiceExtraction"
    const val WEIGHTS_RELEASE = "$WEIGHTS_REPO/releases/tag/models-v1"

    private const val MIRROR_BASE =
        "$WEIGHTS_REPO/releases/download/models-v1"

    val all: List<ModelSpec> = listOf(
        ModelSpec(
            id = "mdx_inst_hq3",
            displayName = "UVR-MDX-NET Inst HQ 3",
            subtitle = "频域复数 · 人声主力档",
            tier = ModelTier.RECOMMENDED,
            domain = ModelDomain.FREQUENCY_DOMAIN,
            segmentSec = 5.95f,
            overlap = 0.28f,
            peakMemoryMb = 480,
            estRtf = "0.7 ~ 1.5",
            stems = listOf("人声", "伴奏"),
            description = "干净度与稳定性最均衡，社区适配最多，中低配设备优先选它。",
            mirrorUrl = "$MIRROR_BASE/UVR-MDX-NET-Inst_HQ_3.onnx",
            upstreamUrl = "https://github.com/TRvlvr/model_repo/releases/download/all_public_uvr_models/UVR-MDX-NET-Inst_HQ_3.onnx",
            sha256 = "317554b07fe1ea5279a77f2b1520a41ea4b93432560c4ffd08792c30fddf9adc",
            downloadSizeMb = 64,
        ),
        ModelSpec(
            id = "mini_bs_roformer_4s",
            displayName = "Mini-BS-RoFormer 4s",
            subtitle = "波形 · Attention 高质量档",
            tier = ModelTier.HIGH_QUALITY,
            domain = ModelDomain.WAVEFORM,
            segmentSec = 4f,
            overlap = 0.5f,
            peakMemoryMb = 1100,
            estRtf = "2 ~ 4",
            stems = listOf("人声", "伴奏"),
            description = "人声上限更高，但 Attention 计算更慢，建议插电使用。可下载转换版 ONNX，或自行转换后导入。",
            mirrorUrl = "$MIRROR_BASE/bs_roformer_vocals_4s.onnx",
            sha256 = "751cdc686c1bef5ae96de0cf9e4fa48bbb631d7ac65953f839f3ff70e7d13314",
            downloadSizeMb = 650,
        ),
        ModelSpec(
            id = "htdemucs_6s",
            displayName = "htdemucs-6s",
            subtitle = "波形 · 多轨分离",
            tier = ModelTier.MULTI_STEM,
            domain = ModelDomain.WAVEFORM,
            segmentSec = 7.8f,
            overlap = 0.25f,
            peakMemoryMb = 1500,
            estRtf = "2.5 ~ 5",
            stems = listOf("人声", "鼓", "贝斯", "其他"),
            description = "一次出多轨（鼓/贝斯/其他），内存占用最高。可下载转换版 ONNX，或自行转换后导入。",
            mirrorUrl = "$MIRROR_BASE/htdemucs_6s.onnx",
            sha256 = "a7ff86370db55712dbae53eee161ac8214bd89751b6b6ba39666f130458bd405",
            downloadSizeMb = 250,
        ),
    )

    fun byId(id: String): ModelSpec? = all.firstOrNull { it.id == id }
}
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
 * 内置分离模型规格。
 *
 * 性能数字面向天玑 700 / 8GB 运存估算，仅作界面提示；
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
    /** 官方 ONNX 直链；null 表示需用户导入自行转换的 ONNX 权重 */
    val downloadUrl: String? = null,
    /** 下载体积提示 */
    val downloadSizeMb: Int = 0,
)

object CatalogModels {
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
            description = "干净度与稳定性最均衡，社区适配最多，低配设备优先选它。",
            downloadUrl = "https://github.com/TRvlvr/model_repo/releases/download/all_public_uvr_models/UVR-MDX-NET-Inst_HQ_3.onnx",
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
            peakMemoryMb = 680,
            estRtf = "2 ~ 4",
            stems = listOf("人声", "伴奏"),
            description = "人声上限更高，但 Attention 计算更慢。官方仅发布 ckpt，需转换 ONNX 后导入（仓库 tools/ 有脚本）。",
        ),
        ModelSpec(
            id = "htdemucs_6s",
            displayName = "htdemucs-6s",
            subtitle = "波形 · 多轨分离",
            tier = ModelTier.MULTI_STEM,
            domain = ModelDomain.WAVEFORM,
            segmentSec = 7.8f,
            overlap = 0.25f,
            peakMemoryMb = 1200,
            estRtf = "2.5 ~ 5",
            stems = listOf("人声", "鼓", "贝斯", "其他"),
            description = "一次出多轨（鼓/贝斯/其他）。官方仅发布 ckpt，需转换 ONNX 后导入；内存占用最高。",
        ),
    )

    fun byId(id: String): ModelSpec? = all.firstOrNull { it.id == id }
}

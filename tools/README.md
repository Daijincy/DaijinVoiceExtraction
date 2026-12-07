# 模型权重说明

## 权重源仓库（下载失效兜底）

所有 App 内可下载的权重都镜像在本仓库 Release：
**https://github.com/Daijincy/DaijinVoiceExtraction/releases/tag/models-v1**

App 下载顺序：ghproxy.net → gh-proxy.com → 本仓库直连 → 上游直连。
全部失败时，到上面页面手动下载 `.onnx`，再用 App「模型库 → 导入」加载。

## UVR-MDX-NET Inst HQ 3（推荐）

- 官方权重镜像：`UVR-MDX-NET-Inst_HQ_3.onnx`（64 MB）
- SHA256：`317554b07fe1ea5279a77f2b1520a41ea4b93432560c4ffd08792c30fddf9adc`
- 输入/输出 `[1,4,3072,256]`（L.re / L.im / R.re / R.im），
  STFT n_fft=6144 / hop=1024，输出为伴奏频谱，人声 = 混音 − 伴奏。

## htdemucs-6s / Mini-BS-RoFormer 4s

Release 中的 `htdemucs_6s.onnx`、`bs_roformer_vocals_4s.onnx` 为
从官方 ckpt 转换的 ONNX（固定块长，与 App 内 ModelSpec.segmentSec 一致）：

- htdemucs-6s：输入 `[1,2,343980]`（7.8s@44.1k），输出 `[1,6,2,343980]`，
  源序 [drums, bass, other, vocals, guitar, piano]，App 把 guitar/piano 并入 other。
- BS-RoFormer：输入 `[1,2,176400]`（4s@44.1k），输出人声 `[1,2,176400]`，
  伴奏 = 混音 − 人声。

自行转换：`python tools/export_htdemucs6s.py`（依赖 torch/demucs）；
RoFormer 用 ZFTurbo/Music-Source-Separation-Training 加载
`model_bs_roformer_ep_317_sdr_12.9755.ckpt` + 同名 config 导出。

## 单独检验

App「模型库 → 已就绪模型 → 检验」会做：
SHA256 计算 → ONNX session 加载 → 一次 dummy 推理 → 报告输入/输出形状与耗时。
导入第三方权重后建议先检验再跑任务。

## 内存提示（8GB 运存中端机）

| 模型 | 权重 | 推理峰值估算 |
| --- | --- | --- |
| MDX Inst HQ 3 | 64 MB | ≈ 500 MB |
| RoFormer 4s | ~610 MB | ≈ 700 MB+ |
| htdemucs-6s | ~130 MB | ≈ 1.2 GB+ |

v0.3 起累加器走磁盘 mmap（off-heap），堆峰值与歌曲长度基本解耦；
后两者仍建议插电、清后台使用。
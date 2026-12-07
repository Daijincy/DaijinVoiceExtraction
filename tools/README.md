# 模型权重说明

## UVR-MDX-NET Inst HQ 3（推荐，App 内直接下载）

- 官方 ONNX：TRvlvr/model_repo release `all_public_uvr_models`
- App 内「模型库 → 下载」即可，无需手动操作。
- 输入/输出 `[1,4,3072,256]`（L.re / L.im / R.re / R.im），
  STFT n_fft=6144 / hop=1024，输出为伴奏频谱，人声 = 混音 − 伴奏。

## Mini-BS-RoFormer 4s / htdemucs-6s（需自行转换 ONNX 后导入）

官方只发布 PyTorch ckpt，没有现成 ONNX：

1. **htdemucs-6s**：运行 `python tools/export_htdemucs6s.py`
   （依赖 `torch`、`demucs`），得到 `htdemucs_6s.onnx`。
2. **BS-RoFormer**：用 ZFTurbo/Music-Source-Separation-Training 仓库
   加载 `model_bs_roformer_ep_317_sdr_12.9755.ckpt` + 对应 config，
   `torch.onnx.export` 包装为输入 `[1,2,176400]`（4s@44.1k）、
   输出人声 `[1,2,176400]` 的图。导出时固定 chunk 长度，
   与 App 内 `ModelSpec.segmentSec` 保持一致。

转换完成后：**模型库 → 对应模型 → 导入 ONNX**，选择文件即可。

## 内存提示（天玑 700 / 8GB）

| 模型 | 权重 | 推理峰值估算 |
| --- | --- | --- |
| MDX Inst HQ 3 | 64 MB | ≈ 500 MB |
| RoFormer 4s | ~600 MB | ≈ 700 MB+ |
| htdemucs-6s | ~1.2 GB(ONNX 后视导出) | ≈ 1.2 GB+ |

后两者建议插电、清后台使用；App 已开 largeHeap。
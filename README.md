# DaijinVoiceExtraction

本地离线的安卓人声分离工具。不上传音频，模型在本机推理；面向 **天玑 700 / 8GB 运存** 这类中端设备做了内存与速度取舍。

> 状态：**v0.2.0 — 真实 ONNX 推理引擎已接入**。MDX Inst HQ 3 可在 App 内一键下载官方权重并真实分离；RoFormer / htdemucs 需按 `tools/` 转换 ONNX 后导入。DSP（FFT / STFT / 重采样 / 重叠相加）有单元测试把关，CI 先跑测试再出包。

## 内置模型

| 模型 | 档位 | 域 | 分轨 | 权重获取 | 估算峰值内存 | 估算 RTF |
|---|---|---|---|---|---|---|
| UVR-MDX-NET Inst HQ 3 | 推荐（人声主力） | 频域复数 | 人声 / 伴奏 | App 内下载（64 MB 官方 ONNX） | ≈500 MB | 0.7 ~ 1.5 |
| Mini-BS-RoFormer 4s | 高质量 | 波形 | 人声 / 伴奏 | 转换 ONNX 后导入（见 tools/） | ≈700 MB | 2 ~ 4 |
| htdemucs-6s | 多轨 | 波形 | 人声 / 鼓 / 贝斯 / 其他 | 转换 ONNX 后导入（见 tools/） | ≈1200 MB | 2.5 ~ 5 |

> 内存与 RTF 为天玑 700 估算值，最终以真机实测为准。

## 功能（v0.2.0）

- 选音频（SAF，持久化读权限）→ 选模型 → 分块推理 → 分轨试听（MediaPlayer）→ 导出 WAV（SAF）
- MDX 频域管线：MediaCodec 解码 → sinc 重采样 44.1k → STFT(6144/1024) → 256 帧分块 ONNX 推理 → 频谱重叠融合 → iSTFT → 人声 = 混音 − 伴奏
- 波形管线：分块 + Hann 窗重叠相加；htdemucs-6s 六源自动归并（guitar/piano → other）
- ONNX Runtime Mobile：XNNPACK EP 优先、CPU 回退，intra-op 线程可调（2/3/4）
- 模型库：HQ3 在线下载（进度条）、其余 SAF 导入、移除；设置持久化（主题/触感/线程/重叠）
- 任务取消（分块边界生效）、失败原因展示、缓存清理
- UI 对标 NexioSchedule：悬浮胶囊底栏（选中滑块展开动效）、大标题文档页、分组白卡表单、✕/✓ 弹窗、渐变主操作卡、Crossfade 页面切换

## 技术栈

- Kotlin + Jetpack Compose（Material3），单模块，minSdk 26 / targetSdk 35
- ONNX Runtime Android 1.19.2
- 纯 Kotlin DSP：radix-2/3 FFT（支持 6144 点）、weighted-OLA STFT、相位预计算 sinc 重采样

## 目录结构

```
app/src/main/java/com/daijin/voiceext/
├─ core/
│  ├─ dsp/       Fft / Stft / Resampler（纯 Kotlin，可单测）
│  ├─ audio/     MediaCodec 解码 / OverlapAdder / WavWriter
│  ├─ engine/    MdxEngine（频域）/ WaveformEngine（波形）/ Ort / 工厂
│  ├─ model/     ModelSpec / SeparationJob / StemResult
│  ├─ theme/ haptic/ ui/   主题、触感门控、通用控件、胶囊底栏
├─ data/         JobRepository / ModelStore（下载/导入）/ SettingsStore
└─ ui/           MainShell + 三 Tab + 任务流三页
app/src/test/    DSP 与管线单元测试（CI 必跑）
tools/           htdemucs-6s ONNX 导出脚本与权重说明
```

## 本地构建与测试

要求：JDK 17、Android SDK 35、Gradle 8.9。

```bash
gradle :app:testDebugUnitTest   # DSP 单测
gradle :app:assembleDebug       # 产物 app/build/outputs/apk/debug/
```

## 持续集成

push / PR / 手动触发：JDK 17 → Android SDK → Gradle 8.9 → **单元测试** → `assembleDebug`；APK 与测试报告均作为构件上传。

## 已知边界

- MDX 张量通道序 / compensate 按 UVR 导出约定实现，真机听感异常时优先核对该两项（代码内有标注）。
- 推理为前台协程，退到后台过久可能被系统冻结；前台服务在路线图中。
- 导出仅 WAV；FLAC/M4A、任务持久化（Room）、平板双栏在路线图中。

## 路线图

- [x] 真实 ONNX 推理（MDX 频域 + 波形通用引擎）
- [x] sinc 重采样 / FFT / STFT / 重叠相加 + 单元测试进 CI
- [x] 模型下载 / 导入 / 移除，设置持久化
- [x] 分轨试听与 SAF 导出、任务取消、缓存清理
- [x] UI 重构（胶囊底栏 / 大标题 / 分组卡 / 动效）
- [ ] 前台服务 + 通知进度、断点续传下载 + SHA256 校验
- [ ] Room 任务持久化、FLAC / M4A 导出
- [ ] 真机（天玑 700）RTF / 内存实测与降档策略

## 许可与免责

- 应用代码的分发条款以仓库 `LICENSE` 为准。
- 各分离模型权重的许可互不相同（部分为非商用或署名要求），**上架 / 分发前必须逐个核查权重授权**。
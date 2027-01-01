<div align="center">

<img src="docs/logo.png" width="128" alt="Daijin 人声分离" />

# Daijin 人声分离

**完全本地运行的安卓人声分离工具 —— 音频不出手机，人声与伴奏一次分开。**

[![Build](https://github.com/Daijincy/DaijinVoiceExtraction/actions/workflows/build.yml/badge.svg)](https://github.com/Daijincy/DaijinVoiceExtraction/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/Daijincy/DaijinVoiceExtraction)](https://github.com/Daijincy/DaijinVoiceExtraction/releases/latest)
[![License: AGPL-3.0](https://img.shields.io/badge/License-AGPL--3.0-blue.svg)](LICENSE)
![Platform](https://img.shields.io/badge/Android-8.0%2B-brightgreen)

[官网](https://daijincy.github.io/DaijinVoiceExtraction/) · [下载最新版](https://github.com/Daijincy/DaijinVoiceExtraction/releases/latest) · [内置模型](#内置模型) · [隐私承诺](#隐私承诺) · [从源码构建](#从源码构建)

</div>

---

## 这是什么

Daijin 人声分离（DaijinVoiceExtraction）是一款**离线**人声分离 App：导入一首歌或一段视频，在本机用神经网络把**人声**和**伴奏**分成两条独立音轨，可分别试听、导出 WAV。做翻唱、扒伴奏、混音素材、消音练唱，都不用把文件传给任何服务器。

界面与交互整体移植自开源课程表应用 [NexioSchedule](https://github.com/HaoZai000/NexioSchedule)（AGPL-3.0）：同一套 HyperOS 风格引导流程、SKSL 折射液态玻璃底栏、miuix 主题控件与弹簧动效，后端换成了本地音频分离引擎。

## 功能亮点

- **本地推理，零上传**：解码、重采样、STFT、神经网络推理、混叠导出全部在手机内完成；断网也能分离（联网仅用于下载模型权重）。
- **三种模型，按需选择**
  - `UVR-MDX-NET Inst HQ 3` —— 64 MB 轻量主力，人声/伴奏两轨，速度最快；
  - `Mini-BS-RoFormer 4s` —— 波形域高质量两轨；
  - `htdemucs 6s` —— 人声 / 鼓 / 贝斯 / 其他四轨，适合做混音素材。
- **音频视频都能来**：MP3 / FLAC / M4A / WAV 直接导入；MP4 / MKV / MOV 自动抽取音轨。
- **模型管理**：App 内一键下载（多镜像源 + 直连兜底），SHA-256 完整性校验，支持本地导入权重与单模型「检验」（真实加载 + 试推理 + 耗时报告）。
- **低内存管线**：逐块局部 STFT + 磁盘 mmap 累加，峰值内存与歌曲长度解耦，长音频不炸堆；任务可随时取消。
- **原版级 UI**：HyperOS 风格 OOBE 引导（语言 / 隐私协议 / 基础设置 / 完成）、真折射液态玻璃底栏、深浅色主题、平板限宽自适应、五语言（简中 / 繁中 TW / 繁中 HK / 日语 / 英语）。
- **崩溃可追溯**：全局崩溃捕获落盘，设置页查看 / 复制 / 清除，反馈问题有据可查。

## iOS 版

同一个仓库里还有 **iOS 版**（`iosApp/`）：用 Compose Multiplatform 复用同一份 UI 与业务代码（`ui-shared/src/commonMain/.../com/daijin/voiceext`），引擎换成原生 **Core ML**（Swift 桥 + vendored [aduoer-uvr](https://github.com/YangZxi/aduoer-uvr)），目前支持 UVR-MDX-NET Inst HQ 3 两轨（人声 / 伴奏，16-bit PCM WAV）。

- 详细差异与构建步骤见 [`docs/IOS_PORT.md`](docs/IOS_PORT.md)
- 云端构建：`.github/workflows/ios.yml`（macOS runner + XcodeGen，产出未签名 IPA）
- 需要 macOS + Xcode（iOS 17+ SDK）、JDK 21/25、Rust（`aarch64-apple-ios` 目标）、`xcodegen`

## 隐私承诺

- 不收集任何个人信息，无账号、无统计、无广告 SDK。
- 音频文件与分离结果**永不离开设备**。
- 唯一的网络行为：从 GitHub（或其镜像）下载模型权重。
- 完整条款见 App 内《Daijin 人声分离隐私政策》。

## 下载与安装

1. 到 [Releases](https://github.com/Daijincy/DaijinVoiceExtraction/releases/latest) 下载 `DaijinVoice-x.y.z.apk`；
2. 系统要求 **Android 8.0（API 26）及以上**，arm64-v8a / armeabi-v7a；
3. 首次启动按引导完成设置，进入「模型库」下载至少一个模型（推荐先下 64 MB 的 UVR-MDX-NET）；
4. 回到「分离」页导入音频 → 选模型与片段 → 开始分离 → 试听 / 导出 WAV。

> 国内网络下载模型慢时，App 会自动在 gh-proxy 镜像与直连之间切换；也可在电脑下载权重后从「模型库 → 导入」本地导入。

## 内置模型

| 模型 | 档位 | 分轨 | 权重大小 | 估算峰值内存 | 估算 RTF* |
|---|---|---|---|---|---|
| UVR-MDX-NET Inst HQ 3 | 推荐主力 | 人声 / 伴奏 | 64 MB | ≈500 MB | 0.7 ~ 1.5 |
| Mini-BS-RoFormer 4s | 高质量 | 人声 / 伴奏 | 647 MB | ≈700 MB | 2 ~ 4 |
| htdemucs 6s | 多轨 | 人声 / 鼓 / 贝斯 / 其他 | 246 MB | ≈1.2 GB | 2.5 ~ 5 |

\* RTF = 处理时长 / 音频时长，中端设备估算值，以真机实测为准。权重镜像与 SHA-256 见 [models-v1](https://github.com/Daijincy/DaijinVoiceExtraction/releases/tag/models-v1)。

## 从源码构建

工具链：JDK 25 · AGP 9.4 · Kotlin 2.4 · Gradle 9.9（wrapper 自带）· compileSdk 37。

```bash
git clone https://github.com/Daijincy/DaijinVoiceExtraction.git
cd DaijinVoiceExtraction

# 单元测试（DSP / 管线 / 壳层，1000+ 用例）
./gradlew :androidApp:testDebugUnitTest :core:jvmTest

# 打包 debug APK
./gradlew :androidApp:assembleDebug
```

- Rust 原生玻璃加速库默认关闭，`-Pnexio.rust=true` 才参与编译；缺 so 时自动回退 Kotlin 实现，视觉一致。
- CI（GitHub Actions）：每次 push 自动跑全部单测并产出 APK 与测试报告双构件。

## 技术栈

- **UI 壳**：NexioSchedule（AGPL-3.0）整体移植 —— `ui-shared` Compose Multiplatform 界面层 + SoftGlass（SKSL 折射玻璃）+ NexioUI + miuix-blur；
- **分离引擎**：纯 Kotlin DSP（radix-2/3 FFT、weighted-OLA STFT、sinc 重采样）+ ONNX Runtime Android 1.19.2（XNNPACK 优先，CPU 回退，线程数可调）；
- **存储**：键值存储 + 磁盘 mmap 累加器，导出 WAV。

## 已知边界

- 分离在前台协程执行，处理时请保持应用前台（前台服务在路线图中）；
- 导出目前仅 WAV，FLAC / M4A 在路线图中；
- 大模型（RoFormer / htdemucs）对内存要求较高，低内存设备建议用 UVR-MDX-NET。

## 路线图

- [ ] 前台服务 + 通知栏进度，后台分离
- [ ] FLAC / M4A 导出与批量任务
- [ ] 分离历史 Room 持久化与波形预览
- [ ] 更多模型（karaoke 去和声等）

## 许可与致谢

- 本项目代码以 **AGPL-3.0** 发布（见 [LICENSE](LICENSE)）；界面壳源自 [NexioSchedule](https://github.com/HaoZai000/NexioSchedule)，移植与依赖声明见 [NOTICE](NOTICE)。
- 模型权重各有上游许可（UVR / Demucs 等），仅做格式转换与镜像分发，详见 NOTICE 与 models-v1 发布说明。
- 感谢 UVR 社区、Demucs 作者与 NexioSchedule 作者的开源工作。

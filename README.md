# DaijinVoiceExtraction

本地离线的安卓人声分离工具。不上传音频，模型在本机推理；面向中端安卓设备做了内存与速度取舍，平板限宽自适应。

> 状态：**v0.7.0 — 以 NexioSchedule 源码为壳（AGPL-3.0）：原版 OOBE / 液态玻璃 / 主题控件 1:1，后端为本地人声分离**。
> 权重镜像在 [Releases/models-v1](https://github.com/Daijincy/DaijinVoiceExtraction/releases/tag/models-v1)，App 内下载优先 GH proxy、失效自动切直连，模型页可单独检验每个模型。

## 内置模型

| 模型 | 档位 | 域 | 分轨 | 权重获取 | 估算峰值内存 | 估算 RTF |
|---|---|---|---|---|---|---|
| UVR-MDX-NET Inst HQ 3 | 推荐（人声主力） | 频域复数 | 人声 / 伴奏 | App 内下载（64 MB，自有仓库镜像 + SHA256 校验） | ≈500 MB | 0.7 ~ 1.5 |
| Mini-BS-RoFormer 4s | 高质量 | 波形 | 人声 / 伴奏 | App 内下载转换版 / 自行导入 | ≈700 MB | 2 ~ 4 |
| htdemucs-6s | 多轨 | 波形 | 人声 / 鼓 / 贝斯 / 其他 | App 内下载转换版 / 自行导入 | ≈1200 MB | 2.5 ~ 5 |

> 内存与 RTF 为中端设备估算值，最终以真机实测为准。

## v0.3.0 变更

- **闪退修复（内存管线重写）**
  - 解码器：装箱 ArrayList → 原生 FloatArray 倍增扩容；适配 FLOAT PCM 输出与输出格式变化；死循环保护
  - MDX 引擎：全曲 STFT（>1GB 堆）→ **逐块局部 STFT**，峰值堆内存与歌曲长度解耦
  - 波形引擎：累加器改 **磁盘 mmap（off-heap）**，逐轨 finish→写盘→释放；guitar/piano 共享 other 累加器
  - 全局崩溃捕获落盘，设置页可查看/复制/清除崩溃日志
- **UI（再学 NexioSchedule）**
  - 真玻璃底栏：GraphicsLayer 记录内容 + RenderEffect 背景模糊（API 31+），低版本降级半透明；高光描边 + 选中滑块弹簧动效
  - OOBE 四页引导：欢迎 / 离线隐私 / 模型准备（内联下载）/ 完成
  - miuix 式按压缩放（弹簧）+ 无涟漪点击 + 触感；卡片圆角统一 24dp
  - 平板内容限宽 640dp 居中；移除设备特定文案
- **模型管理**
  - 多源下载：ghproxy.net → gh-proxy.com → 自有仓库直连 → 上游直连；下载后 SHA256 校验
  - 模型页标注权重源仓库链接（下载失效兜底）；每个模型支持导入与**单独检验**（session 加载 + dummy 推理 + 形状/耗时/SHA256 报告）

## 功能

- 选音频（SAF，持久化读权限）→ 选模型 → 分块推理 → 分轨试听 → 导出 WAV
- MDX 频域管线：解码 → sinc 重采样 44.1k → 逐块 STFT(6144/1024) → ONNX → iSTFT → Hann 磁盘重叠相加
- ONNX Runtime Mobile：XNNPACK EP 优先、CPU 回退，线程/重叠可调
- 任务取消（分块边界生效）、失败原因展示、缓存清理、设置持久化

## 技术栈

- Kotlin + Jetpack Compose（Material3），单模块，minSdk 26 / targetSdk 35
- ONNX Runtime Android 1.19.2；纯 Kotlin DSP（radix-2/3 FFT、weighted-OLA STFT、sinc 重采样）
- 真玻璃：GraphicsLayer + RenderEffect（自实现，无第三方玻璃库）

## 本地构建与测试

```bash
gradle :app:testDebugUnitTest   # DSP/管线/目录单测（21 项）
gradle :app:assembleDebug
```

CI：push / PR → 单测 → assembleDebug；APK + 测试报告双构件。

## 已知边界

- MDX 张量通道序 / compensate 按 UVR 导出约定实现，真机听感异常时优先核对该两项。
- 推理为前台协程，分离时请保持应用前台；前台服务在路线图中。
- 导出仅 WAV；FLAC/M4A、Room 持久化在路线图中。

## 许可与免责

- 应用代码分发条款以仓库 `LICENSE` 为准。
- 各模型权重许可互不相同（部分非商用/署名要求），**分发前必须逐个核查权重授权**。
## 界面出处与致谢

- 界面设计参考并移植自 **NexioSchedule**（AGPL-3.0，作者 HaoZai000）：液态玻璃底栏的尺寸/弹簧/跟位参数、OOBE 五步流程与 logo 入场时序均以其为蓝本，代码在本工程内用 Compose 原生 GraphicsLayer + RenderEffect 重写实现，未直接复制其源码。按 AGPL-3.0 要求在此声明出处：<https://github.com/HaoZai000/NexioSchedule>
- 分离算法权重来自 UVR / Demucs / BS-RoFormer 社区公开模型，导出为 ONNX 后由本工程在设备本地推理，全程离线。

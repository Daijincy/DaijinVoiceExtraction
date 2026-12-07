# DaijinVoiceExtraction

本地离线的安卓人声分离工具。不上传音频，模型在本机推理；面向 **天玑 700 / 8GB 运存** 这类中端设备做了内存与速度取舍。

> 状态：**任务流与音频管线骨架已就位，真实推理引擎待接入**（ONNX Runtime Mobile）。当前 APK 可走通「选音频 → 新建任务 → 处理进度 → 结果分轨」全流程；占位引擎输出直通/静音轨，尚未做真实人声分离。

## 内置模型

| 模型 | 档位 | 域 | 分轨 | 估算峰值内存 | 估算 RTF |
|---|---|---|---|---|---|
| UVR-MDX-NET Inst HQ 3 | 推荐（人声主力） | 频域复数 | 人声 / 伴奏 | ≈480 MB | 0.7 ~ 1.5 |
| Mini-BS-RoFormer 4s | 高质量 | 波形（模型内含 STFT） | 人声 / 伴奏 | ≈680 MB | 2 ~ 4 |
| htdemucs-6s | 多轨 | 波形 | 人声 / 鼓 / 贝斯 / 其他 | ≈1200 MB | 2.5 ~ 5 |

> 内存与 RTF 为天玑 700 估算值，最终以真机实测为准。

## 技术栈

- Kotlin + Jetpack Compose（Material3）
- 单模块 Android 工程，minSdk 26 / targetSdk 35 / compileSdk 35
- 主题作用域：亮 / 暗 / 跟随系统，全局触感门控
- 待接入：ONNX Runtime Mobile（XNNPACK → CPU EP，intra-op 2 线程）、音频解码与重采样、分块滑窗推理

## 目录结构

```
app/src/main/java/com/daijin/voiceext/
├─ DaijinApp.kt / MainActivity.kt
├─ core/
│  ├─ theme/      色板 / 字体 / 主题作用域
│  ├─ haptic/    触感门控
│  ├─ model/     ModelSpec / SeparationJob 领域模型
│  ├─ engine/    推理引擎抽象（待实现）
│  └─ ui/        通用控件：分组卡片 / 入口行 / chips / 开关行
└─ ui/
   ├─ home/      任务首页
   ├─ models/    模型库
   ├─ settings/  设置
   └─ job/       新建任务 Sheet / 处理页 / 结果页
```

## 本地构建

要求：JDK 17、Android SDK 35、Gradle 8.9。

```bash
gradle :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

## 持续集成

`.github/workflows/build.yml` 在 push / PR / 手动触发时：JDK 17 → Android SDK → Gradle 8.9 → `assembleDebug`，并把 APK 作为构件上传（保留 14 天）。

## 路线图

- [x] 工程骨架、主题与通用控件
- [x] 三 Tab 任务流 UI（首页 / 模型库 / 设置）
- [x] 任务仓库 + ViewModel 状态机（排队 / 处理 / 完成 / 失败 / 取消）
- [x] 音频管线：MediaCodec 解码 PCM、Hann 窗重叠相加、PCM16 WAV 写出
- [x] 引擎抽象 + 占位引擎（走通文件产出链路）
- [ ] ONNX Runtime 接入与三模型权重加载、SHA256 校验
- [ ] 44.1k sinc 重采样、频域 STFT / 逆变换（MDX 模型）
- [ ] 分块调度、内存水位降档、后台前台服务
- [ ] 模型按需下载（断点续传 + 校验）
- [ ] 分轨试听、WAV / FLAC / M4A 导出落地
- [ ] 任务持久化（Room）、深色精修、平板双栏

## 许可与免责

- 应用代码的分发条款以仓库 `LICENSE` 为准。
- 各分离模型权重的许可互不相同（部分为非商用或署名要求），**上架 / 分发前必须逐个核查权重授权**，不要默认「开源即可商用」。

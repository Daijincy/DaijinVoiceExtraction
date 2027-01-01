# iOS 版（Compose Multiplatform 复用 + 原生 Core ML 推理）

目标：**1:1 复刻 Android 版 UI 与交互**（分离 / 模型库 / 历史 + 液态玻璃底栏 + OOBE），
业务层用 Compose Multiplatform 直接复用同一份 Kotlin 代码，只有「推理引擎 / 音频解码 / 文件选择 / 播放器 / 存储」换成 iOS 原生实现。

## 模块结构

```
ui-shared/src/commonMain/kotlin/com/daijin/voiceext/   ← 业务与 UI（Android / iOS 共用，原 androidApp 里的 com.daijin.voiceext 全部迁到这里）
  core/dsp, core/audio, core/model, core/engine, core/theme, core/ui, core/haptic, core/util
  data/  (SettingsStore / JobStore / JobRepository / ModelStore)
  platform/Platform.kt   ← expect 契约（设备信息 / 文件 / 音频 / 模型下载 / 选择器 / 引擎工厂）
  ui/    (MainShell / MainViewModel / home / job / models / history / settings)

ui-shared/src/androidMain/kotlin/com/daijin/voiceext/  ← Android actual：ONNX Runtime（XNNPACK）、MediaCodec 解码、MediaPlayer、SAF
ui-shared/src/iosMain/kotlin/com/daijin/voiceext/      ← iOS actual：Core ML 桥、AVAudioPlayer、UIDocumentPicker、NSFileManager、SQLite 键值
iosApp/                                                 ← Swift 宿主（XcodeGen 生成工程）+ vendored aduoer-uvr（Apache-2.0）+ DaijinEngineBridge.swift
.github/workflows/ios.yml                               ← macOS runner 云构建未签名 IPA
```

## iOS 与 Android 的差异（有意为之）

| 能力 | Android | iOS |
|---|---|---|
| 推理引擎 | ONNX Runtime 1.19.2（XNNPACK EP，失败回退 CPU） | 原生 Core ML（经 Swift 桥调用 vendored `aduoer-uvr` 的 `SourceSeparator`） |
| 模型档位 | 3 档：MDX Inst HQ 3 / Mini-BS-RoFormer 4s / htdemucs-6s（后两者为 ONNX） | 仅 **UVR-MDX-NET Inst HQ 3**（Core ML FP16，约 33 MB，逐文件 SHA256 校验；与 Android 同一份上游权重） |
| 输出分轨 | 2 轨（MDX / RoFormer）或 4 轨（htdemucs） | 2 轨（人声 / 伴奏） |
| 补偿 | MdxEngine 内 ×1.021（伴奏） | Swift 桥内 ×1.021（伴奏），人声 = 原混音 − 补偿后伴奏，写 16-bit PCM WAV |
| 手动导入模型 | 支持（SAF 选 .onnx） | 不支持（UI 已隐藏「导入」按钮） |
| 推理线程 / 块间重叠 | 设置页可调 | 隐藏（Core ML 自动调度 CPU / GPU / 神经网络引擎） |
| 音频容器 | MediaCodec 支持的音频/视频轨（含 MKV/WebM） | `AVAudioFile` 支持的常见音频（mp3 / m4a / wav / flac 等）；**MKV / WebM 不支持** |
| 分轨输出 | 16-bit PCM WAV | 16-bit PCM WAV（同名规则） |
| 模型单独检验 | ORT 真加载 + dummy 推理 | Core ML 编译加载 + 全零频谱 dummy 推理 |
| 崩溃日志 | 未捕获异常落盘 | `NSSetUncaughtExceptionHandler` 落盘（Kotlin 崩溃转 SIGABRT 由系统 Crash Report 记录） |

| 底栏 | 自绘液态玻璃底栏 `LiquidGlassBottomBar`（原版不动） | 系统原生 `UITabBar`（经 `UIKitView` 嵌入 Compose，SF Symbols：waveform / square.stack.3d.up / clock.arrow.circlepath） |
| 提示条 | Material `SnackbarHost` | 原生玻璃 HUD（`IosToast` 接管 `showToast`） |

其余（OOBE、主题/材质/语言、任务进度 ETA、重命名、导出另存、历史、缓存清理、崩溃日志查看、设置页右上角入口等）逐行复用同一份 compose 代码。

### 交互控件的原生替换（`PlatformBottomBar`）

`commonMain/platform/Platform.kt` 声明 `expect PlatformBottomBar(tabs, selectedTab, onTabSelected, backdrop, modifier)`：

- **Android**（`androidMain/.../PlatformBottomBarAndroid.kt`）：原版 `LiquidGlassBottomBar` + `LiquidGlassBottomTab`，参数与原 `MainShell` 内联写法一致（三条 tab、限宽 520dp、底部安全区 + 14dp 边距）。
- **iOS**（`iosMain/.../PlatformBottomBarIos.kt`）：`UIKitView` 嵌原生 `UITabBar`，`items = UITabBarItem(title, UIImage.systemImageNamed(symbol), tag)`，Compose 状态经 `update` 单向驱动 `selectedItem`，点击经 `UITabBarDelegateProtocol` 回调 `onTabSelected`；高度 50dp 悬浮于底部安全区之上。
- **提示条**：`MainShell` 的 `LaunchedEffect(uiState.notice)` 在 iOS 改为 `showToast()`（原生 HUD），Android 仍走 Snackbar。
- 其余交互控件本身已是系统原生：选音频/导出走 `UIDocumentPickerViewController`、返回手势走 `NavigationBackHandlerFor`、OOBE 与各页仍为共享 Compose UI（保持与 Android 1:1）。

## 启动流程 / OOBE 动效

与 Android `MainActivity.setContent` 逐行对应（`iosMain/.../ios/DaijinRoot.kt`）：

1. `PrivacyConsent.refresh()` 先同步读出同意状态（否则每次冷启动都会被误判未同意、重走 OOBE）。
2. 未同意 → 原版 **OOBE**：`OnboardingFlow`（HyperOS 激活动画 / 欢迎与语言选择 / 隐私协议 / 基础设置 / 完成页模糊收缩），与 Android 是同一份 commonMain Compose 代码，iOS 上原样运行（柔光玻璃背影加速由 `bootstrapDaijinIos` 注入 Rust `NexioNative.buildPyramid`）。
3. 进入主界面：`mainEnterScale` 1.36 → 1（`OOBE_HOME_ENTER_MILLIS` + `OobeHomeSpringEasing`），`mainEnterAlpha` 0 → 1（`OOBE_HOME_FADE_MILLIS`，延迟 `OOBE_HOME_FADE_DELAY_MILLIS`，`OobeSinOutEasing`）；`onReachedFinishPage` 后等两帧 + 200ms 置 `mainContentLoaded`，完成后页才显示「开始使用」，形变承接与 Android 完全同参。
4. 启动屏：`UILaunchScreen.UIColorName = LaunchBackground`（Assets.xcassets 内：浅色 #F7F7F7 / 深色 #000000，对应 Android `windowBackground=@color/launch_background`），Swift 宿主视图底色同色，冷启动到首帧 Compose 不闪屏。

Android 专有、iOS 不适用而未移植的只有多窗口小窗态（`onMultiWindowModeChanged` / isInFreeformWindow）与 `setTaskExcludedFromRecents`。

## 构建

前置：macOS + Xcode（iOS 17+ SDK）、JDK 21/25、Rust（`rustup target add aarch64-apple-ios aarch64-apple-ios-sim`）、`brew install xcodegen`。

```bash
# 1. 生成工程
cd iosApp && xcodegen generate

# 2. 打开 DaijinVoice.xcodeproj 运行（首次构建脚本会自动跑：
#    ./gradlew -Pnexio.ios=true :ui-shared:embedAndSignAppleFrameworkForXcode
#    并把 NexioShared.framework / libnexio_native.a 软链到 iosApp/Frameworks/）
```

CI：push 到 `main` 或 `ios-port` 会触发 `.github/workflows/ios.yml`，产出未签名 `DaijinVoice-unsigned.ipa`（Artifact）。

## 关键技术点

- **expect/actual 桥**：`Platform.kt` 定义 `PlatformInfo / PlatformClock / PlatformPaths / PlatformFs / ModelFiles / PlatformAudio / PlatformPlayer / CrashGuard / rememberAudioPicker / rememberModelImporter / rememberStemExporter / createSeparationEngine / runModelProbe`，Android 与 iOS 各自 actual，业务层零平台分支。
- **Kotlin ↔ Swift 推理桥**：`ui-shared/src/iosMain/.../platform/IosEngine.kt` 定义 `DaijinIosNativeEngine` 协议（`separateMdx / probeModel / audioDuration`），Swift 在 `@main init` 里注册 `DaijinIosNative.shared.engine = DaijinEngineBridge()`。
- **权重布局**：iOS 为 `Documents/models/<id>/UVRInstHQ3FP16.mlpackage/{Manifest.json, Data/com.apple.CoreML/model.mlmodel, …/weights/weight.bin}`；下载时逐文件校验 SHA256。推理前编译到 `Caches/daijin_compiled_models/*.mlmodelc` 缓存。
- **文件选择**：`UIDocumentPickerViewController(forOpeningContentTypes:asCopy:)` 选中后拷进 `Caches/imported/<时间戳>/原文件名`，业务层只认沙盒文件路径（与 Android SAF 拷入一致）；导出走 `forExportingURLs:`。
- **第三方**：`iosApp/vendor/AduoerUVR` 为 [YangZxi/aduoer-uvr](https://github.com/YangZxi/aduoer-uvr) 的 Swift 源码（Apache-2.0，见同目录 LICENSE / NOTICE / THIRD_PARTY_NOTICES.md）。
- **壳子**：复用 NexioSchedule（AGPL-3.0）的 `CourseScheduleTheme / OnboardingFlow / LiquidGlassBottomBar / AppStorage(SQLite)` 等共享层，iOS 启动注入见 `DaijinIos.kt` 的 `bootstrapDaijinIos()`。

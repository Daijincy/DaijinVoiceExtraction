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

## v1.0 打磨轮：100 项自查修复 + 「一镜到底」连续镜头动效

对应审计清单 `DaijinVoice-iOS全面自查100条.md`（1–100 条）与新增动效需求，落地如下：

### 一镜到底动效
- **`core/ui/Motion.kt`**：全局动效 token（`QUICK_MS=150 / STANDARD_MS=260 / EMPHASIZED_MS=380 / SHEET_MS=420`；`standardEasing / emphasizedEasing / snappyEasing`；`fastSpring / elasticSpring(dampingRatio 0.74, stiffness 320) / softSpring`），以及 `LocalReduceMotion`（系统「减弱动态效果 / 移除动画」时全部缩放/模糊退化为纯淡入或瞬时）。
- **`core/ui/ElasticScene.kt`**：
  - `ElasticUnderlay(active)`：任何二级页面（设置 / 处理中 / 结果 / 新建任务弹窗）打开时，底层主界面整体在弹性弹簧上缩至 0.92、圆角化 30dp、动态模糊 18dp 并轻微压暗，关闭时同一弹簧反向弹回；视觉上是同一镜头连续变焦，而非两张页面切换。
  - `ElasticTransitions.enter/exit(push, reduce)`：覆盖层进入从 1.08 弹性回落到 1 并淡入 + 1/10 视差；退出收向 0.94 反向弹走并淡出；返回时方向镜像。
- **`MainShell.kt`**：重构为「底层主界面（`ElasticUnderlay`）+ `AnimatedContent(Overlay)` 二级场景 + 底栏 `AnimatedVisibility`」三层；切 tab 用带方向感的横向弹性滑动 + 淡入；删除任务出现可撤销胶囊（`AnimatedVisibility` 弹簧滑入）；再点当前 tab → `reselectTab` 让列表平滑回顶；`LocalReduceMotion` 与 `GatedHaptic` 注入全局。
- 组件级：`miuixClickable` 弹簧按压 0.965；`OptionChip` 选中色过渡 + 按下 0.96 回弹；`SwitchRow/EntryRow` 整行可点 + 按压高亮；`LargeTitle` 随列表滚动淡出缩小；列表 `animateItem` 进出场；进度/百分比 `animateFloatAsState` 平滑跟随；试听卡片显示真实播放进度。

### 100 项修复要点（P0 全修，P1/P2 大部分落地）
- 启动性能：`ModelStore.prime()` 只查存在性，后台 `refresh()` 再做全量 SHA256；设置项「自动校验模型」真正生效（关闭则跳过哈希，重新打开立即后台校验）。
- 返回键/手势：处理中返回弹确认框再取消（不再一键丢进度）；设置/结果层返回逐级收回并带一镜到底反向动画；新增 `SeparationEngine.cancel()`，iOS 取消 Swift Task 真实中止推理，Android 取消协程。
- iOS 进度与下载：`IosMdxEngine` 迁到 `Dispatchers.IO`，进度按分块与 ETA 映射，`ensureActive` 抛 `CancellationException`；下载改为 URLSession 流式（新 `DaijinDownloadBridge.swift`），60ms 节流上报已下载/总字节（MB 精度），先写 `<id>.tmp` 目录、大小 + SHA256 校验通过后原子替换，失败重试 3 次；移除/重下模型调用 `clearCompiledModels()` 清编译缓存。
- 引擎正确性（Swift `DaijinEngineBridge.swift`）：裁剪分块处理避免整段入内存；`normalizedMix` 用 `AVAudioConverter` 统一采样率/声道后再做混音与补偿；按帧回报写入进度；修复 `AVNumberOfChannelsKey` 取实际声道；`audioDuration` 用 `AVAudioPlayer` 优先；编译缓存按 Manifest size/mtime 签名。
- 导出与文件：iOS 导出独立临时目录 + 后台拷贝 + 完成清理；音频导入后台拷贝并防连点重复弹选择器；iOS 播放进后台自动暂停，`AVAudioSession` 播客类别；时长未知不再显示假滑块（隐藏裁剪直接整段处理），试听按真实播放位置在选区末尾停下。
- 状态与触感：提示改为 `Channel` 事件流（连发不丢、同文案可重复）；`AppHaptics` 总开关 + 双端 `PlatformHaptics`（Android Vibrator / iOS UIImpact+UINotification）；`GatedHaptic` 接管 Compose `LocalHapticFeedback`；崩溃日志/模型校验/缓存清理/撤销删除均接入触感与提示。
- 模型校验：`ModelVerifier` 对 iOS Core ML 逐 asset 校验并在弹窗展示每个文件的 SHA 比对结果；不再拿首个 asset 哈希对比整包。
- 数据与设置：清理死字段 `glassOn`；`AppSettings.autoVerify` 接线；`deleteJob` 3.5 秒撤销窗口（文件延迟删除）；`cleanupImported` 清理导入副本；单任务队列 `heavyJobLock`；设置页存储项显示后台统计的可清理缓存大小、崩溃日志复制、打开系统设置（`PlatformInfo.openAppSettings()`）。
- 跨平台编译：新增 `Format.kt`（`fmtDec/fmtDuration/fmtClock/fmtBytes`）替换全部 `String.format`/`.format(...)`（Kotlin/Native 无此 API）；新增 `Loc.kt` 的 `L(zh, tw, ja, en)`，七个页面与底栏/弹窗全部接入四语（简中/繁中/日本語/English），随 `AppLanguage.resolved` 即时切换。
- 资源：补齐 `AppIcon.appiconset`（1024×1024，深蓝渐变 + 双波形分流图，无 Alpha），`project.yml` 设置 `ASSETCATALOG_COMPILER_APPICON_NAME = AppIcon`，`UIRequiredDeviceCapabilities: [arm64]`，`UIApplicationSupportsIndirectInputEvents: true`，移除 `UIRequiresFullScreen`。

> 注：以上改动在 Linux 环境完成，未经 Xcode / Gradle 实机编译；首次在 macOS 上构建如遇编译告警请按日志修正。


## 第二轮自查修复 + 后台保活 / 灵动岛 / 悬浮窗进度

### 本轮修掉的真问题
- **排队任务被取消后永远停在 QUEUED**：`runJob` 拆成 `runJob` + `runJobLocked`，等锁阶段被取消（`withLock` 不进入区块）在外层 catch 补记 `CANCELED` 并收尾前台服务/实时活动，界面不再卡在「处理中」遮罩。
- **多模型并发下载相互踩状态**：`DaijinDownloadBridge.swift` 改为每次下载一个独立 `DownloadJob`（自带 delegate、URLSession、信号量、锁），支持同时下载 + 统一取消；`ModelFiles.cancelDownload()` 双端落地，模型页下载中新增「取消下载」按钮。
- **权重替换非原子**：iOS 下载先写 `<id>.tmp`，替换前把旧目录改名为 `.bak`，新目录转正失败时自动回滚旧目录，成功后清理 `.bak` 与 `.tmp`（`remove` 也会一并清理）。
- **视频文件整段处理被 `AVAudioFile` 卡住**：`trimmedInput` 在无裁剪需求时直接返回原文件交给 `SourceSeparator` 自己的解码路径；带裁剪时才用 AVAudioFile，失败时给出明确提示。
- **后台线程刷 UI**：Android 前台服务/悬浮窗的通知与 `WindowManager` 操作统一切回主线程执行。
- **通知栏/灵动岛取消找不到任务**：`cancelCurrent()` 在 `currentJobId` 为空时回退到当前 PROCESSING/QUEUED 任务。

### 后台保活与系统级进度（跨平台契约 `PlatformKeepAlive`）
- **Android**
  - `DaijinKeepAliveService`：`specialUse` 前台服务，常驻通知显示标题/阶段/百分比/ETA 与进度条，带「取消」动作（`PendingIntent → Service → KeepAliveHooks.onCancel → cancelCurrent()`）。
  - 悬浮窗进度球（可选，设置项「悬浮窗进度球」）：`TYPE_APPLICATION_OVERLAY` 胶囊，实时显示「分离 xx% · 阶段」，可拖动、点击回到 App；首次开启自动跳转 `ACTION_MANAGE_OVERLAY_PERMISSION` 授权页。Manifest 已补齐 `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` / `POST_NOTIFICATIONS` / `SYSTEM_ALERT_WINDOW`。
- **iOS**
  - 新增 Widget Extension 目标 `DaijinLiveActivity`（`DaijinLiveActivityWidget.swift` + 共享 `DaijinActivityAttributes.swift`）：锁屏卡片 + 灵动岛展开/紧凑/极简三态，显示标题、阶段、百分比、剩余时间与「取消」按钮（`Link → daijinvoice://cancel`，宿主 `.onOpenURL` 回调 `KeepAliveHooks.onCancel`）。
  - `DaijinKeepAliveBridge.swift`：ActivityKit 启动/节流更新/结束实时活动；后台音频保活（`AVAudioSession.playback + mixWithOthers` + 循环 1 秒静音 WAV，配合 `UIBackgroundModes: audio`），让退到后台/锁屏后分离继续；完成时在后台发本地通知；`NSSupportsLiveActivities`、`NSSupportsLiveActivitiesFrequentUpdates`、URL Scheme `daijinvoice` 已写入 `project.yml`。
  - 设置页新增「后台与进度」：后台保活（总开关）、灵动岛/实时活动、后台音频保活（iOS）或悬浮窗进度球 + 授权入口（Android）。
- **UI**：处理中页面在开启保活时提示「切到后台仍会继续 / 灵动岛显示进度」；模型页下载中显示取消按钮。

## 第三轮：iOS 体验优化与创新点（S/A/B 清单落地）

> 说明：本轮仅 iOS 为目标（Android 只补契约桩，保证公共代码可编译）。仍受本机环境限制（Linux / 无 Xcode / 无 Gradle 缓存），**未做真机或 CI 编译验证**，全部改动为静态自检后提交。

### S 级
1. **结果页同轴波形 + A/B 对比试听**：`ResultScreen` 新增「对比试听」卡片。Swift 桥 `DaijinEngineBridge.waveformPeaks(path:buckets:)` 用 `AVAudioFile` 流式抽 180 个峰值（按最大峰值归一化 0..1，CSV 字符串回传避免 K/N 数组桥接问题），Kotlin 侧 `PlatformAudio.waveformPeaks` 解析后由 Canvas 画两条共用播放头的波形（人声 / 伴奏）。A/B 模式：`仅人声 / 仅伴奏 / 混合`，混合模式双 `AVAudioPlayer` 同步起播，支持点波形 seek；`PlatformPlayer.setVolume` 为混音台预留（Android `MediaPlayer.setVolume` 已实现）。
2. **后台完成后自动落盘到用户文件夹**：新增 Swift 桥 `DaijinAutoExportBridge`（`UIDocumentPicker` 选文件夹 → `bookmarkData` 存 `UserDefaults` → 导出时 `startAccessingSecurityScopedResource` 拷贝），Kotlin 契约 `PlatformAutoExport`。`MainViewModel.runJobLocked` 在 DONE 后自动按设置（格式 / 文件名顺序）把分轨拷入目录并 toast 提示；设置页新增「完成后自动导出」分区（开关 + 选择/更换/清除文件夹）。
3. **可见批量队列**：`MainViewModel` 用显式 `queueOrder` + 调度循环替代 `Mutex` 排队；首页新增 `QueueBar`（排队数量、暂停/继续）与排队任务的「上移/下移」重排按钮、队列位次文案；取消排队任务直接出队并标 CANCELED，删除任务同步出队。
4. **导出格式 / 文件名预设**：设置页可选 `WAV` / `M4A（AAC 256k）` 与 `歌名_轨名` / `轨名_歌名`；结果页导出与自动导出统一走该预设（M4A 用 `AVAssetExportSession(presetAppleM4A)` 实时转码到缓存临时文件再交给系统导出器；无 FLAC/MP3 编码能力，Android 侧保持 WAV）。

### A / B 级
5. **性能档位（Core ML computeUnits）**：`EngineConfig` 新增 `computeUnits`，设置页 iOS 分区新增「省电 / 均衡 / 极致」三档（映射 `.cpuAndNeuralEngine` / `.all` / `.all`，Swift `MLComputeUnits`），传入 `DaijinMdxRequest`。
6. **隐私模式**：iOS 设置新增隐私开关；开启后后台保活 / 灵动岛 / 本地通知的标题固定为「正在处理音频」，副标题与结束文案不露文件名。
7. **视频抽音轨回退**：Swift `run()` 中新增 `extractAudioIfVideo`，mp4/mov/m4v 等先用 `AVAssetExportSession(AppleM4A)` 抽成 `extracted.m4a` 再进统一裁剪/解码链路；无音轨视频直接报错。
8. **Linux 侧未实现或需服务端/签名的项**（如实说明）：Live Activity 远程推送（`.token` + 服务端）、锁屏/桌面小组件（需 App Group）、chunk 级断点续跑、外接/桌面协同、多语言 OOBE 分文件——本轮未做，留待后续。

## 云端构建首次真实出包（2027-01-01，run 53167187360，commit 1ee833a）

在修掉 CI 吞错管道后共定位并修复 3 个问题，最终 `BUILD SUCCEEDED` 并产出可用的未签名 IPA（38 MB，非空壳）：

1. `iosApp/DaijinLiveActivity/DaijinLiveActivityWidget.swift`：`dynamicIsland` 闭包多语句需显式 `return DynamicIsland { ... }`。
2. `iosApp/Daijin/DaijinAutoExportBridge.swift`：`presentViewController(_:animated:completion:)` 改为 `present(_:animated:completion:)`。
3. 链接阶段（`iosApp/project.yml`）：
   - 补 `-lsqlite3`（Kotlin 侧 sqliter 驱动依赖 `sqlite3_*` 符号）。
   - 弱导入 iOS 26 新增的 `UICornerConfiguration` / `UICornerRadius`：`-Wl,-U,_OBJC_CLASS_$_UICornerConfiguration -Wl,-U,_OBJC_CLASS_$_UICornerRadius`（runner 上仅有 Xcode 16.x / iOS 18.5 SDK，Kotlin 2.4 + Compose 1.12 平台库按 iOS 26 SDK 引用这两个类；弱链接后在 iOS 17/18 上按 Compose 内部可用性检查走旧路径）。
4. `.github/workflows/ios.yml`：`xcodebuild` 不再经 `xcbeautify` 管道吞掉失败（`set -o pipefail` 并全量输出日志、上传 `xcodebuild-log` 工件）；新增「Select latest Xcode」步骤。

验证结果（run 53167187360）：`** BUILD SUCCEEDED **`；IPA 解包后 `Payload/DaijinVoice.app` 约 141 MB（含 138 MB `DaijinVoice.debug.dylib`、`PlugIns/DaijinLiveActivity.appex`），`Info.plist` 含 `NSSupportsLiveActivities=true`、`UIBackgroundModes=[audio]`、URL Scheme `daijinvoice`，`MinimumOSVersion=17.0`，arm64 Mach-O。当前 CI 产物为 **Debug 配置、未签名**，装入真机前需自行用证书签名（或用 AltStore/侧载工具重签）。

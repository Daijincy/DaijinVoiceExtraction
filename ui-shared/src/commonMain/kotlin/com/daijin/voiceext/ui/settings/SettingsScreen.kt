package com.daijin.voiceext.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daijin.voiceext.core.ui.AppHaptics
import com.daijin.voiceext.core.ui.EntryRow
import com.daijin.voiceext.core.ui.GroupDivider
import com.daijin.voiceext.core.ui.L
import com.daijin.voiceext.core.ui.LargeTitle
import com.daijin.voiceext.core.ui.OptionChip
import com.daijin.voiceext.core.ui.SectionTitle
import com.daijin.voiceext.core.ui.SettingsGroupCard
import com.daijin.voiceext.core.ui.SwitchRow
import com.daijin.voiceext.core.ui.fmtBytes
import com.daijin.voiceext.data.AppSettings
import com.daijin.voiceext.platform.HapticNotify
import com.daijin.voiceext.platform.PlatformInfo
import com.haooz.chedule.i18n.AppLanguage
import com.haooz.chedule.ui.utils.AppMaterialSettings
import com.haooz.chedule.ui.utils.isIosPlatform
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(
    settings: AppSettings,
    crashLog: String?,
    onTheme: (Int) -> Unit,
    onHaptic: (Boolean) -> Unit,
    onAutoVerify: (Boolean) -> Unit = {},
    onThreads: (Int) -> Unit,
    onOverlap: (Int) -> Unit,
    onLanguage: (String) -> Unit = {},
    onMaterial: (String) -> Unit = {},
    onKeepAlive: (Boolean) -> Unit = {},
    onFloatingBubble: (Boolean) -> Unit = {},
    onLiveActivity: (Boolean) -> Unit = {},
    onBackgroundAudio: (Boolean) -> Unit = {},
    onPrivacyMode: (Boolean) -> Unit = {},
    onPerfMode: (Int) -> Unit = {},
    onExportFormat: (Int) -> Unit = {},
    onExportNameOrder: (Int) -> Unit = {},
    onAutoExport: (Boolean) -> Unit = {},
    autoExportFolder: String = "",
    onPickExportFolder: () -> Unit = {},
    onClearExportFolder: () -> Unit = {},
    floatingPermissionGranted: Boolean = false,
    onRequestFloatingPermission: () -> Unit = {},
    onClearCache: () -> Unit,
    onEstimateCache: suspend () -> Long = { 0L },
    onClearCrashLog: () -> Unit,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showCrashDialog by remember { mutableStateOf(false) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var estimateTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(estimateTick) {
        cacheBytes = runCatching { onEstimateCache() }.getOrDefault(0L)
    }
    val versionName = remember { PlatformInfo.appVersionName().ifEmpty { "0.8.1" } }
    val langOptions = listOf(
        "SYSTEM" to L("跟随系统", "跟隨系統", "システムに従う", "System"),
        "ZH" to "简体中文",
        "ZH_TW" to "繁體中文",
        "JA" to "日本語",
        "EN" to "English",
    )
    val langSelected = langOptions.indexOfFirst { it.first == AppLanguage.pref.name }.coerceAtLeast(0)
    val materialEntries = AppMaterialSettings.entries
    val materialSelectable = AppMaterialSettings.isMaterialSelectable()
    val materialSelected = materialEntries.indexOfFirst { it.first == AppMaterialSettings.level }.coerceAtLeast(0)
    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "header") {
            // 页内返回键：设置是覆盖层，必须有明确的退出入口
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 20.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        AppHaptics.impact()
                        onBack()
                    },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = L("返回", "返回", "戻る", "Back"),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Column(Modifier.padding(start = 4.dp)) {
                    Text(
                        text = L("设置", "設定", "設定", "Settings"),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = L("外观 · 引擎 · 存储 · 关于", "外觀 · 引擎 · 儲存 · 關於", "外観 · エンジン · ストレージ · 情報", "Appearance · Engine · Storage · About"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }

        // ── 外观 ──
        item { SectionTitle(L("外观", "外觀", "外観", "Appearance")) }
        item {
            SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
                SwitchRow(
                    title = L("自动校验模型", "自動驗證模型", "モデルの自動検証", "Auto-verify models"),
                    summary = L("启动时检查权重文件完整性（SHA256）", "啟動時檢查權重檔案完整性（SHA256）", "起動時に重みファイルの整合性（SHA256）を確認", "Check weight integrity (SHA256) on launch"),
                    checked = settings.autoVerify,
                    onCheckedChange = onAutoVerify,
                )
                GroupDivider()
                SwitchRow(
                    title = L("触感反馈", "觸感回饋", "触覚フィードバック", "Haptics"),
                    summary = L("点击与完成任务时的轻震动", "點擊與完成任務時的輕震動", "タップや完了時の軽い振動", "Light vibration on tap and completion"),
                    checked = settings.haptic,
                    onCheckedChange = onHaptic,
                )
                GroupDivider()
                ChipGroup(
                    title = L("主题模式", "主題模式", "テーマ", "Theme"),
                    labels = listOf(
                        L("跟随系统", "跟隨系統", "システム", "System"),
                        L("浅色", "淺色", "ライト", "Light"),
                        L("深色", "深色", "ダーク", "Dark"),
                    ),
                    selected = settings.themeMode,
                    onSelect = onTheme,
                )
                GroupDivider()
                ChipGroup(
                    title = L("语言", "語言", "言語", "Language"),
                    summary = L("切换后立即生效，无需重启", "切換後立即生效，無需重啟", "変更は即時反映、再起動不要", "Applies immediately, no restart needed"),
                    labels = langOptions.map { it.second },
                    selected = langSelected,
                    onSelect = { onLanguage(langOptions[it].first) },
                )
                GroupDivider()
                ChipGroup(
                    title = L("材质", "材質", "マテリアル", "Material"),
                    summary = if (materialSelectable) {
                        L("底栏与卡片的玻璃材质档位", "底欄與卡片的玻璃材質檔位", "タブバーとカードのガラス質感", "Glass level for tab bar and cards")
                    } else {
                        L("本机不支持玻璃渲染，已按无材质处理", "本機不支援玻璃渲染，已按無材質處理", "この端末はガラス描画非対応のためマテリアルなし", "Glass rendering unsupported on this device; using plain surface")
                    },
                    labels = materialEntries.map { it.second },
                    selected = materialSelected,
                    onSelect = { if (materialSelectable) onMaterial(materialEntries[it].first) },
                )
            }
        }

        // ── 后台与进度 ──
        item { SectionTitle(L("后台与进度", "背景與進度", "バックグラウンドと進捗", "Background & progress")) }
        item {
            SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
                SwitchRow(
                    title = L("后台保活", "背景保活", "バックグラウンド継続", "Background keep-alive"),
                    summary = L(
                        "切到后台或锁屏后继续分离（离开应用不会中断任务）",
                        "切到背景或鎖屏後繼續分離（離開應用不會中斷任務）",
                        "ホームに戻ったりロック中でも分離を継続します",
                        "Keep separating after leaving the app or locking the screen",
                    ),
                    checked = settings.keepAlive,
                    onCheckedChange = onKeepAlive,
                )
                if (settings.keepAlive) {
                    GroupDivider()
                    if (isIosPlatform) {
                        SwitchRow(
                            title = L("灵动岛 / 实时活动", "動態島 / 即時動態", "Dynamic Island / ライブアクティビティ", "Dynamic Island / Live Activity"),
                            summary = L(
                                "在灵动岛与锁屏实时显示进度、阶段与剩余时间，可直接取消",
                                "在動態島與鎖屏即時顯示進度、階段與剩餘時間，可直接取消",
                                "Dynamic Island とロック画面に進捗・段階・残り時間を表示し、そのまま中止できます",
                                "Shows progress, stage and time left on the Dynamic Island and Lock Screen, with a Cancel button",
                            ),
                            checked = settings.liveActivity,
                            onCheckedChange = onLiveActivity,
                        )
                        GroupDivider()
                        SwitchRow(
                            title = L("后台音频保活", "背景音訊保活", "バックグラウンド音声で継続", "Background audio keep-alive"),
                            summary = L(
                                "分离期间以静音音频通道保持运行；关闭后切到后台会被系统挂起推理",
                                "分離期間以靜音音訊通道保持執行；關閉後切到背景會被系統暫停推理",
                                "分離中は無音オーディオで実行を維持。オフにするとバックグラウンドで推論が停止します",
                                "Keeps the app running with a silent audio session; when off, the system suspends inference in background",
                            ),
                            checked = settings.backgroundAudio,
                            onCheckedChange = onBackgroundAudio,
                        )
                    } else {
                        SwitchRow(
                            title = L("悬浮窗进度球", "懸浮窗進度球", "フローティング進捗バブル", "Floating progress bubble"),
                            summary = if (floatingPermissionGranted) {
                                L(
                                    "切到后台后显示可拖动的胶囊进度球，点一下回到应用",
                                    "切到背景後顯示可拖曳的膠囊進度球，點一下回到應用",
                                    "バックグラウンド時にドラッグ可能な進捗バブルを表示、タップでアプリへ",
                                    "Shows a draggable progress capsule in the background; tap to return",
                                )
                            } else {
                                L(
                                    "需要「显示在其他应用的上层」权限，打开开关会跳转授权页",
                                    "需要「顯示在其他應用上層」權限，開啟開關會跳轉授權頁",
                                    "「他のアプリの上に表示」権限が必要（オンにすると設定へ移動）",
                                    "Needs the Display over other apps permission; toggling opens the grant page",
                                )
                            },
                            checked = settings.floatingBubble,
                            onCheckedChange = onFloatingBubble,
                        )
                        if (!floatingPermissionGranted) {
                            GroupDivider()
                            EntryRow(
                                title = L("授予悬浮窗权限", "授予懸浮窗權限", "オーバーレイ権限を許可", "Grant overlay permission"),
                                summary = L("显示在其他应用的上层", "顯示在其他應用上層", "他のアプリの上に表示", "Display over other apps"),
                                icon = {
                                    Icon(
                                        Icons.Outlined.Settings,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                accent = MaterialTheme.colorScheme.secondary,
                                endText = "↗",
                                onClick = onRequestFloatingPermission,
                            )
                        }
                    }
                }
                if (isIosPlatform) {
                    GroupDivider()
                    SwitchRow(
                        title = L("隐私模式", "隱私模式", "プライバシーモード", "Privacy mode"),
                        summary = L(
                            "锁屏、灵动岛与通知只显示「正在处理音频」，不显示文件名",
                            "鎖屏、動態島與通知只顯示「正在處理音訊」，不顯示檔名",
                            "ロック画面・Dynamic Island・通知には「音声を処理中」のみ表示し、ファイル名は隠します",
                            "Lock Screen, Dynamic Island, and notifications show only “Processing audio” instead of the file name",
                        ),
                        checked = settings.privacyMode,
                        onCheckedChange = onPrivacyMode,
                    )
                }
            }
        }

        // ── 分离引擎 ──
        item { SectionTitle(L("分离引擎", "分離引擎", "分離エンジン", "Separation engine")) }
        item {
            SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
                if (isIosPlatform) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(
                            text = L("推理由 Core ML 调度", "推理由 Core ML 排程", "推論は Core ML が担当", "Inference handled by Core ML"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = L(
                                "iOS 版使用原生 Core ML 权重（FP16），由系统在 CPU / GPU / 神经网络引擎之间动态调度，无需手动调线程与块重叠。",
                                "iOS 版使用原生 Core ML 權重（FP16），由系統在 CPU / GPU / 神經網路引擎之間動態排程，無需手動調執行緒與區塊重疊。",
                                "iOS 版は Core ML 重み（FP16）を使用し、CPU / GPU / Neural Engine を自動で使い分けます。スレッド数やオーバーラップの手動設定は不要です。",
                                "iOS uses native Core ML weights (FP16); the system schedules CPU / GPU / Neural Engine automatically, so threads and overlap are not tuned manually.",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    GroupDivider()
                    ChipGroup(
                        title = L("性能档位", "效能檔位", "パフォーマンス", "Performance"),
                        summary = L(
                            "省电：CPU + 神经引擎；均衡 / 极致：系统调度全部计算单元",
                            "省電：CPU + 神經引擎；均衡 / 極致：系統排程全部運算單元",
                            "省電力：CPU + Neural Engine、バランス / 最大：利用可能な全ユニットを自動選択",
                            "Power saver: CPU + Neural Engine; Balanced / Max: all available compute units",
                        ),
                        labels = listOf(
                            L("省电", "省電", "省電力", "Saver"),
                            L("均衡", "均衡", "バランス", "Balanced"),
                            L("极致", "極致", "最大", "Max"),
                        ),
                        selected = settings.perfMode.coerceIn(0, 2),
                        onSelect = onPerfMode,
                    )
                } else {
                    ChipGroup(
                        title = L("推理线程", "推理執行緒", "推論スレッド", "Inference threads"),
                        summary = L("自动按 CPU 规模取 2~4 线程；旗舰可手动 4", "自動依 CPU 規模取 2~4 執行緒；旗艦可手動 4", "CPU 規模に応じて 2〜4 を自動選択。上位機は手動 4 も可", "Auto picks 2–4 by CPU size; flagship can set 4"),
                        labels = listOf(
                            L("自动", "自動", "自動", "Auto"),
                            L("2 线程", "2 執行緒", "2 スレッド", "2 threads"),
                            L("3 线程", "3 執行緒", "3 スレッド", "3 threads"),
                            L("4 线程", "4 執行緒", "4 スレッド", "4 threads"),
                        ),
                        selected = if (settings.threads <= 0) 0 else settings.threads - 1,
                        onSelect = { onThreads(if (it == 0) 0 else it + 1) },
                    )
                    GroupDivider()
                    ChipGroup(
                        title = L("块间重叠", "區塊重疊", "オーバーラップ", "Chunk overlap"),
                        summary = L("紧凑最快且接缝无损，宽松更保守", "緊湊最快且接縫無損，寬鬆更保守", "コンパクトは最速・継ぎ目なし、ゆるいほど保守的", "Compact is fastest with seamless joins; relaxed is safer"),
                        labels = listOf(
                            L("紧凑", "緊湊", "コンパクト", "Compact"),
                            L("均衡", "均衡", "バランス", "Balanced"),
                            L("宽松", "寬鬆", "ゆるい", "Relaxed"),
                        ),
                        selected = settings.overlapLevel,
                        onSelect = onOverlap,
                    )
                    GroupDivider()
                }
                if (isIosPlatform) {
                    ChipGroup(
                        title = L("导出格式", "匯出格式", "書き出し形式", "Export format"),
                        summary = L("WAV 无损 44.1kHz/16bit；M4A 为 AAC 256k 高码率", "WAV 無損 44.1kHz/16bit；M4A 為 AAC 256k 高碼率", "WAV はロスレス 44.1kHz/16bit、M4A は AAC 256k", "WAV is lossless 44.1 kHz/16-bit; M4A is AAC 256 kbps"),
                        labels = listOf("WAV", "M4A"),
                        selected = settings.exportFormat.coerceIn(0, 1),
                        onSelect = onExportFormat,
                    )
                    GroupDivider()
                    ChipGroup(
                        title = L("文件名顺序", "檔名順序", "ファイル名の順序", "File naming"),
                        summary = L("例如「歌名_人声.wav」或「人声_歌名.wav」", "例如「歌名_人聲.wav」或「人聲_歌名.wav」", "例：「曲名_ボーカル.wav」または「ボーカル_曲名.wav」", "e.g. “Song_Vocals.wav” or “Vocals_Song.wav”"),
                        labels = listOf(
                            L("歌名_轨名", "歌名_軌名", "曲名_トラック", "Song_Stem"),
                            L("轨名_歌名", "軌名_歌名", "トラック_曲名", "Stem_Song"),
                        ),
                        selected = settings.exportNameOrder.coerceIn(0, 1),
                        onSelect = onExportNameOrder,
                    )
                } else {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(
                            text = L("导出格式", "匯出格式", "書き出し形式", "Export format"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = L("当前版本输出 WAV · 44.1kHz · 16bit 立体声", "目前版本輸出 WAV · 44.1kHz · 16bit 立體聲", "現行版は WAV · 44.1kHz · 16bit ステレオで出力", "This version outputs WAV · 44.1 kHz · 16-bit stereo"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }

        // ── 完成后自动导出（iOS） ──
        if (isIosPlatform) {
            item { SectionTitle(L("完成后自动导出", "完成後自動匯出", "完了後の自動書き出し", "Auto-export when done")) }
            item {
                SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
                    SwitchRow(
                        title = L("自动存入文件夹", "自動存入資料夾", "フォルダへ自動保存", "Save to folder automatically"),
                        summary = if (autoExportFolder.isNotEmpty()) {
                            L("分离完成后自动把分轨拷入「$autoExportFolder」", "分離完成後自動把分軌拷入「$autoExportFolder」", "分離完了後、「$autoExportFolder」へ自動でコピーします", "Copies stems into “$autoExportFolder” when a job finishes")
                        } else {
                            L("选一次文件夹，之后每次完成都自动存进去", "選一次資料夾，之後每次完成都自動存進去", "フォルダを一度選べば、完了のたびに自動保存します", "Pick a folder once; every finished job is saved there")
                        },
                        checked = settings.autoExport,
                        onCheckedChange = onAutoExport,
                    )
                    GroupDivider()
                    EntryRow(
                        title = L("导出文件夹", "匯出資料夾", "書き出しフォルダ", "Export folder"),
                        summary = if (autoExportFolder.isNotEmpty()) autoExportFolder else L("未选择", "未選擇", "未選択", "Not selected"),
                        icon = {
                            Icon(
                                Icons.Outlined.Settings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        accent = MaterialTheme.colorScheme.primary,
                        endText = if (autoExportFolder.isNotEmpty()) L("更换", "更換", "変更", "Change") else L("选择", "選擇", "選択", "Choose"),
                        onClick = onPickExportFolder,
                    )
                    if (autoExportFolder.isNotEmpty()) {
                        GroupDivider()
                        EntryRow(
                            title = L("清除导出文件夹", "清除匯出資料夾", "書き出しフォルダを解除", "Remove export folder"),
                            summary = L("不再自动导出", "不再自動匯出", "自動書き出しを停止します", "Stop auto-exporting"),
                            icon = {
                                Icon(
                                    Icons.Outlined.CleaningServices,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            accent = MaterialTheme.colorScheme.error,
                            onClick = onClearExportFolder,
                        )
                    }
                }
            }
        }

        // ── 存储 ──
        item { SectionTitle(L("存储", "儲存", "ストレージ", "Storage")) }
        item {
            SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
                EntryRow(
                    title = L("清理分轨缓存", "清理分軌快取", "ステムキャッシュを削除", "Clear stem cache"),
                    summary = if (cacheBytes > 0L) {
                        L("约 ${fmtBytes(cacheBytes)} 可清理的临时分轨与导入副本", "約 ${fmtBytes(cacheBytes)} 可清理的暫存分軌與匯入副本", "約 ${fmtBytes(cacheBytes)} の一時ステム・読み込みコピーを削除可能", "About ${fmtBytes(cacheBytes)} of temporary stems and imported copies")
                    } else {
                        L("当前没有可清理的缓存", "目前沒有可清理的快取", "削除できるキャッシュはありません", "No cache to clear")
                    },
                    icon = {
                        Icon(
                            Icons.Outlined.CleaningServices,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    accent = MaterialTheme.colorScheme.secondary,
                    onClick = {
                        onClearCache()
                        estimateTick++
                    },
                )
                GroupDivider()
                EntryRow(
                    title = L("崩溃日志", "崩潰日誌", "クラッシュログ", "Crash log"),
                    summary = if (crashLog != null) {
                        L("有上次闪退记录，点击查看", "有上次閃退記錄，點擊檢視", "前回のクラッシュ記録があります（タップで表示）", "Last crash recorded; tap to view")
                    } else {
                        L("暂无崩溃记录", "暫無崩潰記錄", "クラッシュ記録はありません", "No crash recorded")
                    },
                    icon = {
                        Icon(
                            Icons.Outlined.BugReport,
                            contentDescription = null,
                            tint = if (crashLog != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    accent = if (crashLog != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = { if (crashLog != null) showCrashDialog = true },
                )
                GroupDivider()
                EntryRow(
                    title = L("系统设置", "系統設定", "システム設定", "System settings"),
                    summary = L("通知、存储与权限等应用级选项", "通知、儲存與權限等應用層級選項", "通知・ストレージ・権限などのアプリ設定", "Notifications, storage, permissions, and more"),
                    icon = {
                        Icon(
                            Icons.Outlined.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    accent = MaterialTheme.colorScheme.primary,
                    endText = "↗",
                    onClick = { PlatformInfo.openAppSettings() },
                )
            }
        }

        // ── 关于 ──
        item { SectionTitle(L("关于", "關於", "このアプリについて", "About")) }
        item {
            SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
                EntryRow(
                    title = L("Daijin 人声分离", "Daijin 人聲分離", "Daijin ボーカル分離", "Daijin Vocal Separator"),
                    summary = if (isIosPlatform) {
                        L("本地离线人声分离 · Core ML", "本機離線人聲分離 · Core ML", "オフライン分離 · Core ML", "Offline separation · Core ML")
                    } else {
                        L("本地离线人声分离 · ONNX Runtime", "本機離線人聲分離 · ONNX Runtime", "オフライン分離 · ONNX Runtime", "Offline separation · ONNX Runtime")
                    },
                    endText = versionName,
                    icon = {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    accent = MaterialTheme.colorScheme.tertiary,
                )
                GroupDivider()
                EntryRow(
                    title = L("GitHub 源站", "GitHub 來源", "GitHub リポジトリ", "GitHub repository"),
                    summary = L("源码、Release 与问题反馈", "原始碼、Release 與問題回報", "ソース・Release・不具合報告", "Source, releases, and issues"),
                    endText = "↗",
                    icon = {
                        Icon(
                            Icons.Outlined.Code,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = { PlatformInfo.openUrl("https://github.com/Daijincy/DaijinVoiceExtraction") },
                )
                GroupDivider()
                EntryRow(
                    title = L("官网", "官網", "公式サイト", "Website"),
                    summary = L("功能介绍与安装指南", "功能介紹與安裝指南", "機能紹介とインストール手順", "Features and install guide"),
                    endText = "↗",
                    icon = {
                        Icon(
                            Icons.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    accent = MaterialTheme.colorScheme.secondary,
                    onClick = { PlatformInfo.openUrl("https://daijincy.github.io/DaijinVoiceExtraction/") },
                )
            }
        }
    }

    if (showCrashDialog && crashLog != null) {
        AlertDialog(
            onDismissRequest = { showCrashDialog = false },
            title = { Text(L("上次崩溃日志", "上次崩潰日誌", "前回のクラッシュログ", "Last crash log")) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = crashLog,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    PlatformInfo.copyToClipboard(crashLog)
                    AppHaptics.notify(HapticNotify.SUCCESS)
                    showCrashDialog = false
                }) { Text(L("复制", "複製", "コピー", "Copy")) }
            },
            dismissButton = {
                TextButton(onClick = {
                    onClearCrashLog()
                    showCrashDialog = false
                }) { Text(L("清除", "清除", "消去", "Clear")) }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipGroup(
    title: String,
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    summary: String? = null,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (summary != null) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 10.dp),
        ) {
            labels.forEachIndexed { i, label ->
                OptionChip(
                    label = label,
                    selected = selected == i,
                    onClick = { onSelect(i) },
                )
            }
        }
    }
}

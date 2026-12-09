package com.daijin.voiceext.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daijin.voiceext.core.ui.EntryIconTile
import com.daijin.voiceext.core.ui.EntryRow
import com.daijin.voiceext.core.ui.LargeTitle
import com.daijin.voiceext.core.ui.OptionChip
import com.daijin.voiceext.core.ui.SectionTitle
import com.daijin.voiceext.core.ui.SettingsGroupCard
import com.daijin.voiceext.core.ui.SwitchRow
import com.daijin.voiceext.data.AppSettings
import com.haooz.chedule.i18n.AppLanguage
import com.haooz.chedule.ui.utils.AppMaterialSettings

@Composable
fun SettingsScreen(
    settings: AppSettings,
    crashLog: String?,
    onTheme: (Int) -> Unit,
    onHaptic: (Boolean) -> Unit,
    onAutoVerify: (Boolean) -> Unit = {},
    onGlass: (Boolean) -> Unit = {},
    onThreads: (Int) -> Unit,
    onOverlap: (Int) -> Unit,
    onLanguage: (String) -> Unit = {},
    onMaterial: (String) -> Unit = {},
    onClearCache: () -> Unit,
    onClearCrashLog: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    var showCrashDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifEmpty { "0.8.0" }
    }
    val langOptions = listOf(
        "SYSTEM" to "跟随系统",
        "ZH" to "简体中文",
        "ZH_TW" to "繁體中文",
        "JA" to "日本語",
        "EN" to "English",
    )
    val langSelected = langOptions.indexOfFirst { it.first == AppLanguage.pref.name }.coerceAtLeast(0)
    val materialEntries = AppMaterialSettings.entries
    val materialSelectable = AppMaterialSettings.isMaterialSelectable()
    val materialSelected = materialEntries.indexOfFirst { it.first == AppMaterialSettings.level }.coerceAtLeast(0)
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item {
            // 页内返回键：设置是覆盖层，必须有明确的退出入口
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.Outlined.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Text(
                    text = "设置",
                    fontSize = 28.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }

        // ── 外观 ──
        item { SectionTitle("外观") }
        item {
            SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
                SwitchRow(
                    title = "自动校验模型",
                    summary = "下载或导入权重后立即检查文件完整性",
                    checked = settings.autoVerify,
                    onCheckedChange = onAutoVerify,
                )
                SwitchRow(
                    title = "触感反馈",
                    summary = "点击与完成任务时的轻震动",
                    checked = settings.haptic,
                    onCheckedChange = onHaptic,
                )
                ChipGroup(
                    title = "主题模式",
                    labels = listOf("跟随系统", "浅色", "深色"),
                    selected = settings.themeMode,
                    onSelect = onTheme,
                )
                ChipGroup(
                    title = "语言",
                    summary = "切换后立即生效，无需重启",
                    labels = langOptions.map { it.second },
                    selected = langSelected,
                    onSelect = { onLanguage(langOptions[it].first) },
                )
                ChipGroup(
                    title = "材质",
                    summary = if (materialSelectable) "底栏与卡片的玻璃材质档位"
                    else "本机不支持玻璃渲染，已按无材质处理",
                    labels = materialEntries.map { it.second },
                    selected = materialSelected,
                    onSelect = { if (materialSelectable) onMaterial(materialEntries[it].first) },
                )
            }
        }

        // ── 分离引擎 ──
        item { SectionTitle("分离引擎") }
        item {
            SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
                ChipGroup(
                    title = "推理线程",
                    summary = "自动按 CPU 规模取 2~4 线程；旗舰可手动 4",
                    labels = listOf("自动", "2 线程", "3 线程", "4 线程"),
                    selected = if (settings.threads <= 0) 0 else settings.threads - 1,
                    onSelect = { onThreads(if (it == 0) 0 else it + 1) },
                )
                ChipGroup(
                    title = "块间重叠",
                    summary = "紧凑最快且接缝无损，宽松更保守",
                    labels = listOf("紧凑", "均衡", "宽松"),
                    selected = settings.overlapLevel,
                    onSelect = onOverlap,
                )
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = "导出格式",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "当前版本输出 WAV · 44.1kHz · 16bit 立体声",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }

        // ── 存储 ──
        item { SectionTitle("存储") }
        item {
            SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
                EntryRow(
                    title = "清理分轨缓存",
                    summary = "删除已完成任务的临时分轨文件",
                    icon = {
                        Icon(
                            Icons.Outlined.CleaningServices,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                    },
                    accent = MaterialTheme.colorScheme.secondary,
                    onClick = onClearCache,
                )
                EntryRow(
                    title = "崩溃日志",
                    summary = if (crashLog != null) "有上次闪退记录，点击查看" else "暂无崩溃记录",
                    icon = {
                        Icon(
                            Icons.Outlined.BugReport,
                            contentDescription = null,
                            tint = if (crashLog != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    accent = if (crashLog != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = { if (crashLog != null) showCrashDialog = true },
                )
            }
        }

        // ── 关于 ──
        item { SectionTitle("关于") }
        item {
            SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
                EntryRow(
                    title = "Daijin 人声分离",
                    summary = "本地离线人声分离 · ONNX Runtime",
                    endText = versionName,
                    icon = {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                    },
                    accent = MaterialTheme.colorScheme.tertiary,
                )
                EntryRow(
                    title = "GitHub 源站",
                    summary = "源码、Release 与问题反馈",
                    endText = "↗",
                    icon = {
                        Icon(
                            Icons.Outlined.Code,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse("https://github.com/Daijincy/DaijinVoiceExtraction"),
                                ),
                            )
                        }
                    },
                )
                EntryRow(
                    title = "官网",
                    summary = "功能介绍与安装指南",
                    endText = "↗",
                    icon = {
                        Icon(
                            Icons.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                    },
                    accent = MaterialTheme.colorScheme.secondary,
                    onClick = {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse("https://daijincy.github.io/DaijinVoiceExtraction/"),
                                ),
                            )
                        }
                    },
                )
            }
        }
    }

    if (showCrashDialog && crashLog != null) {
        AlertDialog(
            onDismissRequest = { showCrashDialog = false },
            title = { Text("上次崩溃日志") },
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
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    clipboard.setPrimaryClip(
                        android.content.ClipData.newPlainText("crash", crashLog),
                    )
                    showCrashDialog = false
                }) { Text("复制") }
            },
            dismissButton = {
                TextButton(onClick = {
                    onClearCrashLog()
                    showCrashDialog = false
                }) { Text("清除") }
            },
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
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
        androidx.compose.foundation.layout.FlowRow(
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
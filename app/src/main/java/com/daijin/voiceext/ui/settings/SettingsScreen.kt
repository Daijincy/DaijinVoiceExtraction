package com.daijin.voiceext.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.ui.EntryIconTile
import com.daijin.voiceext.core.ui.EntryRow
import com.daijin.voiceext.core.ui.LargeTitle
import com.daijin.voiceext.core.ui.OptionChip
import com.daijin.voiceext.core.ui.SectionTitle
import com.daijin.voiceext.core.ui.SettingsGroupCard
import com.daijin.voiceext.core.ui.SwitchRow
import com.daijin.voiceext.data.AppSettings

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onTheme: (Int) -> Unit,
    onHaptic: (Boolean) -> Unit,
    onThreads: (Int) -> Unit,
    onOverlap: (Int) -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item { LargeTitle("设置") }

        // ── 外观 ──
        item { SectionTitle("外观") }
        item {
            SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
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
            }
        }

        // ── 分离引擎 ──
        item { SectionTitle("分离引擎") }
        item {
            SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
                ChipGroup(
                    title = "推理线程",
                    summary = "天玑 700 建议 2 线程，插电可试 3~4",
                    labels = listOf("2 线程", "3 线程", "4 线程"),
                    selected = settings.threads - 2,
                    onSelect = { onThreads(it + 2) },
                )
                ChipGroup(
                    title = "块间重叠",
                    summary = "重叠越大接缝越少，耗时越长",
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
            }
        }

        // ── 关于 ──
        item { SectionTitle("关于") }
        item {
            SettingsGroupCard(Modifier.padding(horizontal = 16.dp)) {
                EntryRow(
                    title = "DaijinVoiceExtraction",
                    summary = "本地离线人声分离 · ONNX Runtime",
                    endText = "0.2.0",
                    icon = {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                    },
                    accent = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
    }
}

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
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
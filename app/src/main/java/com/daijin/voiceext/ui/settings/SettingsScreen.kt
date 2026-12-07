package com.daijin.voiceext.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.SettingsEthernet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.ui.EntryIconTile
import com.daijin.voiceext.core.ui.EntryRow
import com.daijin.voiceext.core.ui.OptionChip
import com.daijin.voiceext.core.ui.SectionTitle
import com.daijin.voiceext.core.ui.SettingsGroupCard
import com.daijin.voiceext.core.ui.SwitchRow

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    var haptic by remember { mutableStateOf(true) }
    var themeMode by remember { mutableIntStateOf(0) } // 0 跟随 1 浅 2 深
    var threads by remember { mutableIntStateOf(2) }
    var overlap by remember { mutableIntStateOf(1) }
    var exportFormat by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item {
            Text(
                text = "设置",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
            )
        }

        // ── 外观 ──
        item { SectionTitle("外观") }
        item {
            SettingsGroupCard {
                SwitchRow(
                    title = "触感反馈",
                    summary = "点击与完成任务时的轻震动",
                    checked = haptic,
                    onCheckedChange = { haptic = it },
                )
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = "主题模式",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    androidx.compose.foundation.layout.Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 10.dp),
                    ) {
                        listOf("跟随系统", "浅色", "深色").forEachIndexed { i, label ->
                            OptionChip(label = label, selected = themeMode == i, onClick = { themeMode = i })
                        }
                    }
                }
            }
        }

        // ── 分离默认 ──
        item { SectionTitle("分离默认") }
        item {
            SettingsGroupCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = "推理线程",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    androidx.compose.foundation.layout.Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 10.dp),
                    ) {
                        listOf(2, 3, 4).forEach { n ->
                            OptionChip(label = "$n 线程", selected = threads == n, onClick = { threads = n })
                        }
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = "块间重叠",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    androidx.compose.foundation.layout.Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 10.dp),
                    ) {
                        listOf("紧凑", "均衡", "宽松").forEachIndexed { i, label ->
                            OptionChip(label = label, selected = overlap == i, onClick = { overlap = i })
                        }
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = "导出格式",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    androidx.compose.foundation.layout.Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 10.dp),
                    ) {
                        listOf("WAV", "FLAC", "M4A").forEachIndexed { i, label ->
                            OptionChip(label = label, selected = exportFormat == i, onClick = { exportFormat = i })
                        }
                    }
                }
            }
        }

        // ── 模型管理 ──
        item { SectionTitle("模型管理") }
        item {
            SettingsGroupCard {
                EntryRow(
                    title = "已下载模型",
                    summary = "查看权重体积与校验状态",
                    icon = { EntryIconTile(MaterialTheme.colorScheme.primary) {
                        androidx.compose.material3.Icon(
                            Icons.Outlined.Download, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    } },
                    onClick = { /* TODO: 模型管理页 */ },
                )
                EntryRow(
                    title = "清理缓存",
                    summary = "删除临时分块与中间文件",
                    icon = { EntryIconTile(MaterialTheme.colorScheme.secondary) {
                        androidx.compose.material3.Icon(
                            Icons.Outlined.SettingsEthernet, contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                    } },
                    onClick = { /* TODO: 清理 */ },
                )
            }
        }

        // ── 关于 ──
        item { SectionTitle("关于") }
        item {
            SettingsGroupCard {
                EntryRow(
                    title = "DaijinVoiceExtraction",
                    summary = "本地离线人声分离",
                    endText = "0.1.0",
                    icon = { EntryIconTile(MaterialTheme.colorScheme.tertiary) {
                        androidx.compose.material3.Icon(
                            Icons.Outlined.Info, contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                    } },
                    onClick = { /* TODO: 关于页 */ },
                )
            }
        }
    }
}

package com.daijin.voiceext.ui.job

import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.model.AudioSource
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.ui.OptionChip
import com.daijin.voiceext.core.ui.SectionTitle
import com.daijin.voiceext.core.ui.SettingsGroupCard
import com.daijin.voiceext.data.ModelStore

/**
 * 新建任务弹窗（对标参考 AddEditCourseBottomSheet：
 * 标题居中、左✕右✓、分组白卡表单）。
 * v0.8：音频可重命名；裁剪片段可试听选段。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewJobSheet(
    audio: AudioSource?,
    selectedModelId: String,
    modelStates: Map<String, ModelStore.State>,
    onSelectModel: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (Float, Float) -> Unit,
    onRename: (String) -> Unit = {},
) {
    val selectedReady = modelStates[selectedModelId]?.status == ModelStore.Status.READY
    val canStart = audio != null && selectedReady
    // 裁剪窗口：默认整段，拖动两端只处理其中一段
    val fullDur = (audio?.durationSec ?: 0f).let { if (it > 0.1f) it else 1f }
    var range by remember(audio?.uri) { mutableStateOf(0f..fullDur) }
    val trimStart = range.start
    val trimEnd = if (range.endInclusive >= fullDur - 0.01f) 0f else range.endInclusive

    // ── 重命名 ──
    var showRename by remember { mutableStateOf(false) }
    var renameText by remember(audio?.uri) { mutableStateOf(audio?.displayName ?: "") }

    // ── 试听选段 ──
    val context = LocalContext.current
    val player = remember { MediaPlayer() }
    val stopHandler = remember { Handler(Looper.getMainLooper()) }
    var previewing by remember { mutableStateOf(false) }
    fun stopPreview() {
        stopHandler.removeCallbacksAndMessages(null)
        runCatching { player.stop() }
        previewing = false
    }
    DisposableEffect(Unit) {
        onDispose {
            stopHandler.removeCallbacksAndMessages(null)
            runCatching { player.stop() }
            player.release()
        }
    }
    fun startPreview() {
        val a = audio ?: return
        runCatching {
            stopHandler.removeCallbacksAndMessages(null)
            player.reset()
            player.setDataSource(context, a.uri)
            player.prepare()
            player.seekTo((range.start * 1000).toInt())
            player.start()
            previewing = true
            val durMs = ((range.endInclusive - range.start) * 1000).toLong().coerceAtLeast(200L)
            stopHandler.postDelayed({
                runCatching { player.pause() }
                previewing = false
            }, durMs)
        }.onFailure { previewing = false }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            // 标题行：✕ 标题 ✓
            Box(Modifier.fillMaxWidth()) {
                IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Filled.Close, contentDescription = "取消")
                }
                Text(
                    text = "新建分离任务",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.Center),
                )
                IconButton(
                    onClick = { onConfirm(trimStart, trimEnd) },
                    enabled = canStart,
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "开始",
                        tint = if (canStart) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    )
                }
            }

            SectionTitle("音频")
            SettingsGroupCard {
                Row(
                    Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = audio?.displayName ?: "未选择",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = audio?.let { a ->
                                val dur = if (a.durationSec > 0) {
                                    val m = (a.durationSec / 60).toInt()
                                    val s = (a.durationSec % 60).toInt()
                                    "%d:%02d".format(m, s)
                                } else "时长未知"
                                val mb = a.sizeBytes / 1_048_576f
                                "$dur · %.1f MB".format(mb)
                            } ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            renameText = audio?.displayName ?: ""
                            showRename = true
                        },
                        enabled = audio != null,
                    ) {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = "重命名",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SectionTitle("模型")
            SettingsGroupCard {
                Column(Modifier.padding(16.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CatalogModels.all.forEach { spec ->
                            val ready = modelStates[spec.id]?.status == ModelStore.Status.READY
                            Box(Modifier.alpha(if (ready) 1f else 0.45f)) {
                                OptionChip(
                                    label = shortName(spec.displayName),
                                    selected = selectedModelId == spec.id,
                                    onClick = { if (ready) onSelectModel(spec.id) },
                                )
                            }
                        }
                    }
                    val hint = when {
                        selectedReady -> CatalogModels.byId(selectedModelId)?.description ?: ""
                        else -> "该模型未就绪：请先到「模型库」下载或导入权重"
                    }
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selectedReady) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }

            SectionTitle("裁剪片段")
            SettingsGroupCard {
                val dur = fullDur
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "起 ${fmtClock(range.start)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "止 ${fmtClock(range.endInclusive)} · 共 ${fmtClock(range.endInclusive - range.start)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    RangeSlider(
                        value = range,
                        onValueChange = { r ->
                            val minSpan = minOf(1f, dur / 10f)
                            if (r.endInclusive - r.start >= minSpan) {
                                if (previewing) stopPreview()
                                range = r
                            }
                        },
                        valueRange = 0f..dur,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (range.start <= 0.01f && range.endInclusive >= dur - 0.01f) {
                                "当前保留整段，拖动两端可只分离其中一段。"
                            } else {
                                "只处理框选的 ${fmtClock(range.endInclusive - range.start)}，能显著省内存。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { if (previewing) stopPreview() else startPreview() },
                            enabled = audio != null,
                        ) {
                            Icon(
                                imageVector = if (previewing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (previewing) "停止试听" else "试听选段",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            SectionTitle("输出")
            SettingsGroupCard {
                Text(
                    text = "WAV · 44.1kHz · 16bit 立体声 · 完成后试听并导出",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }

            Button(
                onClick = { onConfirm(trimStart, trimEnd) },
                enabled = canStart,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
            ) {
                Text(
                    text = if (selectedReady) "开始分离" else "模型未就绪",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
        }
    }

    if (showRename) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("重命名音频") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("显示名称") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRename(renameText)
                    showRename = false
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) { Text("取消") }
            },
        )
    }
}

private fun fmtClock(sec: Float): String {
    val total = sec.coerceAtLeast(0f).toInt()
    return "%d:%02d".format(total / 60, total % 60)
}

private fun shortName(display: String): String = when {
    display.contains("HQ 3") -> "MDX HQ3"
    display.contains("RoFormer") -> "RoFormer 4s"
    display.contains("htdemucs") -> "htdemucs-6s"
    else -> display
}

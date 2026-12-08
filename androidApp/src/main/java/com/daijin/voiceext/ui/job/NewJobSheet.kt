package com.daijin.voiceext.ui.job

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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RangeSlider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
) {
    val selectedReady = modelStates[selectedModelId]?.status == ModelStore.Status.READY
    val canStart = audio != null && selectedReady
    // 裁剪窗口：默认整段，拖动两端只处理其中一段
    val fullDur = (audio?.durationSec ?: 0f).let { if (it > 0.1f) it else 1f }
    var range by remember(audio?.uri) { mutableStateOf(0f..fullDur) }
    val trimStart = range.start
    val trimEnd = if (range.endInclusive >= fullDur - 0.01f) 0f else range.endInclusive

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
                Column(Modifier.padding(16.dp)) {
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
                            if (r.endInclusive - r.start >= minSpan) range = r
                        },
                        valueRange = 0f..dur,
                    )
                    Text(
                        text = if (range.start <= 0.01f && range.endInclusive >= dur - 0.01f) {
                            "当前保留整段，拖动两端可只分离其中一段。"
                        } else {
                            "只处理框选的 ${fmtClock(range.endInclusive - range.start)}，能显著省内存。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
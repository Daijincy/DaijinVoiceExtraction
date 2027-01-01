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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.model.AudioSource
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.ui.AppHaptics
import com.daijin.voiceext.core.ui.L
import com.daijin.voiceext.core.ui.Motion
import com.daijin.voiceext.core.ui.OptionChip
import com.daijin.voiceext.core.ui.RenameTextField
import com.daijin.voiceext.core.ui.SectionTitle
import com.daijin.voiceext.core.ui.SettingsGroupCard
import com.daijin.voiceext.core.ui.fmtBytes
import com.daijin.voiceext.core.ui.fmtClock
import com.daijin.voiceext.core.ui.fmtDuration
import com.daijin.voiceext.data.ModelStore
import com.daijin.voiceext.platform.HapticKind
import com.daijin.voiceext.platform.PlatformPlayer
import kotlinx.coroutines.delay

/**
 * 新建任务弹窗（对标参考 AddEditCourseBottomSheet：
 * 标题居中、左✕右✓、分组白卡表单）。
 * 音频可重命名；时长已知时可裁剪并试听选段，时长未知时隐藏假滑块直接整段处理。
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
    val durationKnown = (audio?.durationSec ?: 0f) > 0.1f
    val fullDur = (audio?.durationSec ?: 0f).let { if (it > 0.1f) it else 1f }
    var range by remember(audio?.path) { mutableStateOf(0f..fullDur) }
    val trimStart = if (durationKnown) range.start else 0f
    val trimEnd = if (durationKnown && range.endInclusive < fullDur - 0.01f) range.endInclusive else 0f

    // ── 重命名 ──
    var showRename by remember { mutableStateOf(false) }
    var renameText by remember(audio?.path) { mutableStateOf(audio?.displayName ?: "") }
    val renameFocus = remember { FocusRequester() }
    LaunchedEffect(showRename) {
        if (showRename) {
            delay(150)
            runCatching { renameFocus.requestFocus() }
        }
    }

    // ── 试听选段 ──
    val player = remember { PlatformPlayer() }
    var previewing by remember { mutableStateOf(false) }
    fun stopPreview() {
        runCatching { player.stop() }
        previewing = false
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { player.stop() }
            player.release()
        }
    }
    fun startPreview() {
        val a = audio ?: return
        val ok = runCatching {
            if (!player.load(a.path)) error("load failed")
            player.seekTo((range.start * 1000).toInt())
            player.play()
        }.isSuccess
        previewing = ok
        if (!ok) AppHaptics.notify(com.daijin.voiceext.platform.HapticNotify.ERROR)
    }
    // 试听只播框选那一段：按播放器真实位置判断是否到点，避免延时与解码启动误差
    LaunchedEffect(previewing, range) {
        if (!previewing) return@LaunchedEffect
        val endMs = (range.endInclusive * 1000).toInt()
        while (previewing) {
            delay(50)
            val pos = runCatching { player.currentPositionMs() }.getOrDefault(0)
            if (pos >= endMs && endMs > 0) {
                runCatching { player.pause() }
                previewing = false
            }
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background,
        // 底层页面此时由 ElasticUnderlay 负责模糊/压暗，这里只留很轻的遮罩
        scrimColor = Color.Black.copy(alpha = 0.10f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            // 标题行：✕ 标题 ✓
            Box(Modifier.fillMaxWidth()) {
                IconButton(
                    onClick = {
                        AppHaptics.impact(HapticKind.LIGHT)
                        onDismiss()
                    },
                    modifier = Modifier.align(Alignment.CenterStart),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = L("取消", "取消", "キャンセル", "Cancel"))
                }
                Text(
                    text = L("新建分离任务", "新增分離任務", "分離タスクを作成", "New separation job"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.Center),
                )
                IconButton(
                    onClick = {
                        if (canStart) {
                            AppHaptics.impact(HapticKind.MEDIUM)
                            onConfirm(trimStart, trimEnd)
                        }
                    },
                    enabled = canStart,
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = L("开始", "開始", "開始", "Start"),
                        tint = if (canStart) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    )
                }
            }

            SectionTitle(L("音频", "音訊", "音声", "Audio"))
            SettingsGroupCard {
                Row(
                    Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = audio?.displayName ?: L("未选择", "未選擇", "未選択", "None"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        Text(
                            text = audio?.let { a ->
                                val dur = if (durationKnown) fmtDuration(a.durationSec)
                                else L("时长未知", "時長未知", "長さ不明", "Length unknown")
                                val size = fmtBytes(a.sizeBytes)
                                "$dur · $size"
                            } ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            AppHaptics.impact(HapticKind.LIGHT)
                            renameText = audio?.displayName ?: ""
                            showRename = true
                        },
                        enabled = audio != null,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = L("重命名", "重新命名", "名前を変更", "Rename"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SectionTitle(L("模型", "模型", "モデル", "Model"))
            SettingsGroupCard {
                Column(Modifier.padding(16.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CatalogModels.visible.forEach { spec ->
                            val ready = modelStates[spec.id]?.status == ModelStore.Status.READY
                            Box(Modifier.alpha(if (ready) 1f else 0.45f)) {
                                OptionChip(
                                    label = shortName(spec.displayName),
                                    selected = selectedModelId == spec.id,
                                    onClick = { onSelectModel(spec.id) },
                                )
                            }
                        }
                    }
                    val hint = when {
                        selectedReady -> CatalogModels.visibleById(selectedModelId)?.description ?: ""
                        else -> L("该模型未就绪：请先到「模型库」下载", "該模型未就緒：請先到「模型庫」下載", "このモデルは未準備：先に「モデル」でダウンロードしてください", "Model not ready: download it in Models first")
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

            SectionTitle(L("裁剪片段", "裁切片段", "トリミング", "Trim"))
            SettingsGroupCard {
                val dur = fullDur
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (!durationKnown) {
                        Text(
                            text = L("无法读取该文件时长，将按整段处理。", "無法讀取該檔案時長，將按整段處理。", "長さを取得できないため、全体を処理します。", "Length unavailable; the whole file will be processed."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = L("起 ${fmtClock(range.start)}", "起 ${fmtClock(range.start)}", "開始 ${fmtClock(range.start)}", "From ${fmtClock(range.start)}"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = L("止 ${fmtClock(range.endInclusive)} · 共 ${fmtClock(range.endInclusive - range.start)}", "止 ${fmtClock(range.endInclusive)} · 共 ${fmtClock(range.endInclusive - range.start)}", "終了 ${fmtClock(range.endInclusive)} · 計 ${fmtClock(range.endInclusive - range.start)}", "To ${fmtClock(range.endInclusive)} · ${fmtClock(range.endInclusive - range.start)} long"),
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
                                    L("当前保留整段，拖动两端可只分离其中一段。", "目前保留整段，拖動兩端可只分離其中一段。", "現在は全体を処理。両端をドラッグすると一部だけ分離できます。", "Whole file selected; drag either end to process only a section.")
                                } else {
                                    L("只处理框选的 ${fmtClock(range.endInclusive - range.start)}，能显著省内存。", "只處理框選的 ${fmtClock(range.endInclusive - range.start)}，能顯著省記憶體。", "選択した ${fmtClock(range.endInclusive - range.start)} のみ処理し、メモリを節約します。", "Only ${fmtClock(range.endInclusive - range.start)} selected; saves memory.")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    AppHaptics.impact(HapticKind.LIGHT)
                                    if (previewing) stopPreview() else startPreview()
                                },
                                enabled = audio != null,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Icon(
                                    imageVector = if (previewing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (previewing) L("停止试听", "停止試聽", "試聴停止", "Stop preview") else L("试听选段", "試聽選段", "試聴", "Preview selection"),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            SectionTitle(L("输出", "輸出", "出力", "Output"))
            SettingsGroupCard {
                Text(
                    text = L("WAV · 44.1kHz · 16bit 立体声 · 完成后试听并导出", "WAV · 44.1kHz · 16bit 立體聲 · 完成後試聽並匯出", "WAV · 44.1kHz · 16bit ステレオ · 完了後に試聴・書き出し", "WAV · 44.1 kHz · 16-bit stereo · audition & export after completion"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }

            Button(
                onClick = {
                    AppHaptics.impact(HapticKind.MEDIUM)
                    onConfirm(trimStart, trimEnd)
                },
                enabled = canStart,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
            ) {
                Text(
                    text = if (selectedReady) L("开始分离", "開始分離", "分離を開始", "Start separation") else L("模型未就绪", "模型未就緒", "モデル未準備", "Model not ready"),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
        }
    }

    if (showRename) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text(L("重命名音频", "重新命名音訊", "音声名を変更", "Rename audio")) },
            text = {
                RenameTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(80) },
                    label = L("显示名称", "顯示名稱", "表示名", "Display name"),
                    focusRequester = renameFocus,
                    onDone = {
                        onRename(renameText)
                        showRename = false
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRename(renameText)
                    showRename = false
                }) { Text(L("保存", "儲存", "保存", "Save")) }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) { Text(L("取消", "取消", "キャンセル", "Cancel")) }
            },
        )
    }
}

private fun shortName(display: String): String = when {
    display.contains("HQ 3") -> "MDX HQ3"
    display.contains("RoFormer") -> "RoFormer 4s"
    display.contains("htdemucs") -> "htdemucs-6s"
    else -> display
}

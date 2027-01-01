package com.daijin.voiceext.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.theme.StemInstrumental
import com.daijin.voiceext.core.theme.StemVocals
import com.daijin.voiceext.core.ui.AppHaptics
import com.daijin.voiceext.core.ui.L
import com.daijin.voiceext.core.ui.LargeTitle
import com.daijin.voiceext.core.ui.LocalReduceMotion
import com.daijin.voiceext.core.ui.Motion
import com.daijin.voiceext.core.ui.SectionTitle
import com.daijin.voiceext.core.ui.StatusChip
import com.daijin.voiceext.core.ui.formatShortDateTime
import com.daijin.voiceext.core.ui.miuixClickable
import com.haooz.chedule.ui.utils.isIosPlatform
import com.daijin.voiceext.platform.HapticKind

@Composable
fun HomeScreen(
    jobs: List<SeparationJob>,
    onImportClick: () -> Unit,
    onOpenJob: (String) -> Unit,
    onDeleteJob: (String) -> Unit,
    onOpenSettings: () -> Unit,
    reselectTick: Int,
    modifier: Modifier = Modifier,
    queueOrder: List<String> = emptyList(),
    queuePaused: Boolean = false,
    onToggleQueuePause: () -> Unit = {},
    onMoveQueued: (String, Int) -> Unit = { _, _ -> },
) {
    val reduceMotion = LocalReduceMotion.current
    val listState = rememberLazyListState()

    // 再点当前底栏 tab → 平滑回到顶部
    LaunchedEffect(reselectTick) {
        if (reselectTick > 0) listState.animateScrollToItem(0)
    }

    // 首帧入场：主卡相对标题错峰 60ms 淡入 + 上移
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    // 新任务在前，稳定 key；排队中的任务按显式队列顺序排在前方，方便上下调整执行次序
    val sortedJobs = remember(jobs, queueOrder) {
        val orderIndex = queueOrder.withIndex().associate { it.value to it.index }
        jobs.sortedWith(
            compareBy<SeparationJob> { if (it.status == JobStatus.QUEUED) 0 else 1 }
                .thenBy { if (it.status == JobStatus.QUEUED) (orderIndex[it.id] ?: Int.MAX_VALUE) else 0 }
                .thenByDescending { it.createdAt }
        )
    }
    val queuedJobs = remember(sortedJobs) { sortedJobs.filter { it.status == JobStatus.QUEUED } }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item(key = "header") {
            Box(Modifier.fillMaxWidth()) {
                LargeTitle(
                    title = L("分离", "分離", "分離", "Separate"),
                    subtitle = if (isIosPlatform) {
                        L("本地离线 · Core ML · 音频 / 视频", "本機離線 · Core ML · 音訊 / 影片", "ローカル実行 · Core ML · 音声 / 動画", "On-device · Core ML · Audio / Video")
                    } else {
                        L(
                            "本地离线 · ${CatalogModels.visible.size} 模型 · 音频视频都能来",
                            "本機離線 · ${CatalogModels.visible.size} 模型 · 音訊影片都可以",
                            "ローカル実行 · ${CatalogModels.visible.size} モデル · 音声/動画対応",
                            "On-device · ${CatalogModels.visible.size} models · Audio & video",
                        )
                    },
                    listState = listState,
                )
                IconButton(
                    onClick = {
                        AppHaptics.impact(HapticKind.LIGHT)
                        onOpenSettings()
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 12.dp, top = 18.dp),
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = L("设置", "設定", "設定", "Settings"))
                }
            }
        }

        item(key = "import") {
            AnimatedVisibility(
                visible = entered,
                enter = if (reduceMotion) fadeIn(tween(0))
                else fadeIn(tween(Motion.EMPHASIZED_MS)) + slideInVertically(Motion.softSpring()) { it / 6 },
            ) {
                ImportCard(onClick = onImportClick)
            }
        }

        if (sortedJobs.isEmpty()) {
            item(key = "empty") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 56.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val breathe by rememberInfiniteFloat(1f, 1.05f)
                        Icon(
                            Icons.Outlined.Inbox,
                            contentDescription = null,
                            modifier = Modifier
                                .size(52.dp)
                                .graphicsLayer {
                                    scaleX = if (reduceMotion) 1f else breathe
                                    scaleY = if (reduceMotion) 1f else breathe
                                },
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                        Text(
                            L("还没有分离记录", "還沒有分離記錄", "まだ記録がありません", "No separations yet"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        Text(
                            L("导入一段音频或视频，人声与伴奏一次分开", "匯入一段音訊或影片，人聲與伴奏一次分開", "音声または動画を読み込み、ボーカルと伴奏を一度に分離", "Import audio or video to split vocals and instrumental in one pass"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        TextButton(
                            onClick = {
                                AppHaptics.impact()
                                onImportClick()
                            },
                            modifier = Modifier.padding(top = 6.dp),
                        ) {
                            Text(L("导入音频", "匯入音訊", "音声を読み込む", "Import audio"))
                        }
                    }
                }
            }
        } else {
            if (queuedJobs.isNotEmpty()) {
                item(key = "queue_bar") {
                    QueueBar(
                        count = queuedJobs.size,
                        paused = queuePaused,
                        remainingSec = queuedJobs.sumOf { 0.0 }.toFloat(),
                        onToggle = onToggleQueuePause,
                    )
                }
            }
            item(key = "section") { SectionTitle(L("任务 · ${sortedJobs.size}", "任務 · ${sortedJobs.size}", "タスク · ${sortedJobs.size}", "Jobs · ${sortedJobs.size}")) }
            items(sortedJobs.size, key = { sortedJobs[it].id }) { index ->
                val job = sortedJobs[index]
                val qIdx = queuedJobs.indexOfFirst { it.id == job.id }
                JobCard(
                    job = job,
                    onClick = { onOpenJob(job.id) },
                    onDelete = { onDeleteJob(job.id) },
                    queueIndex = if (qIdx >= 0) qIdx else null,
                    canMoveUp = qIdx > 0,
                    canMoveDown = qIdx in 0 until queuedJobs.size - 1,
                    onMoveUp = { onMoveQueued(job.id, -1) },
                    onMoveDown = { onMoveQueued(job.id, 1) },
                    modifier = Modifier
                        .animateItem(
                            fadeInSpec = tween(Motion.STANDARD_MS),
                            fadeOutSpec = tween(Motion.QUICK_MS),
                            placementSpec = Motion.softSpring(),
                        )
                        .padding(horizontal = 16.dp, vertical = 5.dp),
                )
            }
        }
    }
}

/** 可见队列条：排队数量 + 暂停/继续。当前处理中任务跑完后才领取下一个，所以叫「暂停队列」。 */
@Composable
private fun QueueBar(
    count: Int,
    paused: Boolean,
    remainingSec: Float,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (paused) Icons.Outlined.PauseCircleOutline else Icons.Outlined.GraphicEq,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = if (paused) L("队列已暂停 · $count 个等待", "佇列已暫停 · $count 個等待", "キュー一時停止中 · $count 件待機", "Queue paused · $count waiting")
                else L("队列中 · $count 个任务", "佇列中 · $count 個任務", "キュー · $count 件", "Queued · $count tasks"),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (paused) L("恢复后按顺序继续", "恢復後依序繼續", "再開すると順番に再開", "Resumes in order")
                else L("自动串行处理 · 可上下调整顺序", "自動序列處理 · 可上下調整順序", "順番に自動処理 · 上下で並べ替え", "Runs one by one · reorder anytime"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = {
            AppHaptics.impact(HapticKind.LIGHT)
            onToggle()
        }) {
            Text(
                if (paused) L("继续", "繼續", "再開", "Resume") else L("暂停", "暫停", "一時停止", "Pause"),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun rememberInfiniteFloat(min: Float, max: Float): androidx.compose.runtime.State<Float> {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "breathe")
    return transition.animateFloat(
        initialValue = min,
        targetValue = max,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animationSpec = tween(2400, easing = Motion.standardEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "breatheValue",
    )
}

@Composable
private fun ImportCard(onClick: () -> Unit) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val highlight by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(Motion.QUICK_MS),
        label = "cardHighlight",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = Motion.fastSpring(),
        label = "cardScale",
    )
    val start = if (dark) MaterialTheme.colorScheme.primary.copy(alpha = 0.92f) else MaterialTheme.colorScheme.primary
    val end = if (dark) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.92f) else MaterialTheme.colorScheme.tertiary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(start, end)))
            .clickable(interactionSource = interaction, indication = null) {
                AppHaptics.impact(HapticKind.MEDIUM)
                onClick()
            },
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Add,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(34.dp),
            )
            Column(Modifier.padding(start = 16.dp)) {
                Text(
                    L("导入音频或视频", "匯入音訊或影片", "音声・動画を読み込む", "Import audio or video"),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
                Text(
                    L("MP3 FLAC M4A WAV · MP4 MOV，视频自动取音轨", "MP3 FLAC M4A WAV · MP4 MOV，影片自動取音軌", "MP3 FLAC M4A WAV · MP4 MOV（動画は音声トラックを自動抽出）", "MP3 FLAC M4A WAV · MP4 MOV, audio track extracted automatically"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
        // 按压高光层
        if (highlight > 0.01f) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(Color.White.copy(alpha = 0.12f * highlight)),
            )
        }
    }
}

@Composable
private fun JobCard(
    job: SeparationJob,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    queueIndex: Int? = null,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
) {
    val model = CatalogModels.byId(job.modelId)
    val (statusText, statusColor) = when (job.status) {
        JobStatus.QUEUED -> L("排队中", "排隊中", "待機中", "Queued") to MaterialTheme.colorScheme.onSurfaceVariant
        JobStatus.PROCESSING -> L("处理中", "處理中", "処理中", "Processing") to MaterialTheme.colorScheme.primary
        JobStatus.DONE -> L("已完成", "已完成", "完了", "Done") to StemVocals
        JobStatus.FAILED -> L("失败", "失敗", "失敗", "Failed") to MaterialTheme.colorScheme.error
        JobStatus.CANCELED -> L("已取消", "已取消", "キャンセル", "Canceled") to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val chipColor by animateColorAsState(statusColor, tween(Motion.STANDARD_MS), label = "chipColor")
    val timeText = remember(job.createdAt) { formatShortDateTime(job.createdAt) }
    val animatedProgress by animateFloatAsState(
        targetValue = job.progress.coerceIn(0f, 1f),
        animationSpec = Motion.softSpring(),
        label = "jobProgress",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .miuixClickable(
                shape = RoundedCornerShape(24.dp),
                enabled = job.status != JobStatus.QUEUED,
                onClick = onClick,
            )
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = job.audio.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                AnimatedContent(targetState = statusText, label = "statusText") { text ->
                    StatusChip(text, chipColor)
                }
                if (queueIndex != null && onMoveUp != null && onMoveDown != null) {
                    // 队列重排：上移 / 下移（置灰到边界）
                    IconButton(
                        onClick = onMoveUp,
                        enabled = canMoveUp,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            Icons.Outlined.KeyboardArrowUp,
                            contentDescription = L("上移", "上移", "上へ", "Move up"),
                            tint = if (canMoveUp) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = canMoveDown,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            Icons.Outlined.KeyboardArrowDown,
                            contentDescription = L("下移", "下移", "下へ", "Move down"),
                            tint = if (canMoveDown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = L("删除任务", "刪除任務", "タスクを削除", "Delete task"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
            Text(
                text = "${model?.displayName ?: job.modelId} · $timeText",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 10.dp, top = 2.dp),
            )
            when (job.status) {
                JobStatus.PROCESSING, JobStatus.QUEUED -> {
                    if (job.status == JobStatus.QUEUED) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, end = 10.dp),
                            strokeCap = StrokeCap.Round,
                            trackColor = MaterialTheme.colorScheme.surfaceContainer,
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, end = 10.dp),
                            strokeCap = StrokeCap.Round,
                            trackColor = MaterialTheme.colorScheme.surfaceContainer,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = if (job.status == JobStatus.QUEUED && queueIndex != null)
                            L("队列第 ${queueIndex + 1} 位", "佇列第 ${queueIndex + 1} 位", "キュー ${queueIndex + 1} 番目", "Queue position ${queueIndex + 1}")
                        else job.stage.ifEmpty { L("等待调度", "等待排程", "準備中", "Waiting") },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                JobStatus.DONE -> Text(
                    text = L("${job.stems.size} 条分轨 · 点击查看与导出", "${job.stems.size} 條分軌 · 點擊檢視與匯出", "${job.stems.size} トラック · タップで表示・書き出し", "${job.stems.size} stems · tap to view & export"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = StemInstrumental,
                    modifier = Modifier.padding(top = 6.dp),
                )
                JobStatus.FAILED -> Text(
                    text = job.error ?: L("分离失败", "分離失敗", "分離に失敗", "Separation failed"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp, end = 10.dp),
                )
                JobStatus.CANCELED -> Unit
            }
        }
    }
}

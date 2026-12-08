package com.daijin.voiceext.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.ui.LargeTitle
import com.daijin.voiceext.core.ui.SectionTitle
import com.daijin.voiceext.core.ui.StatusChip
import com.daijin.voiceext.core.ui.miuixClickable
import com.daijin.voiceext.core.theme.StemInstrumental
import com.daijin.voiceext.core.theme.StemVocals
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    jobs: List<SeparationJob>,
    onImportClick: () -> Unit,
    onOpenJob: (String) -> Unit,
    onDeleteJob: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            LargeTitle("分离", "本地离线 · 三模型 · 音频视频都能来")
        }

        item {
            // 渐变主操作卡
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .miuixClickable(shape = RoundedCornerShape(24.dp)) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onImportClick()
                    }
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.tertiary,
                            ),
                        ),
                    )
                    .padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Add,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(34.dp),
                    )
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(
                            "导入音频或视频",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                        Text(
                            "MP3 FLAC M4A WAV · MP4 MKV MOV，视频自动取音轨",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }

        if (jobs.isEmpty()) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 72.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Outlined.Inbox,
                            contentDescription = null,
                            modifier = Modifier.size(52.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                        Text(
                            "还没有分离记录",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        Text(
                            "导入一段音频或视频，人声与伴奏一次分开",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        } else {
            item { SectionTitle("任务 · ${jobs.size}") }
            items(jobs.size) { index ->
                val job = jobs[jobs.size - 1 - index] // 新任务在前
                JobCard(
                    job = job,
                    onClick = { onOpenJob(job.id) },
                    onDelete = { onDeleteJob(job.id) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun JobCard(
    job: SeparationJob,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val model = CatalogModels.byId(job.modelId)
    val (statusText, statusColor) = when (job.status) {
        JobStatus.QUEUED -> "排队中" to MaterialTheme.colorScheme.onSurfaceVariant
        JobStatus.PROCESSING -> "处理中" to MaterialTheme.colorScheme.primary
        JobStatus.DONE -> "已完成" to StemVocals
        JobStatus.FAILED -> "失败" to MaterialTheme.colorScheme.error
        JobStatus.CANCELED -> "已取消" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val timeText = remember(job.createdAt) {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(job.createdAt))
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .miuixClickable(
                shape = RoundedCornerShape(24.dp),
                enabled = job.status != JobStatus.QUEUED,
                onClick = onClick,
            )
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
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
                StatusChip(statusText, statusColor)
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "删除任务",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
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
                    LinearProgressIndicator(
                        progress = { job.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, end = 10.dp),
                    )
                    Text(
                        text = job.stage.ifEmpty { "等待调度" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                JobStatus.DONE -> Text(
                    text = "${job.stems.size} 条分轨 · 点击查看与导出",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StemInstrumental,
                    modifier = Modifier.padding(top = 6.dp),
                )
                JobStatus.FAILED -> Text(
                    text = job.error ?: "分离失败",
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
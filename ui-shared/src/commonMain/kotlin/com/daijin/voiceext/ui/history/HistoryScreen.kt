package com.daijin.voiceext.ui.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.ui.AppHaptics
import com.daijin.voiceext.core.ui.L
import com.daijin.voiceext.core.ui.LargeTitle
import com.daijin.voiceext.core.ui.LocalReduceMotion
import com.daijin.voiceext.core.ui.Motion
import com.daijin.voiceext.core.ui.fmtDec
import com.daijin.voiceext.core.ui.fmtDuration
import com.daijin.voiceext.core.ui.formatShortDateTime
import com.daijin.voiceext.core.ui.miuixClickable

/**
 * 历史：每次分离的结果都落盘保留，退出应用后仍能在这里打开。
 */
@Composable
fun HistoryScreen(
    jobs: List<SeparationJob>,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onGoImport: () -> Unit,
    reselectTick: Int,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val reduceMotion = LocalReduceMotion.current
    val sorted = remember(jobs) { jobs.sortedByDescending { it.createdAt } }

    LaunchedEffect(reselectTick) {
        if (reselectTick > 0) listState.animateScrollToItem(0)
    }

    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 120.dp),
    ) {
        item(key = "title") {
            LargeTitle(
                title = L("历史", "歷史", "履歴", "History"),
                subtitle = if (sorted.isEmpty()) {
                    L("还没有分离记录", "還沒有分離記錄", "まだ記録がありません", "No separations yet")
                } else {
                    L("共 ${sorted.size} 条，结果保存在本机", "共 ${sorted.size} 條，結果儲存在本機", "全 ${sorted.size} 件、結果は端末内に保存", "${sorted.size} items, stored on device")
                },
                listState = listState,
            )
        }
        if (sorted.isEmpty()) {
            item(key = "empty") {
                AnimatedVisibility(
                    visible = entered,
                    enter = if (reduceMotion) fadeIn(tween(0))
                    else fadeIn(tween(Motion.EMPHASIZED_MS)) + slideInVertically(Motion.softSpring()) { it / 6 },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Icons.Outlined.History,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                        Text(
                            L("从「分离」页导入音频或视频，处理完就会出现在这里。", "從「分離」頁匯入音訊或影片，處理完就會出現在這裡。", "「分離」画面から音声・動画を読み込むと、完了後にここに表示されます。", "Import audio or video from Separate; finished jobs appear here."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        androidx.compose.material3.TextButton(
                            onClick = onGoImport,
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            Text(L("去导入", "去匯入", "読み込みへ", "Import now"))
                        }
                    }
                }
            }
        } else {
            items(sorted, key = { it.id }) { job ->
                Box(
                    modifier = Modifier
                        .animateItem(
                            fadeInSpec = tween(Motion.STANDARD_MS),
                            fadeOutSpec = tween(Motion.QUICK_MS),
                            placementSpec = Motion.softSpring(),
                        )
                        .padding(horizontal = 16.dp, vertical = 5.dp),
                ) {
                    HistoryCard(job = job, onOpen = onOpen, onDelete = onDelete)
                }
            }
            item(key = "tail") { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun HistoryCard(
    job: SeparationJob,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val done = job.status == JobStatus.DONE
    val statusText = when (job.status) {
        JobStatus.DONE -> job.stems.joinToString(" / ") { it.label }
        JobStatus.FAILED -> L("失败：${job.error ?: L("未知原因", "未知原因", "不明な原因", "unknown")}", "失敗：${job.error ?: "未知原因"}", "失敗：${job.error ?: "不明な原因"}", "Failed: ${job.error ?: "unknown"}")
        JobStatus.CANCELED -> L("已取消", "已取消", "キャンセル", "Canceled")
        JobStatus.QUEUED -> L("排队中", "排隊中", "待機中", "Queued")
        JobStatus.PROCESSING -> L("处理中 ${fmtDec(job.progress * 100f, 0)}%", "處理中 ${fmtDec(job.progress * 100f, 0)}%", "処理中 ${fmtDec(job.progress * 100f, 0)}%", "Processing ${fmtDec(job.progress * 100f, 0)}%")
    }
    val statusColor = when (job.status) {
        JobStatus.FAILED -> MaterialTheme.colorScheme.error
        JobStatus.PROCESSING, JobStatus.QUEUED -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val bits = buildList {
        add(CatalogModels.byId(job.modelId)?.displayName ?: job.modelId)
        add(fmtDuration(job.audio.effectiveDurationSec))
        add(formatShortDateTime(job.createdAt))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .miuixClickable(
                shape = RoundedCornerShape(22.dp),
                enabled = done,
            ) { onOpen(job.id) }
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (job.audio.isVideo) Icons.Outlined.VideoFile else Icons.Outlined.MusicNote,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = job.audio.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = bits.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = statusColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        IconButton(
            onClick = {
                AppHaptics.impact()
                onDelete(job.id)
            },
            modifier = Modifier.size(44.dp),
        ) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = L("删除记录", "刪除記錄", "履歴を削除", "Delete entry"),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

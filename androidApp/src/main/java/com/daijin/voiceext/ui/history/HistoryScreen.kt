package com.daijin.voiceext.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.ui.SoftCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 历史：每次分离的结果都落盘保留，退出应用后仍能在这里打开。
 */
@Composable
fun HistoryScreen(
    jobs: List<SeparationJob>,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sorted = jobs.sortedByDescending { it.createdAt }
    val formatter = remember0()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 20.dp, end = 20.dp, top = 8.dp, bottom = 120.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(bottom = 6.dp)) {
                Text(
                    text = "历史",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (sorted.isEmpty()) "还没有分离记录" else "共 ${sorted.size} 条，结果保存在本机",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (sorted.isEmpty()) {
            item {
                SoftCard {
                    Column(Modifier.padding(20.dp)) {
                        Text("从「分离」页导入音频或视频，处理完就会出现在这里。", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        items(sorted, key = { it.id }) { job ->
            SoftCard(onClick = { if (job.status == JobStatus.DONE) onOpen(job.id) }) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val bits = buildList {
                            add(CatalogModels.byId(job.modelId)?.displayName ?: job.modelId)
                            add(formatDuration(job.audio.effectiveDurationSec))
                            add(formatter.format(Date(job.createdAt)))
                        }
                        Text(
                            text = bits.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        Text(
                            text = when (job.status) {
                                JobStatus.DONE -> job.stems.joinToString(" / ") { it.label }
                                JobStatus.FAILED -> "失败：${job.error ?: "未知原因"}"
                                JobStatus.CANCELED -> "已取消"
                                else -> "${job.stage} ${(job.progress * 100).toInt()}%"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (job.status == JobStatus.DONE) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    IconButton(onClick = { onDelete(job.id) }) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "删除记录",
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun remember0(): SimpleDateFormat =
    androidx.compose.runtime.remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

private fun formatDuration(sec: Float): String {
    val total = sec.toInt().coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

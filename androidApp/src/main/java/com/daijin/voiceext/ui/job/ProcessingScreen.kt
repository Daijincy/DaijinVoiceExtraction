package com.daijin.voiceext.ui.job

import android.os.SystemClock
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.core.model.SeparationJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * 处理中页面。
 * v0.8：进度条不再只在分块边界跳动——以块耗时 EMA 估算的 ETA 为速率，
 * 160ms 心跳在当前块区间内连续推进（封顶在下一块边界前），永远在走；
 * 同时显示「预计剩余」。
 */
@Composable
fun ProcessingScreen(
    job: SeparationJob,
    onCancel: () -> Unit,
) {
    val model = CatalogModels.byId(job.modelId)

    // 连续进度：单调不回退，块边界到来时与真实进度取大
    var display by remember(job.id) { mutableStateOf(job.progress) }
    val chunkT0 = remember(job.chunkDone) { SystemClock.elapsedRealtime() }
    val currentJob by rememberUpdatedState(job)
    val currentT0 by rememberUpdatedState(chunkT0)
    LaunchedEffect(job.id) {
        while (isActive) {
            val j = currentJob
            val target = when {
                j.status != JobStatus.PROCESSING -> j.progress
                j.chunkTotal > 0 && j.etaSec > 0f && j.chunkDone < j.chunkTotal -> {
                    val perChunkMs = (j.etaSec * 1000f) / (j.chunkTotal - j.chunkDone)
                    val elapsed = (SystemClock.elapsedRealtime() - currentT0).toFloat()
                    val frac = (elapsed / perChunkMs.coerceAtLeast(200f)).coerceIn(0f, 0.92f)
                    val span = 0.80f / j.chunkTotal
                    val boundary = 0.08f + span * (j.chunkDone + 1)
                    (0.08f + span * (j.chunkDone + frac)).coerceAtMost(boundary - 0.003f)
                }
                else -> j.progress
            }
            if (j.status != JobStatus.PROCESSING) display = j.progress
            else if (target > display) display = target
            delay(160)
        }
    }

    val pulse = rememberInfiniteTransition(label = "pulse")
    val scale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "scale",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Outlined.GraphicEq,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(64.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
        )
        Text(
            text = job.audio.displayName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            text = model?.displayName ?: job.modelId,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )

        Text(
            text = "${(display * 100).toInt()}%",
            fontSize = 40.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 28.dp),
        )
        LinearProgressIndicator(
            progress = { display.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        )
        Text(
            text = job.stage.ifEmpty { "准备中" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
        if (job.status == JobStatus.PROCESSING && job.etaSec > 0f) {
            Text(
                text = "预计剩余 ${fmtClock(job.etaSec)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier.padding(top = 32.dp),
        ) {
            Text("取消任务")
        }
        Text(
            text = "取消在下一分块边界生效（最长约一块时长）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

private fun fmtClock(sec: Float): String {
    val total = sec.coerceAtLeast(0f).toInt()
    return if (total >= 3600) {
        "%d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
    } else {
        "%d:%02d".format(total / 60, total % 60)
    }
}

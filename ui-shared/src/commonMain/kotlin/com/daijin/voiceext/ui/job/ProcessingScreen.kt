package com.daijin.voiceext.ui.job

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.ui.AppHaptics
import com.daijin.voiceext.core.ui.L
import com.daijin.voiceext.core.ui.LocalReduceMotion
import com.daijin.voiceext.core.ui.fmtClock
import com.daijin.voiceext.core.ui.fmtDec
import com.daijin.voiceext.platform.HapticKind
import com.daijin.voiceext.platform.PlatformClock
import com.haooz.chedule.ui.utils.isIosPlatform
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * 处理中页面：进度条以块耗时 EMA 估算的 ETA 为速率，160ms 心跳在当前块区间内连续推进
 * （封顶在下一块边界前）；同时显示块计数与「预计剩余」。
 */
@Composable
fun ProcessingScreen(
    job: SeparationJob,
    onCancel: () -> Unit,
    keepAliveActive: Boolean = false,
) {
    val model = CatalogModels.byId(job.modelId)
    val reduceMotion = LocalReduceMotion.current

    // 连续进度：单调不回退；ETA 按块起点锚定后随时间实时递减
    var display by remember(job.id) { mutableStateOf(job.progress) }
    var liveEta by remember(job.id) { mutableStateOf(0f) }
    val currentJob by rememberUpdatedState(job)
    LaunchedEffect(job.id) {
        var seenDone = -1
        var etaAtBoundary = 0f
        var t0 = PlatformClock.elapsedRealtimeMs()
        while (isActive) {
            val j = currentJob
            val now = PlatformClock.elapsedRealtimeMs()
            if (j.status != JobStatus.PROCESSING) {
                display = j.progress
                liveEta = 0f
            } else {
                if (j.chunkDone != seenDone) {
                    seenDone = j.chunkDone
                    etaAtBoundary = j.etaSec
                    t0 = now
                }
                val elapsedSec = (now - t0) / 1000f
                liveEta = (etaAtBoundary - elapsedSec).coerceAtLeast(0f)
                val remainChunks = (j.chunkTotal - j.chunkDone).coerceAtLeast(1)
                val perChunkSec = if (etaAtBoundary > 0f) etaAtBoundary / remainChunks else 0f
                val chunkFrac = if (perChunkSec > 0.05f) (elapsedSec / perChunkSec).coerceIn(0f, 0.92f) else 0f
                val target = if (j.chunkTotal > 0) {
                    val span = 0.80f / j.chunkTotal
                    val boundary = 0.08f + span * (j.chunkDone + 1)
                    maxOf(
                        j.progress,
                        (0.08f + span * (j.chunkDone + chunkFrac)).coerceAtMost(boundary - 0.003f),
                    )
                } else {
                    j.progress
                }
                display = maxOf(display, target).coerceAtMost(0.999f)
            }
            delay(160)
        }
    }

    val pulse = rememberInfiniteTransition(label = "pulse")
    val scale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(900, easing = com.daijin.voiceext.core.ui.Motion.standardEasing), RepeatMode.Reverse),
        label = "scale",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(112.dp)
                .background(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(56.dp)
                    .graphicsLayer {
                        val s = if (reduceMotion) 1f else scale
                        scaleX = s
                        scaleY = s
                    },
            )
        }
        Text(
            text = job.audio.displayName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            text = model?.displayName ?: job.modelId,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )

        Text(
            text = "${fmtDec(display * 100f, 0)}%",
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 28.dp),
        )
        LinearProgressIndicator(
            progress = { display.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            strokeCap = StrokeCap.Round,
            trackColor = MaterialTheme.colorScheme.surfaceContainer,
        )
        Text(
            text = job.stage.ifEmpty { L("准备中", "準備中", "準備中", "Preparing") },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 14.dp),
        )
        if (job.status == JobStatus.PROCESSING && job.chunkTotal > 0) {
            Text(
                text = L(
                    "第 ${job.chunkDone + 1} / ${job.chunkTotal} 块",
                    "第 ${job.chunkDone + 1} / ${job.chunkTotal} 塊",
                    "チャンク ${job.chunkDone + 1} / ${job.chunkTotal}",
                    "Chunk ${job.chunkDone + 1} of ${job.chunkTotal}",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (job.status == JobStatus.PROCESSING && liveEta > 0f) {
            Text(
                text = L("预计剩余 ${fmtClock(liveEta)}", "預計剩餘 ${fmtClock(liveEta)}", "残り約 ${fmtClock(liveEta)}", "About ${fmtClock(liveEta)} left"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        OutlinedButton(
            onClick = {
                AppHaptics.impact(HapticKind.LIGHT)
                onCancel()
            },
            modifier = Modifier.padding(top = 32.dp),
        ) {
            Text(L("取消任务", "取消任務", "キャンセル", "Cancel job"))
        }
        Text(
            text = L(
                "取消在下一分块边界生效（最长约一块时长）",
                "取消在下一個分塊邊界生效（最長約一塊時長）",
                "キャンセルは次のチャンク境界で反映されます（最大で1チャンク分）",
                "Cancellation takes effect at the next chunk boundary (at most one chunk).",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 10.dp),
        )
        if (keepAliveActive) {
            Text(
                text = if (isIosPlatform) {
                    L(
                        "已开启后台保活与实时活动：切到后台会在灵动岛/锁屏继续显示进度",
                        "已開啟後台保活與即時動態：切到背景會在動態島/鎖屏繼續顯示進度",
                        "バックグラウンド継続とライブアクティビティが有効：ホームに戻っても Dynamic Island / ロック画面で進捗を表示",
                        "Background keep-alive & Live Activity on: progress stays on the Dynamic Island / Lock Screen",
                    )
                } else {
                    L(
                        "已开启后台保活：切到后台由前台服务继续分离",
                        "已開啟後台保活：切到背景由前景服務繼續分離",
                        "バックグラウンド継続が有効：フォアグラウンドサービスで分離を続行",
                        "Background keep-alive on: a foreground service keeps separating in the background",
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                modifier = Modifier.padding(top = 14.dp),
            )
        }
    }
}

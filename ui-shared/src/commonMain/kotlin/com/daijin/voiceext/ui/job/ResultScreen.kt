package com.daijin.voiceext.ui.job

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemKeys
import com.daijin.voiceext.core.model.StemResult
import com.daijin.voiceext.core.theme.StemInstrumental
import com.daijin.voiceext.core.theme.StemOther
import com.daijin.voiceext.core.theme.StemVocals
import com.daijin.voiceext.core.ui.AppHaptics
import com.daijin.voiceext.core.ui.L
import com.daijin.voiceext.core.ui.LargeTitle
import com.daijin.voiceext.core.ui.Motion
import com.daijin.voiceext.core.ui.RenameTextField
import com.daijin.voiceext.core.ui.fmtDec
import com.daijin.voiceext.platform.HapticKind
import com.daijin.voiceext.platform.HapticNotify
import com.daijin.voiceext.platform.PlatformFs
import com.daijin.voiceext.platform.PlatformPlayer
import com.daijin.voiceext.platform.rememberStemExporter
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun ResultScreen(
    job: SeparationJob,
    onBack: () -> Unit,
    onExported: (Boolean, String) -> Unit,
    onRenameStem: (String, String) -> Unit = { _, _ -> },
) {
    var playingKey by remember { mutableStateOf<String?>(null) }
    var playProgress by remember { mutableFloatStateOf(0f) }
    val player = remember { PlatformPlayer() }
    DisposableEffect(Unit) {
        player.onCompletion = {
            playingKey = null
            playProgress = 0f
        }
        onDispose {
            runCatching { player.stop() }
            player.release()
        }
    }
    // 播放位置轮询：驱动分轨卡片上的细进度条
    LaunchedEffect(playingKey) {
        while (isActive && playingKey != null) {
            val dur = runCatching { player.durationMs() }.getOrDefault(0)
            val pos = runCatching { player.currentPositionMs() }.getOrDefault(0)
            playProgress = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
            delay(100)
        }
    }

    // 导出：系统「另存为」选择器（SAF / UIDocumentPicker）；回调只知道成功与否
    var pendingLabel by remember { mutableStateOf("") }
    val exporter = rememberStemExporter { ok -> onExported(ok, pendingLabel) }

    fun stopPlayback() {
        runCatching { player.stop() }
        playingKey = null
        playProgress = 0f
    }

    fun togglePlay(stem: StemResult) {
        if (playingKey == stem.key) {
            runCatching { player.pause() }
            playingKey = null
        } else {
            runCatching {
                if (!player.load(stem.filePath)) error("cannot load stem")
                player.play()
                playProgress = 0f
                playingKey = stem.key
            }.onFailure {
                playingKey = null
                AppHaptics.notify(HapticNotify.ERROR)
            }
        }
    }

    val baseName = job.audio.displayName.substringBeforeLast('.')

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        AppHaptics.impact(HapticKind.LIGHT)
                        stopPlayback()
                        onBack()
                    },
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(44.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = L("返回", "返回", "戻る", "Back"),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                LargeTitle(
                    title = L("分离完成", "分離完成", "分離完了", "Separation done"),
                    subtitle = job.audio.displayName,
                )
            }
        }
        items(job.stems.size, key = { job.stems[it].key }) { index ->
            val stem = job.stems[index]
            StemCard(
                stem = stem,
                playing = playingKey == stem.key,
                progress = if (playingKey == stem.key) playProgress else 0f,
                onPlay = {
                    AppHaptics.impact(HapticKind.LIGHT)
                    togglePlay(stem)
                },
                onExport = {
                    AppHaptics.impact(HapticKind.LIGHT)
                    pendingLabel = stem.label
                    exporter(stem.filePath, safeFileName("${baseName}_${stem.label}.wav"))
                },
                onRename = { newLabel ->
                    AppHaptics.selection()
                    onRenameStem(stem.key, newLabel)
                },
                modifier = Modifier
                    .animateItem(
                        fadeInSpec = tween(Motion.STANDARD_MS),
                        placementSpec = Motion.softSpring(),
                    )
                    .padding(horizontal = 16.dp),
            )
        }
        item(key = "foot") {
            Text(
                text = L("分轨暂存在应用缓存，导出后才会保存到所选位置；清理缓存会删除未导出的分轨。", "分軌暫存在應用快取，匯出後才會儲存到所選位置；清理快取會刪除未匯出的分軌。", "ステムはアプリのキャッシュに一時保存され、書き出し後に選択先へ保存されます。キャッシュを消去すると未書き出しのステムは削除されます。", "Stems live in app cache until exported; clearing cache removes unexported stems."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun StemCard(
    stem: StemResult,
    playing: Boolean,
    progress: Float,
    onPlay: () -> Unit,
    onExport: () -> Unit,
    onRename: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = stemColor(stem.key)
    val sizeMb = remember(stem.filePath) {
        PlatformFs.size(stem.filePath) / 1_048_576f
    }
    var showRename by remember { mutableStateOf(false) }
    var renameText by remember(stem.key) { mutableStateOf(stem.label) }
    val renameFocus = remember { FocusRequester() }
    LaunchedEffect(showRename) {
        if (showRename) {
            delay(150)
            runCatching { renameFocus.requestFocus() }
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Box(
            Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(tint),
        )
        Column(
            Modifier
                .weight(1f)
                .padding(start = 12.dp),
        ) {
            Text(
                text = stem.label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "WAV · ${fmtDec(sizeMb, 1)} MB",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (playing) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, end = 8.dp),
                    color = tint,
                    trackColor = MaterialTheme.colorScheme.surfaceContainer,
                    strokeCap = StrokeCap.Round,
                )
            }
        }
        IconButton(
            onClick = {
                renameText = stem.label
                showRename = true
            },
            modifier = Modifier.size(44.dp),
        ) {
            Icon(
                Icons.Outlined.Edit,
                contentDescription = L("重命名", "重新命名", "名前を変更", "Rename"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(
            onClick = onPlay,
            modifier = Modifier.size(44.dp),
        ) {
            Icon(
                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playing) L("暂停", "暫停", "一時停止", "Pause") else L("试听", "試聽", "試聴", "Preview"),
                tint = tint,
            )
        }
        IconButton(
            onClick = onExport,
            modifier = Modifier.size(44.dp),
        ) {
            Icon(
                Icons.Outlined.FileDownload,
                contentDescription = L("导出", "匯出", "書き出し", "Export"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (showRename) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text(L("重命名分轨", "重新命名分軌", "ステム名を変更", "Rename stem")) },
            text = {
                RenameTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(60) },
                    label = L("轨名", "軌名", "ステム名", "Stem name"),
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

/** 导出文件名清洗：去掉文件系统非法字符。 */
private fun safeFileName(name: String): String =
    name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "stem.wav" }

private fun stemColor(key: String): Color = when (key) {
    StemKeys.VOCALS -> StemVocals
    StemKeys.INSTRUMENTAL -> StemInstrumental
    else -> StemOther
}

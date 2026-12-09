package com.daijin.voiceext.ui.job

import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemKeys
import com.daijin.voiceext.core.model.StemResult
import com.daijin.voiceext.core.theme.StemInstrumental
import com.daijin.voiceext.core.theme.StemOther
import com.daijin.voiceext.core.theme.StemVocals
import com.daijin.voiceext.core.ui.LargeTitle
import java.io.File

@Composable
fun ResultScreen(
    job: SeparationJob,
    onBack: () -> Unit,
    onExport: (StemResult, android.net.Uri) -> Unit,
    onRenameStem: (String, String) -> Unit = { _, _ -> },
) {
    var playingKey by remember { mutableStateOf<String?>(null) }
    val player = remember { MediaPlayer() }
    DisposableEffect(Unit) {
        player.setOnCompletionListener { playingKey = null }
        onDispose {
            runCatching { player.stop() }
            player.release()
        }
    }

    var pendingExport by remember { mutableStateOf<StemResult?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/wav"),
    ) { uri ->
        val stem = pendingExport
        if (uri != null && stem != null) onExport(stem, uri)
        pendingExport = null
    }

    fun togglePlay(stem: StemResult) {
        if (playingKey == stem.key) {
            runCatching { player.pause() }
            playingKey = null
        } else {
            runCatching {
                player.reset()
                player.setDataSource(stem.filePath)
                player.prepare()
                player.start()
                playingKey = stem.key
            }.onFailure { playingKey = null }
        }
    }

    val baseName = job.audio.displayName.substringBeforeLast('.')

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    runCatching { player.stop() }
                    playingKey = null
                    onBack()
                }) {
                    Icon(
                        Icons.Outlined.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                LargeTitle("分离完成", job.audio.displayName)
            }
        }
        items(job.stems.size) { index ->
            val stem = job.stems[index]
            StemCard(
                stem = stem,
                playing = playingKey == stem.key,
                onPlay = { togglePlay(stem) },
                onExport = {
                    pendingExport = stem
                    exportLauncher.launch(safeFileName("${baseName}_${stem.label}.wav"))
                },
                onRename = { newLabel -> onRenameStem(stem.key, newLabel) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        item {
            Text(
                text = "分轨暂存在应用缓存，导出后才会保存到所选位置；清理缓存会删除未导出的分轨。",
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
    onPlay: () -> Unit,
    onExport: () -> Unit,
    onRename: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = stemColor(stem.key)
    val sizeMb = remember(stem.filePath) {
        File(stem.filePath).length() / 1_048_576f
    }
    var showRename by remember { mutableStateOf(false) }
    var renameText by remember(stem.key) { mutableStateOf(stem.label) }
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
                text = "WAV · %.1f MB".format(sizeMb),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = {
            renameText = stem.label
            showRename = true
        }) {
            Icon(
                Icons.Outlined.Edit,
                contentDescription = "重命名",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onPlay) {
            Icon(
                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "暂停" else "试听",
                tint = tint,
            )
        }
        IconButton(onClick = onExport) {
            Icon(
                Icons.Outlined.FileDownload,
                contentDescription = "导出",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (showRename) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("重命名分轨") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("轨名") },
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    onRename(renameText)
                    showRename = false
                }) { Text("保存") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showRename = false }) { Text("取消") }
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
package com.daijin.voiceext.ui.job

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.daijin.voiceext.core.ui.OptionChip
import com.daijin.voiceext.core.ui.RenameTextField
import com.daijin.voiceext.core.ui.fmtDec
import com.daijin.voiceext.platform.HapticKind
import com.daijin.voiceext.platform.HapticNotify
import com.daijin.voiceext.platform.PlatformAudio
import com.daijin.voiceext.platform.PlatformFs
import com.daijin.voiceext.platform.PlatformPaths
import com.daijin.voiceext.platform.PlatformPlayer
import com.daijin.voiceext.platform.PlatformTranscode
import com.daijin.voiceext.platform.rememberStemExporter
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A/B 对比试听模式：单听人声 / 单听伴奏 / 两轨混合同时播放。 */
private enum class AbMode { NONE, VOCALS, INSTRUMENTAL, MIX }

@Composable
fun ResultScreen(
    job: SeparationJob,
    onBack: () -> Unit,
    onExported: (Boolean, String) -> Unit,
    onRenameStem: (String, String) -> Unit = { _, _ -> },
    exportFormat: Int = 0,
    exportNameOrder: Int = 0,
) {
    var playingKey by remember { mutableStateOf<String?>(null) }
    var playProgress by remember { mutableFloatStateOf(0f) }
    var playPosSec by remember { mutableFloatStateOf(0f) }
    var playDurSec by remember { mutableFloatStateOf(0f) }
    val player = remember { PlatformPlayer() }

    // ── 三轨同轴波形 + A/B 对比试听 ──
    var abMode by remember(job.id) { mutableStateOf(AbMode.NONE) }
    var mixProgress by remember(job.id) { mutableFloatStateOf(0f) }
    var mixPosSec by remember(job.id) { mutableFloatStateOf(0f) }
    var mixDurSec by remember(job.id) { mutableFloatStateOf(0f) }
    val mixPlayers = remember(job.id) { mutableStateMapOf<String, PlatformPlayer>() }
    var peaks by remember(job.id) { mutableStateOf<Map<String, List<Float>>>(emptyMap()) }

    val vocalStem = job.stems.firstOrNull { it.key == StemKeys.VOCALS } ?: job.stems.getOrNull(0)
    val instStem = job.stems.firstOrNull { it.key == StemKeys.INSTRUMENTAL } ?: job.stems.getOrNull(1)

    // 波形峰值：iOS 由 Swift 抽峰值（AVAudioFile 流式扫描），Android 返回空表自动不画波形
    LaunchedEffect(job.id) {
        val result = mutableMapOf<String, List<Float>>()
        listOfNotNull(vocalStem, instStem).forEach { st ->
            val p = runCatching { PlatformAudio.waveformPeaks(st.filePath, 180) }.getOrDefault(emptyList())
            if (p.isNotEmpty()) result[st.key] = p
        }
        peaks = result
    }

    fun stopAb() {
        mixPlayers.values.forEach { mp -> runCatching { mp.pause() } }
        abMode = AbMode.NONE
        mixProgress = 0f
    }

    DisposableEffect(Unit) {
        player.onCompletion = {
            playingKey = null
            playProgress = 0f
        }
        onDispose {
            runCatching { player.stop() }
            player.release()
            mixPlayers.values.forEach { mp ->
                runCatching { mp.stop() }
                mp.release()
            }
            mixPlayers.clear()
        }
    }
    // 单轨播放位置轮询：驱动分轨卡片与波形的进度条
    LaunchedEffect(playingKey) {
        while (isActive && playingKey != null) {
            val dur = runCatching { player.durationMs() }.getOrDefault(0)
            val pos = runCatching { player.currentPositionMs() }.getOrDefault(0)
            playProgress = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
            playPosSec = pos / 1000f
            playDurSec = dur / 1000f
            delay(60)
        }
    }
    // A/B 对比播放位置轮询（以第一条正在播的轨为准）
    LaunchedEffect(abMode) {
        while (isActive && abMode != AbMode.NONE) {
            val active = mixPlayers.values.firstOrNull()
            val dur = runCatching { active?.durationMs() ?: 0 }.getOrDefault(0)
            val pos = runCatching { active?.currentPositionMs() ?: 0 }.getOrDefault(0)
            mixProgress = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
            mixPosSec = pos / 1000f
            mixDurSec = dur / 1000f
            // 全部播完：退出对比模式
            val anyPlaying = mixPlayers.values.any { mp ->
                runCatching { mp.durationMs() > 0 && mp.currentPositionMs() < mp.durationMs() - 80 }.getOrDefault(false)
            }
            if (dur > 0 && !anyPlaying && pos >= dur - 120) {
                stopAb()
            }
            delay(60)
        }
    }

    // 导出：系统「另存为」选择器（SAF / UIDocumentPicker）；回调只知道成功与否
    var pendingLabel by remember { mutableStateOf("") }
    val exporter = rememberStemExporter { ok -> onExported(ok, pendingLabel) }
    val scope = rememberCoroutineScope()

    fun stopPlayback() {
        runCatching { player.stop() }
        playingKey = null
        playProgress = 0f
        playPosSec = 0f
        stopAb()
    }

    fun togglePlay(stem: StemResult) {
        stopAb()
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

    fun playerFor(key: String, stem: StemResult): PlatformPlayer {
        return mixPlayers.getOrPut(key) {
            PlatformPlayer().also { mp ->
                runCatching { mp.load(stem.filePath) }
            }
        }
    }

    /** 切换 A/B 模式：点击当前模式则停止；否则按所选模式重新同步起播。 */
    fun toggleAb(mode: AbMode) {
        if (abMode == mode) {
            stopAb()
            return
        }
        // 停掉单轨播放
        runCatching { player.pause() }
        playingKey = null
        playProgress = 0f
        mixPlayers.values.forEach { mp -> runCatching { mp.pause() } }
        val v = vocalStem
        val ins = instStem
        if (mode == AbMode.VOCALS && v == null) return
        if (mode == AbMode.INSTRUMENTAL && ins == null) return
        runCatching {
            when (mode) {
                AbMode.VOCALS -> v?.let { st ->
                    val mp = playerFor(st.key, st)
                    runCatching { mp.seekTo(0) }
                    mp.setVolume(1f)
                    mp.play()
                }
                AbMode.INSTRUMENTAL -> ins?.let { st ->
                    val mp = playerFor(st.key, st)
                    runCatching { mp.seekTo(0) }
                    mp.setVolume(1f)
                    mp.play()
                }
                AbMode.MIX -> {
                    listOfNotNull(v, ins).forEach { st ->
                        val mp = playerFor(st.key, st)
                        runCatching { mp.seekTo(0) }
                        mp.setVolume(1f)
                        mp.play()
                    }
                }
                AbMode.NONE -> Unit
            }
            abMode = mode
            mixProgress = 0f
        }.onFailure {
            abMode = AbMode.NONE
            AppHaptics.notify(HapticNotify.ERROR)
        }
    }

    fun seekAb(frac: Float) {
        val dur = runCatching { mixPlayers.values.firstOrNull()?.durationMs() ?: 0 }.getOrDefault(0)
        if (dur > 0) {
            val target = (frac.coerceIn(0f, 1f) * dur).toInt()
            mixPlayers.values.forEach { mp -> runCatching { mp.seekTo(target) } }
            mixProgress = frac.coerceIn(0f, 1f)
        }
    }

    // 波形的有效进度：单轨播放对应轨 / A/B 模式看混合进度
    val waveProgress = when {
        abMode != AbMode.NONE -> mixProgress
        playingKey == vocalStem?.key || playingKey == instStem?.key -> playProgress
        else -> 0f
    }
    val posSec = if (abMode != AbMode.NONE) mixPosSec else playPosSec
    val durSec = if (abMode != AbMode.NONE) mixDurSec else playDurSec
    val hasWave = peaks.isNotEmpty()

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

        // ── 同轴波形 + A/B 对比试听 ──
        if (hasWave || (vocalStem != null && instStem != null)) {
            item(key = "ab") {
                AbWaveCard(
                    vocals = vocalStem,
                    instrumental = instStem,
                    vocalPeaks = vocalStem?.let { peaks[it.key] } ?: emptyList(),
                    instPeaks = instStem?.let { peaks[it.key] } ?: emptyList(),
                    mode = abMode,
                    progress = waveProgress,
                    posSec = posSec,
                    durSec = durSec,
                    onSelectMode = { mode ->
                        AppHaptics.impact(HapticKind.LIGHT)
                        toggleAb(mode)
                    },
                    onSeek = { frac ->
                        if (abMode != AbMode.NONE) {
                            seekAb(frac)
                        } else {
                            // 单轨/未播放：按人声轨定位并开始混合试听
                            toggleAb(AbMode.MIX)
                        }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        items(job.stems.size, key = { job.stems[it].key }) { index ->
            val stem = job.stems[index]
            StemCard(
                stem = stem,
                playing = playingKey == stem.key,
                progress = if (playingKey == stem.key) playProgress else 0f,
                exportLabel = if (exportFormat == 1) "M4A" else "WAV",
                onPlay = {
                    AppHaptics.impact(HapticKind.LIGHT)
                    togglePlay(stem)
                },
                onExport = {
                    AppHaptics.impact(HapticKind.LIGHT)
                    scope.launch {
                        val base = (if (exportNameOrder == 0) "${safeName(baseName)}_${safeName(stem.label)}" else "${safeName(stem.label)}_${safeName(baseName)}")
                        var path = stem.filePath
                        var fname = "$base.wav"
                        if (exportFormat == 1) {
                            val tmpDir = PlatformPaths.cacheDir() + "/export_tmp/${job.id}"
                            runCatching { PlatformFs.mkdirs(tmpDir) }
                            val tmp = "$tmpDir/$base.m4a"
                            val ok = runCatching { PlatformTranscode.toM4A(stem.filePath, tmp) }.getOrDefault(false)
                            if (ok && PlatformFs.exists(tmp)) {
                                path = tmp
                                fname = "$base.m4a"
                            } else {
                                onExported(false, stem.label)
                                return@launch
                            }
                        }
                        pendingLabel = stem.label
                        exporter(path, safeFileName(fname))
                    }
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
                text = if (exportFormat == 1) {
                    L("M4A 为 AAC 256k 有损转码，导出时实时生成；WAV 无损原样导出。分轨暂存在应用缓存，导出后才会保存到所选位置。", "M4A 為 AAC 256k 有損轉碼，匯出時即時產生；WAV 無損原樣匯出。分軌暫存在應用快取，匯出後才會儲存到所選位置。", "M4A は AAC 256k の非可逆変換で書き出し時に生成されます。WAV はロスレスでそのまま書き出されます。ステムはアプリのキャッシュに一時保存され、書き出し後に選択先へ保存されます。", "M4A is transcoded to AAC 256 kbps on export; WAV exports losslessly as-is. Stems live in app cache until exported.")
                } else {
                    L("分轨暂存在应用缓存，导出后才会保存到所选位置；清理缓存会删除未导出的分轨。", "分軌暫存在應用快取，匯出後才會儲存到所選位置；清理快取會刪除未匯出的分軌。", "ステムはアプリのキャッシュに一時保存され、書き出し後に選択先へ保存されます。キャッシュを消去すると未書き出しのステムは削除されます。", "Stems live in app cache until exported; clearing cache removes unexported stems.")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }
}

/** 波形绘制：按 bucket 画竖线峰值 + 播放头。 */
@Composable
private fun WaveformStrip(
    peaks: List<Float>,
    color: Color,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val mid = h / 2f
        if (peaks.isEmpty()) {
            drawLine(c, Offset(0f, mid), Offset(w, mid), strokeWidth = 1.5f, cap = StrokeCap.Round)
        } else {
            val n = peaks.size
            val step = w / n
            val stroke = (step * 0.62f).coerceAtLeast(1f)
            for (i in 0 until n) {
                val p = peaks[i].coerceIn(0f, 1f)
                val amp = (p * (h / 2f - 1f)).coerceAtLeast(1f)
                val x = step * i + step / 2f
                val played = (i + 0.5f) / n <= progress.coerceIn(0f, 1f)
                drawLine(
                    color = if (played) color else c,
                    start = Offset(x, mid - amp),
                    end = Offset(x, mid + amp),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
        // 播放头
        val px = w * progress.coerceIn(0f, 1f)
        drawLine(
            color = color,
            start = Offset(px, 0f),
            end = Offset(px, h),
            strokeWidth = 2f,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun AbWaveCard(
    vocals: StemResult?,
    instrumental: StemResult?,
    vocalPeaks: List<Float>,
    instPeaks: List<Float>,
    mode: AbMode,
    progress: Float,
    posSec: Float,
    durSec: Float,
    onSelectMode: (AbMode) -> Unit,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val animatedProgress by animateFloatAsState(progress.coerceIn(0f, 1f), tween(80), label = "waveProgress")
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = L("对比试听", "對比試聽", "聴き比べ", "A/B Compare"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (durSec > 0f) "${fmtDec(posSec, 1)} / ${fmtDec(durSec, 1)} s" else "—",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // 两条同轴波形：人声 / 伴奏（共用一条播放头，便于看包络对位）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        ) {
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(StemVocals),
            )
            Text(
                text = vocals?.label ?: L("人声", "人聲", "ボーカル", "Vocals"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp).weight(1f),
            )
        }
        WaveformStrip(
            peaks = vocalPeaks,
            color = StemVocals,
            progress = animatedProgress,
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(top = 4.dp)
                .pointerInput(Unit) { detectTapGestures { off -> onSeek((off.x / size.width).coerceIn(0f, 1f)) } },
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
        ) {
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(StemInstrumental),
            )
            Text(
                text = instrumental?.label ?: L("伴奏", "伴奏", "伴奏", "Instrumental"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp).weight(1f),
            )
        }
        WaveformStrip(
            peaks = instPeaks,
            color = StemInstrumental,
            progress = animatedProgress,
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(top = 4.dp)
                .pointerInput(Unit) { detectTapGestures { off -> onSeek((off.x / size.width).coerceIn(0f, 1f)) } },
        )
        // A/B/混合 切换：点选即播，再点停止；混合模式双轨同步起播
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 14.dp),
        ) {
            OptionChip(
                label = L("仅人声", "僅人聲", "ボーカルのみ", "Vocals only"),
                selected = mode == AbMode.VOCALS,
                onClick = { onSelectMode(AbMode.VOCALS) },
            )
            OptionChip(
                label = L("仅伴奏", "僅伴奏", "伴奏のみ", "Instrumental only"),
                selected = mode == AbMode.INSTRUMENTAL,
                onClick = { onSelectMode(AbMode.INSTRUMENTAL) },
            )
            OptionChip(
                label = L("混合", "混合", "ミックス", "Mix"),
                selected = mode == AbMode.MIX,
                onClick = { onSelectMode(AbMode.MIX) },
            )
        }
        if (mode != AbMode.NONE) {
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                color = if (mode == AbMode.VOCALS || mode == AbMode.INSTRUMENTAL) {
                    if (mode == AbMode.VOCALS) StemVocals else StemInstrumental
                } else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainer,
                strokeCap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun StemCard(
    stem: StemResult,
    playing: Boolean,
    progress: Float,
    exportLabel: String,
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
                text = "WAV · ${fmtDec(sizeMb, 1)} MB · ${L("导出", "匯出", "書き出し", "export")} $exportLabel",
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

private fun safeName(raw: String): String =
    raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trim('.').ifEmpty { "audio" }.take(60)

private fun stemColor(key: String): Color = when (key) {
    StemKeys.VOCALS -> StemVocals
    StemKeys.INSTRUMENTAL -> StemInstrumental
    else -> StemOther
}

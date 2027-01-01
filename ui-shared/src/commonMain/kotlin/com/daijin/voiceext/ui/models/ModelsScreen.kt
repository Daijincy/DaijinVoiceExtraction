package com.daijin.voiceext.ui.models

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.engine.ModelVerifier
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.ModelTier
import com.daijin.voiceext.core.ui.AppHaptics
import com.daijin.voiceext.core.ui.L
import com.daijin.voiceext.core.ui.LargeTitle
import com.daijin.voiceext.core.ui.Motion
import com.daijin.voiceext.core.ui.StatusChip
import com.daijin.voiceext.core.ui.fmtBytes
import com.daijin.voiceext.core.ui.fmtDec
import com.daijin.voiceext.data.ModelStore
import com.daijin.voiceext.platform.PickedFile
import com.daijin.voiceext.platform.PlatformInfo
import com.daijin.voiceext.platform.rememberModelImporter
import com.haooz.chedule.ui.utils.isIosPlatform

@Composable
fun ModelsScreen(
    states: Map<String, ModelStore.State>,
    verifyingId: String?,
    verifyReport: Pair<String, ModelVerifier.Report>?,
    onDownload: (String) -> Unit,
    onImport: (String, PickedFile) -> Unit,
    onRemove: (String) -> Unit,
    onVerify: (String) -> Unit,
    onDismissVerify: () -> Unit,
    onCancelDownload: (String) -> Unit = {},
    reselectTick: Int,
    modifier: Modifier = Modifier,
) {
    var pendingImportId by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val importPicker = rememberModelImporter { file ->
        val id = pendingImportId
        if (file != null && id != null) onImport(id, file)
        pendingImportId = null
    }
    LaunchedEffect(reselectTick) {
        if (reselectTick > 0) listState.animateScrollToItem(0)
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "title") {
            LargeTitle(
                title = L("模型库", "模型庫", "モデル", "Models"),
                subtitle = L("权重保存在本机，分离全程离线", "權重儲存在本機，分離全程離線", "重みは端末内に保存、分離は完全オフライン", "Weights are stored locally; separation runs fully offline"),
                listState = listState,
            )
        }
        items(CatalogModels.visible.size, key = { CatalogModels.visible[it].id }) { index ->
            val spec = CatalogModels.visible[index]
            ModelCard(
                spec = spec,
                state = states[spec.id] ?: ModelStore.State(),
                verifying = verifyingId == spec.id,
                onDownload = { onDownload(spec.id) },
                onImport = {
                    pendingImportId = spec.id
                    importPicker()
                },
                onRemove = { onRemove(spec.id) },
                onVerify = { onVerify(spec.id) },
                onCancelDownload = { onCancelDownload(spec.id) },
                modifier = Modifier
                    .animateItem(
                        fadeInSpec = tween(Motion.STANDARD_MS),
                        placementSpec = Motion.softSpring(),
                    )
                    .padding(horizontal = 16.dp),
            )
        }
        item(key = "repo") {
            Column(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(16.dp),
            ) {
                Text(
                    text = L("权重源仓库", "權重來源儲存庫", "重みの配布リポジトリ", "Weights repository"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (isIosPlatform) {
                        L(
                            "iOS 版下载官方 Core ML 权重包（FP16，约 33 MB），逐文件 SHA256 校验；由系统 Core ML 在 CPU / GPU / 神经网络引擎间自动调度。",
                            "iOS 版下載官方 Core ML 權重包（FP16，約 33 MB），逐檔 SHA256 驗證；由系統 Core ML 在 CPU / GPU / 神經網路引擎間自動排程。",
                            "iOS 版は公式 Core ML 重み（FP16、約 33 MB）をファイルごとに SHA256 検証して取得。Core ML が CPU / GPU / Neural Engine を自動選択します。",
                            "iOS downloads the official Core ML package (FP16, ~33 MB), SHA256-verified per file; Core ML schedules CPU / GPU / Neural Engine automatically.",
                        )
                    } else {
                        L(
                            "App 内下载优先走 GH proxy，失效时自动切换直连。仍失败可到仓库 Release 手动下载后用「导入」加载。",
                            "App 內下載優先走 GH proxy，失效時自動切換直連。仍失敗可到儲存庫 Release 手動下載後用「匯入」載入。",
                            "アプリ内ダウンロードは GH proxy を優先し、失敗時は直結に切替。それでも失敗する場合は Release から手動取得し「読み込み」で利用してください。",
                            "In-app downloads prefer a GitHub proxy and fall back to direct; if that still fails, download from Release and use Import.",
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = CatalogModels.WEIGHTS_RELEASE,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = {
                        AppHaptics.impact()
                        PlatformInfo.openUrl(CatalogModels.WEIGHTS_RELEASE)
                    },
                    modifier = Modifier.padding(top = 4.dp),
                ) { Text(L("打开仓库 Release", "開啟儲存庫 Release", "リポジトリの Release を開く", "Open Release page")) }
            }
        }
    }

    // 单独检验报告：iOS 展示逐 asset 校验表
    verifyReport?.let { (id, report) ->
        val spec = CatalogModels.visibleById(id)
        AlertDialog(
            onDismissRequest = onDismissVerify,
            title = { Text(L("检验 · ${spec?.displayName ?: id}", "檢驗 · ${spec?.displayName ?: id}", "検証 · ${spec?.displayName ?: id}", "Check · ${spec?.displayName ?: id}")) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = report.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (report.ok) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error,
                    )
                    if (report.inputShape.isNotEmpty()) {
                        Text(
                            text = L("输入 ${report.inputShape}\n输出 ${report.outputShape}", "輸入 ${report.inputShape}\n輸出 ${report.outputShape}", "入力 ${report.inputShape}\n出力 ${report.outputShape}", "Input ${report.inputShape}\nOutput ${report.outputShape}"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (report.assets.isNotEmpty()) {
                        report.assets.forEach { asset ->
                            Row(
                                modifier = Modifier.padding(top = 8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    if (asset.ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (asset.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    modifier = Modifier
                                        .padding(top = 1.dp)
                                        .size(16.dp),
                                )
                                Column(Modifier.padding(start = 8.dp)) {
                                    Text(
                                        text = asset.name.substringAfterLast('/'),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = if (asset.ok) {
                                            L("SHA256 一致 · ${fmtBytes(asset.bytes)}", "SHA256 一致 · ${fmtBytes(asset.bytes)}", "SHA256 一致 · ${fmtBytes(asset.bytes)}", "SHA256 match · ${fmtBytes(asset.bytes)}")
                                        } else {
                                            L("实际 ${asset.sha.take(16)}… 期望 ${asset.expected.take(16)}…", "實際 ${asset.sha.take(16)}… 預期 ${asset.expected.take(16)}…", "実際 ${asset.sha.take(16)}… 期待 ${asset.expected.take(16)}…", "got ${asset.sha.take(16)}… expected ${asset.expected.take(16)}…")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    if (report.sha256.isNotEmpty() && report.assets.isEmpty()) {
                        Text(
                            text = "SHA256\n${report.sha256}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (!report.ok) {
                        val expected = if (isIosPlatform) spec?.coreMl?.assets?.firstOrNull()?.sha256 else spec?.sha256
                        Text(
                            text = L(
                                "修复：先「移除」再重新下载（会自动换源并校验）。" + (expected?.let { "\n期望 SHA256\n$it" } ?: ""),
                                "修復：先「移除」再重新下載（會自動換源並驗證）。" + (expected?.let { "\n預期 SHA256\n$it" } ?: ""),
                                "対処：いったん「削除」して再ダウンロード（自動でミラー切替＋検証）。" + (expected?.let { "\n期待 SHA256\n$it" } ?: ""),
                                "Fix: Remove then download again (auto fallback + verify)." + (expected?.let { "\nExpected SHA256\n$it" } ?: ""),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissVerify) { Text(L("关闭", "關閉", "閉じる", "Close")) }
            },
        )
    }
}

@Composable
private fun ModelCard(
    spec: ModelSpec,
    state: ModelStore.State,
    verifying: Boolean,
    onDownload: () -> Unit,
    onImport: () -> Unit,
    onRemove: () -> Unit,
    onVerify: () -> Unit,
    onCancelDownload: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = Motion.softSpring())
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = spec.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = spec.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TierBadge(spec.tier)
        }

        Text(
            text = spec.description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )

        MetaRow(spec)

        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
        ) {
            AnimatedContent(
                targetState = state.status to (verifying || state.verifying),
                transitionSpec = {
                    fadeIn(tween(Motion.STANDARD_MS)) togetherWith
                        fadeOut(tween(Motion.QUICK_MS))
                },
                label = "modelStatus",
            ) { (status, isVerifying) ->
                when (status) {
                    ModelStore.Status.READY -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        StatusChip(L("已就绪 · ${state.sizeMb} MB", "已就緒 · ${state.sizeMb} MB", "準備完了 · ${state.sizeMb} MB", "Ready · ${state.sizeMb} MB"), MaterialTheme.colorScheme.primary)
                        if (isVerifying) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .size(14.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        Box(Modifier.weight(1f))
                        if (verifying) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            TextButton(onClick = {
                                AppHaptics.impact(com.daijin.voiceext.platform.HapticKind.LIGHT)
                                onVerify()
                            }) { Text(L("检验", "檢驗", "検証", "Verify")) }
                        }
                        TextButton(onClick = {
                            AppHaptics.impact(com.daijin.voiceext.platform.HapticKind.LIGHT)
                            onRemove()
                        }) { Text(L("移除", "移除", "削除", "Remove")) }
                    }
                    ModelStore.Status.DOWNLOADING -> Column(Modifier.fillMaxWidth()) {
                        LinearProgressIndicator(
                            progress = { state.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            trackColor = MaterialTheme.colorScheme.surfaceContainer,
                        )
                        val bytesLine = if (state.totalBytes > 0L) {
                            " · ${fmtBytes(state.downloadedBytes)} / ${fmtBytes(state.totalBytes)}"
                        } else ""
                        Text(
                            text = L("下载中 ", "下載中 ", "ダウンロード中 ", "Downloading ") +
                                "${fmtDec(state.progress * 100f, 0)}%$bytesLine" +
                                (if (state.source.isNotEmpty()) L(" · 源：${state.source}", " · 來源：${state.source}", " · 取得元：${state.source}", " · from ${state.source}") else ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = {
                                AppHaptics.impact(com.daijin.voiceext.platform.HapticKind.LIGHT)
                                onCancelDownload()
                            }) { Text(L("取消下载", "取消下載", "ダウンロード中止", "Cancel download")) }
                        }
                    }
                    else -> Column(Modifier.fillMaxWidth()) {
                        if (status == ModelStore.Status.FAILED && state.error != null) {
                            Text(
                                text = state.error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (spec.downloadable || spec.coreMl != null) {
                                val sizeMb = if (isIosPlatform) {
                                    ((spec.coreMl?.assets?.sumOf { it.bytes } ?: 0L) / 1048576L).toInt()
                                } else {
                                    spec.downloadSizeMb
                                }
                                Button(onClick = {
                                    AppHaptics.impact(com.daijin.voiceext.platform.HapticKind.MEDIUM)
                                    onDownload()
                                }) {
                                    Text(L("下载 · $sizeMb MB", "下載 · $sizeMb MB", "ダウンロード · $sizeMb MB", "Download · $sizeMb MB"))
                                }
                            }
                            if (!isIosPlatform) {
                                OutlinedButton(onClick = onImport) { Text(L("导入", "匯入", "読み込み", "Import")) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TierBadge(tier: ModelTier) {
    val color = when (tier) {
        ModelTier.RECOMMENDED -> MaterialTheme.colorScheme.primary
        ModelTier.HIGH_QUALITY -> MaterialTheme.colorScheme.tertiary
        ModelTier.MULTI_STEM -> MaterialTheme.colorScheme.secondary
    }
    val label = when (tier) {
        ModelTier.RECOMMENDED -> L("推荐", "推薦", "おすすめ", "Recommended")
        ModelTier.HIGH_QUALITY -> L("高质量", "高品質", "高品質", "High quality")
        ModelTier.MULTI_STEM -> L("多轨", "多軌", "マルチステム", "Multi-stem")
    }
    StatusChip(label, color)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetaRow(spec: ModelSpec) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 12.dp),
    ) {
        MetaChip(L("峰值 ≈ ${spec.peakMemoryMb} MB", "峰值 ≈ ${spec.peakMemoryMb} MB", "ピーク ≈ ${spec.peakMemoryMb} MB", "Peak ≈ ${spec.peakMemoryMb} MB"))
        MetaChip("RTF ${spec.estRtf}")
        spec.stems.forEach { MetaChip(stemLabel(it)) }
    }
}

private fun stemLabel(raw: String): String = when (raw) {
    "人声" -> L("人声", "人聲", "ボーカル", "Vocals")
    "伴奏" -> L("伴奏", "伴奏", "伴奏", "Instrumental")
    "鼓" -> L("鼓", "鼓", "ドラム", "Drums")
    "贝斯" -> L("贝斯", "貝斯", "ベース", "Bass")
    "其他" -> L("其他", "其他", "その他", "Other")
    else -> raw
}

@Composable
private fun MetaChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

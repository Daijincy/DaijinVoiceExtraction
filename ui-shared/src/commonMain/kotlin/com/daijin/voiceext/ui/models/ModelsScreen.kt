package com.daijin.voiceext.ui.models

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.engine.ModelVerifier
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.ModelTier
import com.daijin.voiceext.core.ui.LargeTitle
import com.daijin.voiceext.core.ui.StatusChip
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
    modifier: Modifier = Modifier,
) {
    var pendingImportId by remember { mutableStateOf<String?>(null) }
    val importPicker = rememberModelImporter { file ->
        val id = pendingImportId
        if (file != null && id != null) onImport(id, file)
        pendingImportId = null
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { LargeTitle("模型库", "权重保存在本机，分离全程离线") }
        items(CatalogModels.visible.size) { index ->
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
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        item {
            // 权重源仓库：下载失效时的兜底入口
            Column(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(16.dp),
            ) {
                Text(
                    text = "权重源仓库",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (isIosPlatform) {
                        "iOS 版下载官方 Core ML 权重包（FP16，约 33 MB），逐文件 SHA256 校验；由系统 Core ML 在 CPU / GPU / 神经网络引擎间自动调度。"
                    } else {
                        "App 内下载优先走 GH proxy，失效时自动切换直连。仍失败可到仓库 Release 手动下载后用「导入」加载。"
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
                )
                TextButton(
                    onClick = { PlatformInfo.openUrl(CatalogModels.WEIGHTS_RELEASE) },
                    modifier = Modifier.padding(top = 4.dp),
                ) { Text("打开仓库 Release") }
            }
        }
    }

    // 单独检验报告
    verifyReport?.let { (id, report) ->
        val spec = CatalogModels.visibleById(id)
        AlertDialog(
            onDismissRequest = onDismissVerify,
            title = { Text("检验 · ${spec?.displayName ?: id}") },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 360.dp)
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
                            text = "输入 ${report.inputShape}\n输出 ${report.outputShape}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (report.sha256.isNotEmpty()) {
                        Text(
                            text = "SHA256\n${report.sha256}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (!report.ok) {
                        Text(
                            text = "期望 SHA256\n${if (isIosPlatform) spec?.coreMl?.assets?.firstOrNull()?.sha256 else spec?.sha256}" +
                                "\n\n修复：先「删除」再重新下载（会自动换源并校验）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissVerify) { Text("关闭") }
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
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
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
            when (state.status) {
                ModelStore.Status.READY -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    StatusChip("已就绪 · ${state.sizeMb} MB", MaterialTheme.colorScheme.primary)
                    Box(Modifier.weight(1f))
                    if (verifying) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        TextButton(onClick = onVerify) { Text("检验") }
                    }
                    TextButton(onClick = onRemove) { Text("移除") }
                }
                ModelStore.Status.DOWNLOADING -> Column(Modifier.fillMaxWidth()) {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "下载中 ${(state.progress * 100).toInt()}% · 源：${state.source}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                else -> Column(Modifier.fillMaxWidth()) {
                    if (state.status == ModelStore.Status.FAILED && state.error != null) {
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
                            Button(onClick = onDownload) {
                                Text("下载 · $sizeMb MB")
                            }
                        }
                        if (!isIosPlatform) {
                            OutlinedButton(onClick = onImport) { Text("导入") }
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
    StatusChip(tier.label, color)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetaRow(spec: ModelSpec) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 12.dp),
    ) {
        MetaChip("峰值 ≈ ${spec.peakMemoryMb} MB")
        MetaChip("RTF ${spec.estRtf}")
        spec.stems.forEach { MetaChip(it) }
    }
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
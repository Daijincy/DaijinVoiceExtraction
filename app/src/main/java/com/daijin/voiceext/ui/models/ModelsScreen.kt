package com.daijin.voiceext.ui.models

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.ModelTier
import com.daijin.voiceext.core.ui.LargeTitle
import com.daijin.voiceext.core.ui.StatusChip
import com.daijin.voiceext.data.ModelStore

@Composable
fun ModelsScreen(
    states: Map<String, ModelStore.State>,
    onDownload: (String) -> Unit,
    onImport: (String, android.net.Uri) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingImportId by remember { mutableStateOf<String?>(null) }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val id = pendingImportId
        if (uri != null && id != null) onImport(id, uri)
        pendingImportId = null
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { LargeTitle("模型库", "权重保存在本机，分离全程离线") }
        items(CatalogModels.all.size) { index ->
            val spec = CatalogModels.all[index]
            ModelCard(
                spec = spec,
                state = states[spec.id] ?: ModelStore.State(),
                onDownload = { onDownload(spec.id) },
                onImport = {
                    pendingImportId = spec.id
                    importPicker.launch(arrayOf("*/*"))
                },
                onRemove = { onRemove(spec.id) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun ModelCard(
    spec: ModelSpec,
    state: ModelStore.State,
    onDownload: () -> Unit,
    onImport: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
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
                    TextButton(onClick = onRemove) { Text("移除") }
                }
                ModelStore.Status.DOWNLOADING -> Column(Modifier.fillMaxWidth()) {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "下载中 ${(state.progress * 100).toInt()}%",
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
                        if (spec.downloadUrl != null) {
                            Button(onClick = onDownload) {
                                Text("下载 · ${spec.downloadSizeMb} MB")
                            }
                        } else {
                            OutlinedButton(onClick = onImport) { Text("导入 ONNX") }
                        }
                    }
                    if (spec.downloadUrl == null) {
                        Text(
                            text = "官方仅发布 ckpt 权重，仓库 tools/ 提供 ONNX 转换脚本",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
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
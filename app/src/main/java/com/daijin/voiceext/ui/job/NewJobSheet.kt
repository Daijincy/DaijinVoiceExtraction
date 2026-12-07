package com.daijin.voiceext.ui.job

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.ui.OptionChip

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewJobSheet(
    onDismiss: () -> Unit,
    onConfirm: (modelId: String) -> Unit,
) {
    var selectedModel by remember { mutableStateOf(CatalogModels.all.first().id) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = "新建分离任务",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            // 音频选择占位：后续接 SAF 选择器
            Text(
                text = "音频：未选择",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 14.dp, bottom = 10.dp),
            )

            Text(
                text = "选择模型",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 10.dp),
            ) {
                CatalogModels.all.forEach { spec ->
                    OptionChip(
                        label = spec.displayName.split(" ").first(),
                        selected = selectedModel == spec.id,
                    ) { selectedModel = spec.id }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 22.dp, bottom = 12.dp),
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("取消")
                }
                Button(
                    onClick = { onConfirm(selectedModel) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("开始分离")
                }
            }
        }
    }
}

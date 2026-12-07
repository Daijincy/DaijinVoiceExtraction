package com.daijin.voiceext.ui.job

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.SeparationJob

@Composable
fun ProcessingScreen(
    job: SeparationJob,
    onCancel: () -> Unit,
) {
    val model = CatalogModels.byId(job.modelId)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = job.audio.displayName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = model?.displayName ?: job.modelId,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )

        LinearProgressIndicator(
            progress = { job.progress },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp),
        )
        Text(
            text = "${(job.progress * 100).toInt()}%",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )

        Button(
            onClick = onCancel,
            modifier = Modifier.padding(top = 24.dp),
        ) {
            Text("取消任务")
        }
    }
}

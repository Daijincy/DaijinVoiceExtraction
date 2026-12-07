package com.daijin.voiceext.ui.job

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemKeys
import com.daijin.voiceext.core.theme.StemInstrumental
import com.daijin.voiceext.core.theme.StemOther
import com.daijin.voiceext.core.theme.StemVocals

@Composable
fun ResultScreen(
    job: SeparationJob,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "分离完成",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 20.dp),
        )

        job.stems.forEach { stem ->
            StemRow(label = stem.label, tint = stemColor(stem.key))
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(top = 16.dp),
        ) {
            OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) {
                Text("返回")
            }
            Button(
                onClick = { /* TODO: 导出分轨到用户目录 */ },
                modifier = Modifier.weight(1f),
            ) {
                Text("导出分轨")
            }
        }
    }
}

@Composable
private fun StemRow(label: String, tint: Color) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "试听与导出",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.Filled.PlayArrow, contentDescription = "试听", tint = tint)
        }
    }
}

private fun stemColor(key: String): Color = when (key) {
    StemKeys.VOCALS -> StemVocals
    StemKeys.INSTRUMENTAL -> StemInstrumental
    else -> StemOther
}

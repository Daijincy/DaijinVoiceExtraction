package com.daijin.voiceext.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.ui.home.HomeScreen
import com.daijin.voiceext.ui.job.NewJobSheet
import com.daijin.voiceext.ui.job.ProcessingScreen
import com.daijin.voiceext.ui.job.ResultScreen
import com.daijin.voiceext.ui.models.ModelsScreen
import com.daijin.voiceext.ui.settings.SettingsScreen

private enum class Overlay { NONE, PROCESSING, RESULT }

@Composable
fun MainShell(viewModel: MainViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val currentJob = uiState.jobs.firstOrNull { it.id == uiState.currentJobId }
    val overlay = when {
        currentJob == null -> Overlay.NONE
        currentJob.status == JobStatus.DONE -> Overlay.RESULT
        currentJob.status == JobStatus.FAILED ||
            currentJob.status == JobStatus.CANCELED -> Overlay.NONE
        else -> Overlay.PROCESSING
    }

    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        uri?.let(viewModel::pickAudio)
    }

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
            ) {
                NavItem(0, "任务", Icons.Outlined.Home, uiState.currentTab == 0) {
                    viewModel.setTab(0)
                    viewModel.clearCurrent()
                }
                NavItem(1, "模型库", Icons.Outlined.Storage, uiState.currentTab == 1) {
                    viewModel.setTab(1)
                }
                NavItem(2, "设置", Icons.Outlined.Settings, uiState.currentTab == 2) {
                    viewModel.setTab(2)
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (overlay) {
                Overlay.NONE -> when (uiState.currentTab) {
                    1 -> ModelsScreen()
                    2 -> SettingsScreen()
                    else -> HomeScreen(
                        jobs = uiState.jobs,
                        onImportClick = { audioPicker.launch("audio/*") },
                    )
                }
                Overlay.PROCESSING -> currentJob?.let { job ->
                    ProcessingScreen(
                        job = job,
                        onCancel = viewModel::cancelCurrent,
                    )
                }
                Overlay.RESULT -> currentJob?.let { job ->
                    ResultScreen(
                        job = job,
                        onBack = {
                            viewModel.clearCurrent()
                        },
                    )
                }
            }
        }
    }

    if (uiState.pendingAudio != null) {
        NewJobSheet(
            audio = uiState.pendingAudio,
            selectedModelId = uiState.selectedModelId,
            onSelectModel = viewModel::selectModel,
            onDismiss = { viewModel.pickAudioDismissed() },
            onConfirm = viewModel::confirmJob,
        )
    }
}

@Composable
private fun RowScope.NavItem(
    index: Int,
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = label) },
        label = { Text(label) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    )
}

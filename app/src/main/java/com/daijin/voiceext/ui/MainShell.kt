package com.daijin.voiceext.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.ui.job.NewJobSheet
import com.daijin.voiceext.ui.job.ProcessingScreen
import com.daijin.voiceext.ui.job.ResultScreen
import com.daijin.voiceext.ui.home.HomeScreen
import com.daijin.voiceext.ui.models.ModelsScreen
import com.daijin.voiceext.ui.settings.SettingsScreen

private enum class Overlay { NONE, PROCESSING, RESULT }

@Composable
fun MainShell() {
    var tab by remember { mutableIntStateOf(0) }
    var sheetOpen by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf(Overlay.NONE) }
    var selectedModelId by remember { mutableStateOf(CatalogModels.all.first().id) }

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
            ) {
                NavItem(0, "任务", Icons.Outlined.Home, tab) { tab = it }
                NavItem(1, "模型库", Icons.Outlined.Storage, tab) { tab = it }
                NavItem(2, "设置", Icons.Outlined.Settings, tab) { tab = it }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (overlay) {
                Overlay.NONE -> when (tab) {
                    0 -> HomeScreen(onNewJob = { sheetOpen = true })
                    1 -> ModelsScreen()
                    else -> SettingsScreen()
                }
                Overlay.PROCESSING -> ProcessingScreen(
                    audioName = "未命名音频",
                    modelName = CatalogModels.byId(selectedModelId)?.displayName ?: "",
                    onCancel = { overlay = Overlay.NONE },
                    onDone = { overlay = Overlay.RESULT },
                )
                Overlay.RESULT -> ResultScreen(onBack = {
                    overlay = Overlay.NONE
                    tab = 0
                })
            }
        }
    }

    if (sheetOpen) {
        NewJobSheet(
            onDismiss = { sheetOpen = false },
            onConfirm = { modelId ->
                selectedModelId = modelId
                sheetOpen = false
                overlay = Overlay.PROCESSING
            },
        )
    }
}

@Composable
private fun RowScope.NavItem(
    index: Int,
    label: String,
    icon: ImageVector,
    current: Int,
    onSelect: (Int) -> Unit,
) {
    NavigationBarItem(
        selected = current == index,
        onClick = { onSelect(index) },
        icon = { Icon(icon, contentDescription = label) },
        label = { Text(label) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    )
}

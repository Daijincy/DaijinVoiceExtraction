package com.daijin.voiceext.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daijin.voiceext.platform.rememberAudioPicker
import com.haooz.nexioui.navigationback.NavigationBackHandlerFor
import com.daijin.voiceext.core.model.JobStatus
import com.haooz.chedule.ui.components.LiquidGlassBottomBar
import com.haooz.chedule.ui.components.LiquidGlassBottomTab
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.daijin.voiceext.ui.history.HistoryScreen
import com.daijin.voiceext.ui.home.HomeScreen
import com.daijin.voiceext.ui.job.NewJobSheet
import com.daijin.voiceext.ui.job.ProcessingScreen
import com.daijin.voiceext.ui.job.ResultScreen
import com.daijin.voiceext.ui.models.ModelsScreen
import com.daijin.voiceext.ui.settings.SettingsScreen

private enum class Overlay { NONE, PROCESSING, RESULT, SETTINGS }

private data class ScreenKey(val tab: Int, val overlay: Overlay)

@Composable
fun MainShell(viewModel: MainViewModel = viewModel { MainViewModel() }) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val modelStates by viewModel.modelStates.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val backdrop = rememberLayerBackdrop()
    
    var settingsOpen by remember { mutableStateOf(false) }
    val currentJob = uiState.jobs.firstOrNull { it.id == uiState.currentJobId }
    val overlay = when {
        settingsOpen -> Overlay.SETTINGS
        currentJob == null -> Overlay.NONE
        currentJob.status == JobStatus.DONE -> Overlay.RESULT
        currentJob.status == JobStatus.FAILED ||
            currentJob.status == JobStatus.CANCELED -> Overlay.NONE
        else -> Overlay.PROCESSING
    }
    val screenKey = ScreenKey(uiState.currentTab, overlay)

    // 系统返回键/手势：设置层退回主界面，结果层退回列表，不再直接杀进程
    NavigationBackHandlerFor(
        enabled = settingsOpen,
        onBackCompleted = { settingsOpen = false },
        onBackCancelled = { },
    )
    NavigationBackHandlerFor(
        enabled = !settingsOpen && overlay == Overlay.RESULT,
        onBackCompleted = { viewModel.clearCurrent() },
        onBackCancelled = { },
    )

    // 音频选择：Android 走 SAF（拷入沙盒），iOS 走 UIDocumentPicker（asCopy）
    val audioPicker = rememberAudioPicker { picked ->
        picked?.let(viewModel::pickAudio)
    }

    LaunchedEffect(uiState.notice) {
        uiState.notice?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeNotice()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // 内容层：记录绘制供玻璃底栏采样；平板限宽居中
        Box(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .layerBackdrop(backdrop),
            contentAlignment = Alignment.TopCenter,
        ) {
            Crossfade(
                targetState = screenKey,
                animationSpec = tween(220),
                label = "screen",
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxHeight()
                    .fillMaxWidth(),
            ) { key ->
                when (key.overlay) {
                    Overlay.NONE -> when (key.tab) {
                        1 -> ModelsScreen(
                            states = modelStates,
                            verifyingId = uiState.verifyingId,
                            verifyReport = uiState.verifyReport,
                            onDownload = viewModel::downloadModel,
                            onImport = viewModel::importModel,
                            onRemove = viewModel::removeModel,
                            onVerify = viewModel::verifyModel,
                            onDismissVerify = viewModel::dismissVerifyReport,
                        )
                        2 -> HistoryScreen(
                            jobs = uiState.jobs,
                            onOpen = viewModel::openJob,
                            onDelete = viewModel::deleteJob,
                            modifier = Modifier.padding(bottom = 96.dp),
                        )
                        else -> HomeScreen(
                            jobs = uiState.jobs,
                            onImportClick = { audioPicker() },
                            onOpenJob = viewModel::openJob,
                            onDeleteJob = viewModel::deleteJob,
                            modifier = Modifier.padding(bottom = 96.dp),
                        )
                    }
                    Overlay.SETTINGS -> SettingsScreen(
                        settings = settings,
                        crashLog = uiState.crashLog,
                        onTheme = viewModel::setTheme,
                        onHaptic = viewModel::setHaptic,
                        onAutoVerify = viewModel::setAutoVerify,
                        onThreads = viewModel::setThreads,
                        onOverlap = viewModel::setOverlap,
                        onLanguage = viewModel::setLanguage,
                        onMaterial = viewModel::setMaterial,
                        onClearCache = viewModel::clearCache,
                        onClearCrashLog = viewModel::clearCrashLog,
                        onBack = { settingsOpen = false },
                    )
                    Overlay.PROCESSING -> currentJob?.let { job ->
                        ProcessingScreen(job = job, onCancel = viewModel::cancelCurrent)
                    }
                    Overlay.RESULT -> currentJob?.let { job ->
                        ResultScreen(
                            job = job,
                            onBack = viewModel::clearCurrent,
                            onExported = viewModel::notifyExportResult,
                            onRenameStem = { key, label -> viewModel.renameStem(job.id, key, label) },
                        )
                    }
                }
            }
        }

        if (overlay == Overlay.NONE) {
            LiquidGlassBottomBar(
                selectedTabIndex = { uiState.currentTab },
                onTabSelected = { tab ->
                    viewModel.setTab(tab)
                    viewModel.clearCurrent()
                },
                backdrop = backdrop,
                tabsCount = 3,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                LiquidGlassBottomTab(onClick = {
                    viewModel.setTab(0); viewModel.clearCurrent()
                }) {
                    BottomTabContent("分离", Icons.Outlined.GraphicEq, uiState.currentTab == 0)
                }
                LiquidGlassBottomTab(onClick = {
                    viewModel.setTab(1); viewModel.clearCurrent()
                }) {
                    BottomTabContent("模型库", Icons.Outlined.Storage, uiState.currentTab == 1)
                }
                LiquidGlassBottomTab(onClick = {
                    viewModel.setTab(2); viewModel.clearCurrent()
                }) {
                    BottomTabContent("历史", Icons.Outlined.History, uiState.currentTab == 2)
                }
            }

            // 设置入口：右上角玻璃圆钮
            if (uiState.currentTab == 0) {
                IconButton(
                    onClick = { settingsOpen = true },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(end = 12.dp, top = 6.dp),
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = "设置")
                }
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 92.dp),
        )
    }

    if (uiState.pendingAudio != null) {
        NewJobSheet(
            audio = uiState.pendingAudio,
            selectedModelId = uiState.selectedModelId,
            modelStates = modelStates,
            onSelectModel = viewModel::selectModel,
            onDismiss = viewModel::pickAudioDismissed,
            onConfirm = { start, end -> viewModel.confirmJob(start, end) },
            onRename = viewModel::renamePendingAudio,
        )
    }
}

/** 底栏单个 Tab 的图标 + 文案（选中态加重）。 */
@Composable
private fun BottomTabContent(label: String, icon: ImageVector, selected: Boolean) {
    Icon(
        imageVector = icon,
        contentDescription = label,
        modifier = Modifier.size(22.dp),
        tint = if (selected) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        text = label,
        fontSize = 11.sp,
        color = if (selected) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

package com.daijin.voiceext.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.core.ui.AppHaptics
import com.daijin.voiceext.core.ui.ElasticTransitions
import com.daijin.voiceext.core.ui.ElasticUnderlay
import com.daijin.voiceext.core.ui.L
import com.daijin.voiceext.core.ui.LocalReduceMotion
import com.daijin.voiceext.core.ui.Motion
import com.daijin.voiceext.platform.BottomTabItem
import com.daijin.voiceext.platform.PlatformBottomBar
import com.daijin.voiceext.platform.rememberAudioPicker
import com.daijin.voiceext.platform.HapticKind
import com.daijin.voiceext.ui.history.HistoryScreen
import com.daijin.voiceext.ui.home.HomeScreen
import com.daijin.voiceext.ui.job.NewJobSheet
import com.daijin.voiceext.ui.job.ProcessingScreen
import com.daijin.voiceext.ui.job.ResultScreen
import com.daijin.voiceext.ui.models.ModelsScreen
import com.daijin.voiceext.ui.settings.SettingsScreen
import com.haooz.chedule.data.platform.showToast
import com.haooz.nexioui.navigationback.NavigationBackHandlerFor
import com.haooz.chedule.ui.utils.isIosPlatform
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch

private enum class Overlay(val depth: Int) { NONE(0), PROCESSING(1), RESULT(2), SETTINGS(1) }

/** 底栏三个入口；symbol 为 iOS SF Symbol 名 */
@Composable
private fun mainTabs(): List<BottomTabItem> = listOf(
    BottomTabItem(L("分离", "分離", "分離", "Separate"), Icons.Outlined.GraphicEq, "waveform"),
    BottomTabItem(L("模型库", "模型庫", "モデル", "Models"), Icons.Outlined.Storage, "square.stack.3d.up"),
    BottomTabItem(L("历史", "歷史", "履歴", "History"), Icons.Outlined.History, "clock.arrow.circlepath"),
)

@Composable
fun MainShell(viewModel: MainViewModel = viewModel { MainViewModel() }) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val modelStates by viewModel.modelStates.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    // 系统「减弱动态效果 / 移除动画」：注入全局 LocalReduceMotion，全部动效自动降级
    val systemReduce = remember {
        runCatching { com.daijin.voiceext.platform.isReduceMotionEnabled() }.getOrDefault(false)
    }
    // 触感门控：设置页开关直接作用于 Compose 的 LocalHapticFeedback（配合 AppHaptics 的平台触感）
    val hapticDelegate = LocalHapticFeedback.current
    val gatedHaptic = remember(hapticDelegate, settings.haptic) {
        com.daijin.voiceext.core.haptic.GatedHaptic(hapticDelegate, settings.haptic)
    }
    CompositionLocalProvider(
        LocalReduceMotion provides systemReduce,
        LocalHapticFeedback provides gatedHaptic,
    ) {
    val snackbar = remember { SnackbarHostState() }
    val backdrop = rememberLayerBackdrop()
    val reduceMotion = LocalReduceMotion.current
    var showCancelConfirm by remember { mutableStateOf(false) }

    val currentJob = uiState.jobs.firstOrNull { it.id == uiState.currentJobId }
    val overlay = when {
        uiState.settingsOpen -> Overlay.SETTINGS
        currentJob == null -> Overlay.NONE
        currentJob.status == JobStatus.DONE -> Overlay.RESULT
        currentJob.status == JobStatus.FAILED ||
            currentJob.status == JobStatus.CANCELED -> Overlay.NONE
        else -> Overlay.PROCESSING
    }

    // 系统返回键/手势：设置层退回主界面，结果层退回列表，处理中先确认再取消
    NavigationBackHandlerFor(
        enabled = uiState.settingsOpen,
        onBackCompleted = { viewModel.closeSettings() },
        onBackCancelled = { },
    )
    NavigationBackHandlerFor(
        enabled = !uiState.settingsOpen && overlay == Overlay.RESULT,
        onBackCompleted = { viewModel.clearCurrent() },
        onBackCancelled = { },
    )
    NavigationBackHandlerFor(
        enabled = !uiState.settingsOpen && overlay == Overlay.PROCESSING,
        onBackCompleted = { showCancelConfirm = true },
        onBackCancelled = { },
    )

    // 音频选择：Android 走 SAF（拷入沙盒），iOS 走 UIDocumentPicker（asCopy）
    val audioPicker = rememberAudioPicker { picked ->
        picked?.let(viewModel::pickAudio)
    }

    // 提示事件流：iOS 走原生 HUD（IosToast），Android 走 Material Snackbar；连发不覆盖、同文案可重复
    LaunchedEffect(Unit) {
        viewModel.notices.collect { message ->
            if (isIosPlatform) {
                showToast(message)
            } else {
                launch { snackbar.showSnackbar(message) }
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // 底层：主界面。二级页面/弹窗打开时，这一层整体弹性缩小 + 圆角 + 动态模糊（一镜到底）
        ElasticUnderlay(
            active = overlay != Overlay.NONE || uiState.pendingAudio != null,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .then(if (isIosPlatform) Modifier else Modifier.layerBackdrop(backdrop)),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    AnimatedContent(
                        targetState = uiState.currentTab,
                        transitionSpec = {
                            val push = targetState > initialState
                            if (reduceMotion) {
                                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                            } else {
                                val spec = Motion.elasticSpring<androidx.compose.ui.unit.IntOffset>()
                                (slideInHorizontally(spec) { if (push) it / 10 else -it / 10 } +
                                    fadeIn(tween(Motion.STANDARD_MS, easing = Motion.standardEasing))) togetherWith
                                    (slideOutHorizontally(spec) { if (push) -it / 12 else it / 12 } +
                                        fadeOut(tween(Motion.QUICK_MS)))
                            }
                        },
                        label = "tab",
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxHeight()
                            .fillMaxWidth(),
                    ) { tab ->
                        when (tab) {
                            1 -> ModelsScreen(
                                states = modelStates,
                                verifyingId = uiState.verifyingId,
                                verifyReport = uiState.verifyReport,
                                onDownload = viewModel::downloadModel,
                                onImport = viewModel::importModel,
                                onRemove = viewModel::removeModel,
                                onVerify = viewModel::verifyModel,
                                onDismissVerify = viewModel::dismissVerifyReport,
                                onCancelDownload = viewModel::cancelDownload,
                                reselectTick = uiState.reselectTick,
                            )
                            2 -> HistoryScreen(
                                jobs = uiState.jobs,
                                onOpen = viewModel::openJob,
                                onDelete = viewModel::deleteJob,
                                onGoImport = {
                                    viewModel.setTab(0)
                                    audioPicker()
                                },
                                reselectTick = uiState.reselectTick,
                                modifier = Modifier.padding(bottom = 96.dp),
                            )
                            else -> HomeScreen(
                                jobs = uiState.jobs,
                                onImportClick = { audioPicker() },
                                onOpenJob = viewModel::openJob,
                                onDeleteJob = viewModel::deleteJob,
                                onOpenSettings = viewModel::openSettings,
                                reselectTick = uiState.reselectTick,
                                queueOrder = uiState.queueOrder,
                                queuePaused = uiState.queuePaused,
                                onToggleQueuePause = viewModel::toggleQueuePause,
                                onMoveQueued = viewModel::moveQueuedJob,
                                modifier = Modifier.padding(bottom = 96.dp),
                            )
                        }
                    }
                }

                // 底栏：Android 原版液态玻璃自绘底栏；iOS 26+ 系统原生 UITabBar
                AnimatedVisibility(
                    visible = overlay == Overlay.NONE,
                    enter = if (reduceMotion) fadeIn(tween(0))
                    else slideInVertically(Motion.elasticSpring()) { it } + fadeIn(tween(Motion.QUICK_MS)),
                    exit = if (reduceMotion) fadeOut(tween(0))
                    else slideOutVertically(tween(Motion.STANDARD_MS, easing = Motion.standardEasing)) { it } +
                        fadeOut(tween(Motion.QUICK_MS)),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    PlatformBottomBar(
                        tabs = mainTabs(),
                        selectedTab = uiState.currentTab,
                        onTabSelected = { tab ->
                            viewModel.setTab(tab)
                            viewModel.clearCurrent()
                        },
                        onTabReselected = viewModel::reselectTab,
                        backdrop = backdrop,
                        modifier = Modifier,
                    )
                }
            }
        }

        // 二级页面：与底层同一镜头连续推入/收回（弹性缩放 + 淡入 + 轻微视差）
        AnimatedContent(
            targetState = overlay,
            transitionSpec = {
                val push = targetState.depth >= initialState.depth
                ElasticTransitions.enter(push, reduceMotion) togetherWith
                    ElasticTransitions.exit(push, reduceMotion)
            },
            label = "scene",
            modifier = Modifier.fillMaxSize(),
        ) { scene ->
            when (scene) {
                Overlay.NONE -> Box(Modifier.fillMaxSize())
                Overlay.SETTINGS -> Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .statusBarsPadding(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxHeight()
                            .fillMaxWidth(),
                    ) {
                        SettingsScreen(
                            settings = settings,
                            crashLog = uiState.crashLog,
                            onTheme = viewModel::setTheme,
                            onHaptic = viewModel::setHaptic,
                            onAutoVerify = viewModel::setAutoVerify,
                            onThreads = viewModel::setThreads,
                            onOverlap = viewModel::setOverlap,
                            onLanguage = viewModel::setLanguage,
                            onMaterial = viewModel::setMaterial,
                            onKeepAlive = viewModel::setKeepAlive,
                            onFloatingBubble = viewModel::setFloatingBubble,
                            onLiveActivity = viewModel::setLiveActivity,
                            onBackgroundAudio = viewModel::setBackgroundAudio,
                            onPrivacyMode = viewModel::setPrivacyMode,
                            onPerfMode = viewModel::setPerfMode,
                            onExportFormat = viewModel::setExportFormat,
                            onExportNameOrder = viewModel::setExportNameOrder,
                            onAutoExport = viewModel::setAutoExport,
                            autoExportFolder = uiState.autoExportFolder,
                            onPickExportFolder = viewModel::pickExportFolder,
                            onClearExportFolder = viewModel::clearExportFolder,
                            floatingPermissionGranted = com.daijin.voiceext.platform.PlatformKeepAlive.hasFloatingPermission(),
                            onRequestFloatingPermission = { com.daijin.voiceext.platform.PlatformKeepAlive.requestFloatingPermission() },
                            onClearCache = viewModel::clearCache,
                            onEstimateCache = viewModel::estimateCacheBytes,
                            onClearCrashLog = viewModel::clearCrashLog,
                            onBack = viewModel::closeSettings,
                        )
                    }
                }
                Overlay.PROCESSING -> currentJob?.let { job ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .statusBarsPadding(),
                    ) {
                        ProcessingScreen(
                            job = job,
                            onCancel = { showCancelConfirm = true },
                            keepAliveActive = settings.keepAlive,
                        )
                    }
                }
                Overlay.RESULT -> currentJob?.let { job ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .statusBarsPadding(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Box(
                            Modifier
                                .widthIn(max = 640.dp)
                                .fillMaxHeight()
                                .fillMaxWidth(),
                        ) {
                            ResultScreen(
                                job = job,
                                onBack = viewModel::clearCurrent,
                                onExported = viewModel::notifyExportResult,
                                onRenameStem = { key, label -> viewModel.renameStem(job.id, key, label) },
                                exportFormat = settings.exportFormat,
                                exportNameOrder = settings.exportNameOrder,
                            )
                        }
                    }
                }
            }
        }

        // 删除撤销胶囊：3.5 秒窗口内可恢复
        AnimatedVisibility(
            visible = uiState.undoJobId != null && overlay == Overlay.NONE,
            enter = if (reduceMotion) fadeIn(tween(0))
            else slideInVertically(Motion.elasticSpring()) { it } + fadeIn(tween(Motion.QUICK_MS)),
            exit = slideOutVertically(tween(Motion.STANDARD_MS)) { it } + fadeOut(tween(Motion.QUICK_MS)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 92.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.inverseSurface)
                    .padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = L("已删除任务", "已刪除任務", "タスクを削除しました", "Task deleted"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                )
                TextButton(onClick = {
                    AppHaptics.impact(HapticKind.LIGHT)
                    viewModel.undoDelete()
                }) {
                    Text(
                        text = L("撤销", "復原", "元に戻す", "Undo"),
                        color = MaterialTheme.colorScheme.inversePrimary,
                    )
                }
            }
        }

        if (!isIosPlatform) {
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 92.dp),
            )
        }
    }

    if (uiState.pendingAudio != null) {
        NewJobSheet(
            audio = uiState.pendingAudio,
            selectedModelId = uiState.selectedModelId,
            modelStates = modelStates,
            onSelectModel = { id ->
                if (modelStates[id]?.status == com.daijin.voiceext.data.ModelStore.Status.READY) {
                    viewModel.selectModel(id)
                } else {
                    viewModel.notify("模型未就绪：请先到「模型库」下载")
                }
            },
            onDismiss = viewModel::pickAudioDismissed,
            onConfirm = { start, end -> viewModel.confirmJob(start, end) },
            onRename = viewModel::renamePendingAudio,
        )
    }

    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            title = { Text(L("取消这次分离？", "取消這次分離？", "分離を中止しますか？", "Cancel this job?")) },
            text = {
                Text(L("推理会在下一分块边界停止，已完成的进度不会保留。", "推理會在下一分塊邊界停止，已完成的進度不會保留。", "次のチャンク境界で停止します。進捗は保存されません。", "Inference stops at the next chunk boundary; progress will not be kept."))
            },
            confirmButton = {
                TextButton(onClick = {
                    showCancelConfirm = false
                    AppHaptics.notify(com.daijin.voiceext.platform.HapticNotify.WARNING)
                    viewModel.cancelCurrent()
                }) { Text(L("取消任务", "取消任務", "中止", "Cancel job")) }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirm = false }) {
                    Text(L("继续", "繼續", "続ける", "Keep going"))
                }
            },
        )
    }
}}

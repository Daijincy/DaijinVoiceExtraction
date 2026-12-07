package com.daijin.voiceext.ui.oobe

import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.data.ModelStore
import com.daijin.voiceext.ui.MainViewModel
import kotlinx.coroutines.launch

/**
 * 首次启动引导（对标参考 OnboardingFlow）：
 * 欢迎 → 离线隐私 → 模型准备（内联下载）→ 完成。
 */
@Composable
fun OnboardingScreen(viewModel: MainViewModel) {
    val pagerState = rememberPagerState(pageCount = { 4 })
    val scope = rememberCoroutineScope()
    val modelStates by viewModel.modelStates.collectAsStateWithLifecycle()
    val hq3 = CatalogModels.byId("mdx_inst_hq3")!!
    val hq3State = modelStates[hq3.id] ?: ModelStore.State()

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { page ->
            when (page) {
                0 -> OobePage(
                    icon = Icons.Outlined.GraphicEq,
                    title = "DaijinVoiceExtraction",
                    body = "把歌声拆开，留在本机。\n人声 · 伴奏 · 鼓 · 贝斯，一首歌拆成干净分轨。",
                )
                1 -> OobePage(
                    icon = Icons.Outlined.Lock,
                    title = "全程离线",
                    body = "音频不上传、不联网推理。\n模型下载到本机后，飞行模式也能分离。",
                )
                2 -> Column(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    OobeIcon(Icons.Outlined.Storage)
                    Text(
                        text = "准备第一个模型",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                    Text(
                        text = "推荐先下载 MDX Inst HQ 3（64MB），\n中低配设备的主力档。其余模型稍后可在模型库获取。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(18.dp),
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(
                                text = hq3.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(10.dp))
                            when (hq3State.status) {
                                ModelStore.Status.READY -> Text(
                                    text = "已就绪 · ${hq3State.sizeMb} MB",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                ModelStore.Status.DOWNLOADING -> {
                                    LinearProgressIndicator(
                                        progress = { hq3State.progress },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Text(
                                        text = "下载中 ${(hq3State.progress * 100).toInt()}% · ${hq3State.source}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                                else -> {
                                    if (hq3State.error != null) {
                                        Text(
                                            text = hq3State.error,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.padding(bottom = 8.dp),
                                        )
                                    }
                                    Button(onClick = { viewModel.downloadModel(hq3.id) }) {
                                        Text("下载 · ${hq3.downloadSizeMb} MB")
                                    }
                                }
                            }
                        }
                    }
                }
                else -> OobePage(
                    icon = Icons.Outlined.RocketLaunch,
                    title = "准备就绪",
                    body = "选一首歌，点「开始分离」。\n首次分离建议插电、保持应用在前台。",
                )
            }
        }

        // 指示点
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            repeat(4) { i ->
                val active = pagerState.currentPage == i
                Box(
                    Modifier
                        .padding(horizontal = 4.dp)
                        .height(7.dp)
                        .width(if (active) 22.dp else 7.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                        ),
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { viewModel.finishOnboarding() }) {
                Text("跳过")
            }
            Spacer(Modifier.weight(1f))
            if (pagerState.currentPage < 3) {
                OutlinedButton(onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage(
                            pagerState.currentPage + 1,
                            animationSpec = spring(),
                        )
                    }
                }) { Text("下一步") }
            } else {
                Button(onClick = { viewModel.finishOnboarding() }) {
                    Text("开始使用", modifier = Modifier.padding(horizontal = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun OobePage(icon: ImageVector, title: String, body: String) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        OobeIcon(icon)
        Text(
            text = title,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun OobeIcon(icon: ImageVector) {
    Box(
        Modifier
            .size(96.dp)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.colorScheme.tertiary,
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
    }
}
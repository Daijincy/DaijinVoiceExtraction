package com.daijin.voiceext.ui.oobe

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.os.Build
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daijin.voiceext.R
import androidx.compose.runtime.collectAsState
import com.daijin.voiceext.ui.MainViewModel
import kotlinx.coroutines.delay

/**
 * OOBE：欢迎（logo 动画）→ 语言 → 协议 → 基础设置 → 完成。
 * 时序对齐参考应用：logo 0.848→1 + 透明度 0→1 + 模糊 24dp→0 + 自下 30dp 上浮，
 * 光晕慢呼吸，按钮滞后 260ms 落下。
 */
private val OobeEase = CubicBezierEasing(0.16f, 0f, 0f, 1f)

private enum class Step { Welcome, Language, Privacy, Basics, Done }

@Composable
fun OnboardingScreen(viewModel: MainViewModel) {
    var step by remember { mutableIntStateOf(0) }
    var languageZh by remember { mutableStateOf(true) }
    var privacyAgreed by remember { mutableStateOf(false) }
    val saved by viewModel.settings.collectAsState()
    var autoVerify by remember { mutableStateOf(saved.autoVerify) }
    var glassOn by remember { mutableStateOf(saved.glassOn) }

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFFEAF2FF), Color(0xFFF7FAFF), Color(0xFFEFF4FB)),
                ),
            ),
    ) {
        OobeGlow()

        AnimatedContent(
            targetState = Step.entries[step.coerceIn(0, Step.entries.lastIndex)],
            transitionSpec = {
                (slideInHorizontally(tween(340, easing = OobeEase)) { it / 6 } + fadeIn(tween(300)))
                    .togetherWith(
                        slideOutHorizontally(tween(300, easing = OobeEase)) { -it / 8 } + fadeOut(tween(200)),
                    )
            },
            label = "oobe",
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            when (page) {
                Step.Welcome -> WelcomePage(onNext = { step = 1 })
                Step.Language -> LanguagePage(zh = languageZh, onPick = { languageZh = it }, onNext = { step = 2 })
                Step.Privacy -> PrivacyPage(agreed = privacyAgreed, onToggle = { privacyAgreed = it }, onNext = { step = 3 })
                Step.Basics -> BasicsPage(
                    autoVerify = autoVerify,
                    glassOn = glassOn,
                    onAutoVerify = { autoVerify = it },
                    onGlass = { glassOn = it },
                    onNext = { step = 4 },
                )
                Step.Done -> DonePage(onStart = {
                    viewModel.setAutoVerify(autoVerify)
                    viewModel.setGlassOn(glassOn)
                    viewModel.finishOnboarding()
                })
            }
        }

        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 104.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Step.entries.forEachIndexed { index, _ ->
                val active = index == step
                Box(
                    Modifier
                        .size(if (active) 18.dp else 6.dp, 6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (active) Color(0xFF3B5BDB) else Color(0xFF3B5BDB).copy(alpha = 0.22f),
                        ),
                )
            }
        }
    }
}

@Composable
private fun OobeGlow() {
    val transition = rememberInfiniteTransition(label = "glow")
    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3200, easing = OobeEase), RepeatMode.Reverse),
        label = "breath",
    )
    Canvas(Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height * 0.34f)
        val radius = size.minDimension * (0.55f + 0.05f * breath)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF7EA6FF).copy(alpha = 0.30f + 0.10f * breath),
                    Color(0xFFB7D2FF).copy(alpha = 0.12f),
                    Color.Transparent,
                ),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
        listOf(0.30f, 0.42f).forEachIndexed { i, f ->
            drawCircle(
                color = Color.White.copy(alpha = (0.55f - i * 0.18f) * (0.6f + 0.4f * breath)),
                radius = size.minDimension * f * (1f + 0.02f * breath),
                center = center,
                style = Stroke(width = 1.2.dp.toPx()),
            )
        }
    }
}

@Composable
private fun WelcomePage(onNext: () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(60)
        shown = true
    }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(460), label = "logoAlpha")
    val scale by animateFloatAsState(if (shown) 1f else 0.848f, spring(0.62f, 210f, 0.72f), label = "logoScale")
    val blurRadius by animateFloatAsState(if (shown) 0f else 24f, tween(620), label = "logoBlur")
    val rise by animateDpAsState(if (shown) 0.dp else 30.dp, tween(680, easing = OobeEase), label = "logoRise")
    val buttonAlpha by animateFloatAsState(if (shown) 1f else 0f, tween(520, delayMillis = 260), label = "btnAlpha")
    val buttonRise by animateDpAsState(
        if (shown) 0.dp else 22.dp,
        tween(560, delayMillis = 260, easing = OobeEase),
        label = "btnRise",
    )

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .graphicsLayer {
                    this.alpha = alpha
                    scaleX = scale
                    scaleY = scale
                    translationY = rise.toPx()
                }
                .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(blurRadius.dp) else Modifier),
        ) {
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = Color.White,
                shadowElevation = 10.dp,
                modifier = Modifier.size(112.dp),
            ) {
                Box(Modifier.padding(10.dp)) {
                    Image(
                        painter = painterResource(R.drawable.ic_logo),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(
            text = "Daijin 人声分离",
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF1D2B4F),
            modifier = Modifier
                .graphicsLayer {
                    this.alpha = alpha
                    translationY = rise.toPx()
                }
                .then(
                    if (Build.VERSION.SDK_INT >= 31) Modifier.blur((blurRadius * 0.6f).dp) else Modifier,
                ),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "本地离线 · 三种模型 · 人声与伴奏一次分开",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF5A6B90),
            modifier = Modifier.graphicsLayer { this.alpha = alpha },
        )
        Spacer(Modifier.weight(1.05f))
        GlassRoundButton(
            onClick = onNext,
            modifier = Modifier
                .graphicsLayer {
                    this.alpha = buttonAlpha
                    translationY = buttonRise.toPx()
                }
                .padding(bottom = 96.dp),
        )
    }
}

@Composable
private fun GlassRoundButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(84.dp)
            .clip(RoundedCornerShape(50))
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.25f)),
                ),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.ArrowForward,
            contentDescription = "开始",
            tint = Color(0xFF3C4A66),
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun LanguagePage(zh: Boolean, onPick: (Boolean) -> Unit, onNext: () -> Unit) {
    OobeScaffold(
        icon = { Icon(Icons.Outlined.Language, null, Modifier.size(56.dp), tint = Color(0xFF3B6DF6)) },
        title = "设置语言",
        subtitle = "选择你要使用的语言",
        onNext = onNext,
    ) {
        OobeChoiceCard("简体中文", selected = zh) { onPick(true) }
        Spacer(Modifier.height(10.dp))
        OobeChoiceCard("English", selected = !zh) { onPick(false) }
    }
}

@Composable
private fun PrivacyPage(agreed: Boolean, onToggle: (Boolean) -> Unit, onNext: () -> Unit) {
    OobeScaffold(
        title = "协议与声明",
        subtitle = "你需要同意《隐私说明》才可继续使用。\n音频不上传，全部分离在本机完成。",
        onNext = onNext,
        enabled = agreed,
    ) {
        OobeChoiceCard("《Daijin 人声分离隐私说明》", selected = false, chevron = true) {}
        Spacer(Modifier.height(28.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onToggle(!agreed) }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (agreed) Color(0xFF3B6DF6) else Color(0xFFD7DEEA)),
                contentAlignment = Alignment.Center,
            ) {
                if (agreed) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = Color.White)
            }
            Text(
                text = "我已阅读并同意《隐私说明》",
                modifier = Modifier.padding(start = 12.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFF1D2B4F),
            )
        }
    }
}

@Composable
private fun BasicsPage(
    autoVerify: Boolean,
    glassOn: Boolean,
    onAutoVerify: (Boolean) -> Unit,
    onGlass: (Boolean) -> Unit,
    onNext: () -> Unit,
) {
    OobeScaffold(
        icon = { Icon(Icons.Outlined.Settings, null, Modifier.size(56.dp), tint = Color(0xFF3B6DF6)) },
        title = "基础设置",
        subtitle = "以下选项会作为应用的初始偏好，之后随时可以在设置里修改。",
        onNext = onNext,
    ) {
        Surface(shape = RoundedCornerShape(24.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                OobeSwitchRow("自动校验模型", "下载或导入后立即检查权重是否完整", autoVerify, onAutoVerify)
                OobeSwitchRow("玻璃材质效果", "底栏与卡片的实时模糊背景", glassOn, onGlass)
            }
        }
    }
}

@Composable
private fun DonePage(onStart: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = Color.White,
            shadowElevation = 10.dp,
            modifier = Modifier.size(112.dp),
        ) {
            Box(Modifier.padding(10.dp)) {
                Image(
                    painter = painterResource(R.drawable.ic_logo),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("设置已完成", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1D2B4F))
        Spacer(Modifier.height(10.dp))
        Text(
            "先去「模型库」下载一个权重，\n再回到「分离」导入音频或视频。",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF5A6B90),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1.15f))
        PrimaryPillButton("开始使用", enabled = true, onClick = onStart)
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
private fun OobeScaffold(
    title: String,
    subtitle: String,
    onNext: () -> Unit,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(64.dp))
        if (icon != null) {
            icon()
            Spacer(Modifier.height(18.dp))
        }
        Text(
            text = title,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF111318),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF8A8F98),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(30.dp))
        Column(Modifier.verticalScroll(rememberScrollState())) { content() }
        Spacer(Modifier.weight(1f))
        PrimaryPillButton("继续", enabled = enabled, onClick = onNext)
        Spacer(Modifier.height(92.dp))
    }
}

@Composable
private fun PrimaryPillButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(50))
            .background(if (enabled) Color(0xFFEAF1FF) else Color(0xFFF1F4F9))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) Color(0xFF2C4A8A) else Color(0xFFB6BECF),
        )
    }
}

@Composable
private fun OobeChoiceCard(text: String, selected: Boolean, chevron: Boolean = false, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color.White,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                color = Color(0xFF15171C),
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF3B6DF6)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), tint = Color.White)
                }
            }
            if (chevron) {
                Icon(Icons.Outlined.ArrowForward, null, Modifier.size(20.dp), tint = Color(0xFFB8C0CE))
            }
        }
    }
}

@Composable
private fun OobeSwitchRow(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color(0xFF15171C))
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF8A8F98),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

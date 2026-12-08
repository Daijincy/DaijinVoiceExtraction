package com.daijin.voiceext

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daijin.voiceext.core.theme.DaijinTheme
import com.daijin.voiceext.ui.MainShell
import com.daijin.voiceext.ui.MainViewModel
import com.daijin.voiceext.ui.oobe.OnboardingScreen
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MainViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val dark = when (settings.themeMode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }
            DaijinTheme(darkTheme = dark, hapticEnabled = settings.haptic) {
                // 界面构建/首帧异常不再静默闪退：转成可见错误页，并把栈写到 crash 日志
                try {
                    if (settings.onboarded) MainShell(vm) else OnboardingScreen(vm)
                } catch (t: Throwable) {
                    StartupErrorPage(t, onRetry = { recreate() })
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun StartupErrorPage(error: Throwable, onRetry: () -> Unit) {
    val detail = androidx.compose.runtime.remember(error) {
        val sw = StringWriter()
        error.printStackTrace(PrintWriter(sw))
        runCatching {
            File(filesDir, "last_start_error.txt").writeText(sw.toString())
        }
        sw.toString()
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("启动失败", style = MaterialTheme.typography.headlineSmall)
            Text(
                "错误已写入 last_start_error.txt，可在设置里查看或反馈。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(detail, style = MaterialTheme.typography.bodySmall)
            Text(
                "点此重试",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp),
            )
            androidx.compose.material3.Button(onClick = onRetry) { Text("重试") }
        }
    }
}

package com.daijin.voiceext

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daijin.voiceext.core.theme.DaijinTheme
import com.daijin.voiceext.ui.MainShell
import com.daijin.voiceext.ui.MainViewModel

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
                if (settings.onboarded) {
                    MainShell(vm)
                } else {
                    com.daijin.voiceext.ui.oobe.OnboardingScreen(vm)
                }
            }
        }
    }
}
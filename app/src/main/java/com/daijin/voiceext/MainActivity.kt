package com.daijin.voiceext

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.daijin.voiceext.core.theme.DaijinTheme
import com.daijin.voiceext.ui.MainShell

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DaijinTheme {
                MainShell()
            }
        }
    }
}

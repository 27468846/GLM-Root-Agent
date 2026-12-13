package com.example.glmrootagent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import com.example.glmrootagent.core.settings.SettingsStore
import com.example.glmrootagent.ui.AgentTheme
import com.example.glmrootagent.ui.BgDeep
import com.example.glmrootagent.ui.AppShell

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settingsStore = SettingsStore(this)
        setContent {
            AgentTheme(dark = false) {
                Surface(color = BgDeep) {
                    AppShell(settingsStore)
                }
            }
        }
    }
}

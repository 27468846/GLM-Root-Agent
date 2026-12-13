package com.example.glmrootagent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.glmrootagent.core.settings.SettingsStore
import com.example.glmrootagent.ui.automation.AutomationScreen
import com.example.glmrootagent.ui.chat.ChatScreen
import com.example.glmrootagent.ui.files.FileBrowserScreen
import com.example.glmrootagent.ui.settings.SettingsScreen
import com.example.glmrootagent.ui.skills.SkillsHubScreen
import com.example.glmrootagent.ui.terminal.TerminalScreen

/**
 * 底部导航壳层：对话 / 终端 / 文件 / 技能 / 设置。
 * 每个 tab 独立保留自己的 ViewModel，切回来不会丢状态。
 */
@Composable
fun AppShell(settingsStore: SettingsStore) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var terminalSeed by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(BgDeep)
            .statusBarsPadding()
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (tab) {
                0 -> ChatScreen(onOpenSettings = { tab = 5 })
                1 -> TerminalScreen(
                    seedCommand = terminalSeed,
                    onSeedConsumed = { terminalSeed = null }
                )
                2 -> FileBrowserScreen(
                    onOpenInTerminal = { path ->
                        terminalSeed = "cd \"$path\" && pwd"
                        tab = 1
                    }
                )
                3 -> SkillsHubScreen()
                4 -> AutomationScreen()
                else -> SettingsScreen(settingsStore, onBack = { tab = 0 })
            }
        }

        HorizontalDivider(color = BorderSoft, thickness = 0.5.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .background(BgPanel)
                .navigationBarsPadding()
                .height(54.dp)
        ) {
            TABS.forEachIndexed { index, item ->
                val selected = tab == index
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clickable { tab = index },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            item.glyph,
                            color = if (selected) Accent else TextSecondary,
                            fontSize = 16.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                    Text(
                        item.label,
                        color = if (selected) Accent else TextSecondary,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
            }
        }
    }
}

private data class TabItem(val label: String, val glyph: String)

private val TABS = listOf(
    TabItem("对话", "◆"),
    TabItem("终端", ">_"),
    TabItem("文件", "▤"),
    TabItem("能力", "✦"),
    TabItem("自动", "⏱"),
    TabItem("设置", "⚙")
)
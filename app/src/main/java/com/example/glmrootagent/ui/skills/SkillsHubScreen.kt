package com.example.glmrootagent.ui.skills

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.glmrootagent.ui.Accent
import com.example.glmrootagent.ui.AccentSoft
import com.example.glmrootagent.ui.diagnostics.DiagnosticsPane
import com.example.glmrootagent.ui.BgDeep
import com.example.glmrootagent.ui.BorderSoft
import com.example.glmrootagent.ui.TextSecondary
import com.example.glmrootagent.ui.mcp.McpPane
import com.example.glmrootagent.ui.prompts.PromptPane
import com.example.glmrootagent.ui.usage.UsageScreen

/**
 * 「能力」聚合页：技能 / MCP / 用量。
 * 把这几块放在一起，是因为它们都回答同一个问题——这台手机上的 Agent 现在能做什么。
 */
@Composable
fun SkillsHubScreen() {
    var mode by rememberSaveable { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().background(BgDeep)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Segment("技能", mode == 0) { mode = 0 }
            Segment("MCP", mode == 1) { mode = 1 }
            Segment("模板", mode == 2) { mode = 2 }
            Segment("用量", mode == 3) { mode = 3 }
            Segment("体检", mode == 4) { mode = 4 }
        }
        Box(Modifier.fillMaxSize()) {
            when (mode) {
                0 -> SkillsScreen()
                1 -> McpPane()
                2 -> PromptPane()
                3 -> UsageScreen(onBack = { mode = 0 })
                else -> DiagnosticsPane()
            }
        }
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Accent else TextSecondary,
        fontSize = 12.sp,
        modifier = Modifier
            .background(if (selected) AccentSoft else Color.Transparent, RoundedCornerShape(8.dp))
            .border(1.dp, if (selected) Accent else BorderSoft, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    )
}
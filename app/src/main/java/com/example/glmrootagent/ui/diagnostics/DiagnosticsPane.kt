package com.example.glmrootagent.ui.diagnostics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.glmrootagent.ui.Accent
import com.example.glmrootagent.ui.BgDeep
import com.example.glmrootagent.ui.BgPanel
import com.example.glmrootagent.ui.BorderSoft
import com.example.glmrootagent.ui.Danger
import com.example.glmrootagent.ui.Success
import com.example.glmrootagent.ui.TextPrimary
import com.example.glmrootagent.ui.TextSecondary

@Composable
fun DiagnosticsPane(viewModel: DiagnosticsViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(Unit) {
        if (state.checks.isEmpty()) viewModel.runChecks()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(BgDeep)
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("设备体检", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "每项都是实测，不是猜的：拿不到就标黄或标红",
                    color = TextSecondary,
                    fontSize = 10.sp
                )
            }
            Box(
                Modifier
                    .background(Accent, RoundedCornerShape(8.dp))
                    .clickable { viewModel.runChecks() }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(if (state.running) "检测中…" else "重新检测", color = Color.White, fontSize = 11.sp)
            }
        }

        state.checks.forEach { check ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    Modifier
                        .padding(top = 4.dp)
                        .size(8.dp)
                        .background(levelColor(check.level), CircleShape)
                )
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(check.title, color = TextPrimary, fontSize = 13.sp)
                    Text(check.detail, color = TextSecondary, fontSize = 11.sp)
                    if (check.actionLabel != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            check.actionLabel,
                            color = Accent,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .border(1.dp, BorderSoft, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .background(BgPanel, RoundedCornerShape(10.dp))
                .padding(12.dp)
        ) {
            Text("说明", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text(
                "体检只读：不写文件、不改系统开关。红色项会直接影响工具能不能用，" +
                    "黄色项只是能力受限（比如没 root 就不能改 Wi-Fi 开关）。",
                color = TextSecondary,
                fontSize = 10.sp
            )
        }
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
            Text(
                "Agent 版本 0.5.0",
                color = TextSecondary,
                fontSize = 10.sp
            )
        }
        Spacer(Modifier.height(20.dp))
    }
}

private fun levelColor(level: DiagnosticsViewModel.Level): Color = when (level) {
    DiagnosticsViewModel.Level.OK -> Success
    DiagnosticsViewModel.Level.WARN -> Color(0xFFFF9A2E)
    DiagnosticsViewModel.Level.FAIL -> Danger
    DiagnosticsViewModel.Level.RUNNING -> TextSecondary
}
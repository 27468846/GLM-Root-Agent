package com.example.glmrootagent.ui.usage

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.glmrootagent.core.usage.UsageStore
import com.example.glmrootagent.ui.Accent
import com.example.glmrootagent.ui.AccentSoft
import com.example.glmrootagent.ui.BgDeep
import com.example.glmrootagent.ui.BgPanel
import com.example.glmrootagent.ui.BorderSoft
import com.example.glmrootagent.ui.Danger
import com.example.glmrootagent.ui.Success
import com.example.glmrootagent.ui.TextPrimary
import com.example.glmrootagent.ui.TextSecondary

@Composable
fun UsageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { UsageStore(context) }
    var refreshKey by remember { mutableIntStateOf(0) }
    val records = remember(refreshKey) { store.all() }
    val days = remember(refreshKey) { store.lastDays(7) }
    val models = remember(refreshKey) { store.byModel() }
    val today = days.lastOrNull()

    Column(Modifier.fillMaxSize().background(BgDeep)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "‹",
                color = TextPrimary,
                fontSize = 22.sp,
                modifier = Modifier.clickable(onClick = onBack).padding(horizontal = 8.dp)
            )
            Text("用量统计", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(
                "清空",
                color = Danger,
                fontSize = 11.sp,
                modifier = Modifier.clickable {
                    store.clear()
                    refreshKey++
                }.padding(4.dp)
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            if (records.isEmpty()) {
                Spacer(Modifier.height(60.dp))
                Text("还没有调用记录", color = TextPrimary, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "聊一轮、跑一次定时任务，这里就会记一条：时间、模型、估算 token、耗时、成功与否。",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                return@Column
            }

            // 今日概览
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Metric("今日请求", "${today?.requests ?: 0}", "次", Accent, Modifier.weight(1f))
                Metric("今日 token", "${today?.tokens ?: 0}", "估算", TextPrimary, Modifier.weight(1f))
                Metric(
                    "成功率",
                    successRate(today?.requests ?: 0, today?.failed ?: 0),
                    "今日",
                    Success,
                    Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(14.dp))

            SectionTitle("近 7 天 token")
            TokenChart(days)
            Spacer(Modifier.height(6.dp))
            Text(
                "总请求 ${records.size} · 总 token ${records.sumOf { it.promptTokens + it.completionTokens }}（全部为字符估算，非账单）",
                color = TextSecondary,
                fontSize = 10.sp
            )

            Spacer(Modifier.height(16.dp))
            SectionTitle("按模型")
            models.forEach { stat ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stat.model.ifBlank { "（未记录）" },
                        color = TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text("${stat.requests} 次", color = TextSecondary, fontSize = 11.sp)
                    Spacer(Modifier.width(12.dp))
                    Text("${stat.tokens} tok", color = TextSecondary, fontSize = 11.sp)
                }
                HorizontalDivider(color = BorderSoft, thickness = 0.5.dp)
            }

            Spacer(Modifier.height(16.dp))
            SectionTitle("最近记录")
            records.takeLast(12).reversed().forEach { record ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        android.text.format.DateFormat.format("MM-dd HH:mm", record.at).toString(),
                        color = TextSecondary,
                        fontSize = 10.sp,
                        modifier = Modifier.width(78.dp)
                    )
                    Text(
                        record.kind,
                        color = Accent,
                        fontSize = 10.sp,
                        modifier = Modifier.width(46.dp)
                    )
                    Text(
                        "${record.promptTokens}+${record.completionTokens} tok",
                        color = TextPrimary,
                        fontSize = 10.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "${record.millis / 1000.0}s",
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                    Text(
                        if (record.ok) " ok" else " 失败",
                        color = if (record.ok) Success else Danger,
                        fontSize = 10.sp
                    )
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

private fun successRate(requests: Int, failed: Int): String {
    if (requests == 0) return "-"
    val rate = (requests - failed) * 100 / requests
    return "$rate%"
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Metric(
    label: String,
    value: String,
    unit: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .background(BgPanel, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Text(label, color = TextSecondary, fontSize = 10.sp)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = color, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(3.dp))
            Text(unit, color = TextSecondary, fontSize = 9.sp)
        }
    }
}

@Composable
private fun TokenChart(days: List<UsageStore.DayStat>) {
    val max = (days.maxOfOrNull { it.tokens } ?: 0).coerceAtLeast(1)
    Box(
        Modifier
            .fillMaxWidth()
            .height(130.dp)
            .background(BgPanel, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Column(Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxWidth().weight(1f)) {
                val count = days.size.coerceAtLeast(1)
                val slot = size.width / count
                val barWidth = slot * 0.46f
                days.forEachIndexed { index, stat ->
                    val ratio = stat.tokens.toFloat() / max
                    val barHeight = (size.height - 4f) * ratio.coerceIn(0f, 1f)
                    val left = slot * index + (slot - barWidth) / 2f
                    val top = size.height - barHeight
                    drawRoundRect(
                        color = if (stat.day == days.last().day) Accent else Accent.copy(alpha = 0.35f),
                        topLeft = Offset(left, top),
                        size = Size(barWidth, barHeight.coerceAtLeast(1f)),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth()) {
                days.forEach { stat ->
                    Text(
                        stat.day.substring(5),
                        color = TextSecondary,
                        fontSize = 8.sp,
                        modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
}
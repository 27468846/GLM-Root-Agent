package com.example.glmrootagent.ui.automation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.glmrootagent.core.schedule.Schedule
import com.example.glmrootagent.ui.Accent
import com.example.glmrootagent.ui.AccentSoft
import com.example.glmrootagent.ui.BgDeep
import com.example.glmrootagent.ui.BgElevated
import com.example.glmrootagent.ui.BgPanel
import com.example.glmrootagent.ui.BorderSoft
import com.example.glmrootagent.ui.Danger
import com.example.glmrootagent.ui.Success
import com.example.glmrootagent.ui.TextPrimary
import com.example.glmrootagent.ui.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun AutomationScreen(viewModel: AutomationViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    var draft by remember { mutableStateOf<Schedule?>(null) }
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(state.toast) {
        if (state.toast != null) {
            delay(2400)
            viewModel.consumeToast()
        }
    }

    Box(Modifier.fillMaxSize().background(BgDeep)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("自动化", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "到点后台跑一轮，结果进通知和这里",
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                }
                Text(
                    "新建",
                    color = Accent,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            draft = Schedule(title = "", prompt = "", hour = 8, minute = 0)
                        }
                        .padding(8.dp)
                )
            }

            if (state.items.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(40.dp))
                    Text("还没有定时任务", color = TextPrimary, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "比如：每天早上 8 点汇总昨天的崩溃日志；\n每晚 23 点把电池和内存状态写到一条记录里。",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "点右上角「新建」开始",
                        color = Accent,
                        fontSize = 12.sp
                    )
                }
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(state.items, key = { it.id }) { schedule ->
                        ScheduleRow(
                            schedule = schedule,
                            running = schedule.id in state.running,
                            onToggle = { viewModel.toggle(schedule) },
                            onEdit = { draft = schedule },
                            onRun = { viewModel.runNow(schedule) },
                            onDelete = { viewModel.delete(schedule.id) }
                        )
                        HorizontalDivider(color = BorderSoft, thickness = 0.5.dp)
                    }
                }
            }
        }

        state.toast?.let { toast ->
            Box(Modifier.fillMaxSize().padding(bottom = 90.dp), contentAlignment = Alignment.BottomCenter) {
                Text(
                    toast,
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .background(Color(0xCC1D2129), RoundedCornerShape(8.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }

    draft?.let { editing ->
        ScheduleEditor(
            initial = editing,
            onDismiss = { draft = null },
            onSave = {
                viewModel.save(it)
                draft = null
            }
        )
    }
}

@Composable
private fun ScheduleRow(
    schedule: Schedule,
    running: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onRun: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .background(if (schedule.enabled) AccentSoft else BgElevated, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    AutomationViewModel.clock(schedule),
                    color = if (schedule.enabled) Accent else TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(schedule.title, color = TextPrimary, fontSize = 14.sp, maxLines = 1)
                Text(
                    when {
                        running -> "正在运行…"
                        schedule.lastRunAt > 0L ->
                            (if (schedule.lastOk) "上次成功 · " else "上次失败 · ") +
                                android.text.format.DateFormat.format("MM-dd HH:mm", schedule.lastRunAt)
                        else -> "还没跑过"
                    },
                    color = if (schedule.lastRunAt > 0L && !schedule.lastOk) Danger else TextSecondary,
                    fontSize = 10.sp
                )
            }
            Switch(
                checked = schedule.enabled,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = Accent,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = BorderSoft
                )
            )
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Text(schedule.prompt, color = TextSecondary, fontSize = 11.sp)
            if (schedule.lastResult.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "上次结果",
                    color = TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    schedule.lastResult.take(600),
                    color = TextSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BgPanel, RoundedCornerShape(8.dp))
                        .padding(8.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("立即运行", Accent) { onRun() }
                Pill("编辑", TextPrimary) { onEdit() }
                Pill("删除", Danger) { onDelete() }
            }
        }
    }
}

@Composable
private fun Pill(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        color = color,
        fontSize = 11.sp,
        modifier = Modifier
            .border(1.dp, BorderSoft, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

@Composable
private fun ScheduleEditor(
    initial: Schedule,
    onDismiss: () -> Unit,
    onSave: (Schedule) -> Unit
) {
    var title by remember { mutableStateOf(initial.title) }
    var prompt by remember { mutableStateOf(initial.prompt) }
    var hour by remember { mutableStateOf(initial.hour.toString()) }
    var minute by remember { mutableStateOf(initial.minute.toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxSize()
                .background(BgDeep)
                .imePadding()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (initial.title.isBlank()) "新建定时任务" else "编辑定时任务",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "取消",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp)
                )
                Text(
                    "保存",
                    color = Accent,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable {
                            val h = hour.toIntOrNull()
                            val m = minute.toIntOrNull()
                            if (h == null || m == null || h !in 0..23 || m !in 0..59) {
                                error = "时间要填 0-23 时、0-59 分"
                            } else if (title.isBlank() || prompt.isBlank()) {
                                error = "标题和内容都要填"
                            } else {
                                onSave(initial.copy(title = title.trim(), prompt = prompt.trim(), hour = h, minute = m))
                            }
                        }
                        .padding(8.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("标题", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = hour,
                    onValueChange = { hour = it.filter(Char::isDigit).take(2) },
                    label = { Text("时", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.width(90.dp)
                )
                Spacer(Modifier.width(10.dp))
                OutlinedTextField(
                    value = minute,
                    onValueChange = { minute = it.filter(Char::isDigit).take(2) },
                    label = { Text("分", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.width(90.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text("每天执行一次", color = TextSecondary, fontSize = 10.sp)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("到点要跑的内容", fontSize = 11.sp) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
            )
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = Danger, fontSize = 11.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "说明：后台运行不带工具，只能生成文本；需要 root 操作的自动化请改用手动对话。",
                color = TextSecondary,
                fontSize = 10.sp
            )
        }
    }
}
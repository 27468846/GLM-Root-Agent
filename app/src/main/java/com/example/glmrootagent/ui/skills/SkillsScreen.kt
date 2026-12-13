package com.example.glmrootagent.ui.skills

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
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
fun SkillsScreen(viewModel: SkillsViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(state.toast) {
        if (state.toast != null) {
            delay(2200)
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
                    Text(
                        "一个 md 就是一个技能，对话时按需读正文",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
                SkillAction("导入") { viewModel.showImportDialog(true) }
                SkillAction("新建") { viewModel.showNewDialog(true) }
            }

            LazyColumn(Modifier.weight(1f)) {
                items(state.skills, key = { it.file.absolutePath }) { skill ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.open(skill) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .background(AccentSoft, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text("MD", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(
                            Modifier
                                .weight(1f)
                                .clickable { viewModel.open(skill) }
                        ) {
                            Text(skill.name, color = TextPrimary, fontSize = 14.sp, maxLines = 1)
                            Text(
                                skill.description,
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 2
                            )
                        }
                        Switch(
                            checked = skill.enabled,
                            onCheckedChange = { viewModel.toggle(skill) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = Accent,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = BorderSoft
                            )
                        )
                    }
                    HorizontalDivider(color = BorderSoft, thickness = 0.5.dp)
                }
            }

            Text(
                "已启用 ${state.skills.count { it.enabled }} / ${state.skills.size} 个 · 关掉的不进对话提示词",
                color = TextSecondary,
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }

        state.toast?.let { toast ->
            Box(
                Modifier.fillMaxSize().padding(bottom = 90.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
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

    // 编辑器
    state.current?.let { skill ->
        Dialog(
            onDismissRequest = { viewModel.closeEditor() },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(BgDeep)
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(skill.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            skill.file.name + if (state.dirty) " · 未保存" else "",
                            color = if (state.dirty) Danger else TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                    SkillAction("删除") { viewModel.deleteCurrent() }
                    SkillAction(if (state.dirty) "保存*" else "保存") { viewModel.saveCurrent() }
                    SkillAction("关闭") { viewModel.closeEditor() }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = state.draft,
                    onValueChange = viewModel::updateDraft,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
            }
        }
    }

    // 新建
    if (state.newDialog) {
        SimpleDialog(
            title = "新建技能",
            hint = "技能名，例如：抓包排错",
            value = state.newName,
            onChange = viewModel::updateNewName,
            onConfirm = { viewModel.createNew() },
            onCancel = { viewModel.showNewDialog(false) }
        )
    }

    // 导入
    if (state.importDialog) {
        SimpleDialog(
            title = if (state.busy) "正在下载…" else "从链接导入技能",
            hint = "https://…/xxx.md",
            value = state.importUrl,
            onChange = viewModel::updateImportUrl,
            onConfirm = { viewModel.importFromUrl() },
            onCancel = { viewModel.showImportDialog(false) }
        )
    }
}

@Composable
private fun SkillAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = if (label.startsWith("删除")) Danger else Accent,
        fontSize = 12.sp,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

@Composable
private fun SimpleDialog(
    title: String,
    hint: String,
    value: String,
    onChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    Dialog(onDismissRequest = onCancel) {
        Column(
            Modifier
                .background(Color.White, RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                placeholder = { Text(hint, fontSize = 12.sp, color = TextSecondary) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                SkillAction("取消", onCancel)
                SkillAction("确定", onConfirm)
            }
        }
    }
}
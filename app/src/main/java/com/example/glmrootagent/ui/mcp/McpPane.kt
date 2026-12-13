package com.example.glmrootagent.ui.mcp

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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.glmrootagent.core.mcp.McpServerConfig
import com.example.glmrootagent.ui.Accent
import com.example.glmrootagent.ui.BgDeep
import com.example.glmrootagent.ui.BgElevated
import com.example.glmrootagent.ui.BorderSoft
import com.example.glmrootagent.ui.Danger
import com.example.glmrootagent.ui.Success
import com.example.glmrootagent.ui.TextPrimary
import com.example.glmrootagent.ui.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun McpPane(viewModel: McpViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    var draft by remember { mutableStateOf<McpServerConfig?>(null) }

    LaunchedEffect(state.toast) {
        if (state.toast != null) {
            delay(3200)
            viewModel.consumeToast()
        }
    }

    Box(Modifier.fillMaxSize().background(BgDeep)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (state.busy) "正在刷新…" else "MCP 服务器",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.width(8.dp))
                Text("${state.tools.size} 个工具", color = TextSecondary, fontSize = 10.sp)
                Spacer(Modifier.weight(1f))
                PaneAction("刷新") { viewModel.refreshTools() }
                PaneAction("添加") {
                    draft = McpServerConfig(id = "", name = "", url = "")
                }
            }

            if (state.servers.isEmpty()) {
                Column(Modifier.padding(16.dp)) {
                    Text("接入自己的 MCP 服务器", color = TextPrimary, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "填一个支持 Streamable HTTP 的 MCP 端点（比如自建的 mcp-server-fetch），" +
                            "刷新后它的工具会以 mcp_服务器_工具 的形式出现在对话里，模型可以真实调用。",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "认证方式：Bearer Token（可留空）。只支持 HTTP，stdio 型服务器需要自己加一层 HTTP 网关。",
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                }
            }

            LazyColumn(Modifier.weight(1f)) {
                items(state.servers, key = { it.id }) { server ->
                    val count = state.tools.count { it.serverId == server.id }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(server.name, color = TextPrimary, fontSize = 13.sp)
                                Text(
                                    server.url,
                                    color = TextSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1
                                )
                            }
                            Switch(
                                checked = server.enabled,
                                onCheckedChange = { viewModel.toggle(server) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = Accent,
                                    uncheckedThumbColor = Color.White,
                                    uncheckedTrackColor = BorderSoft
                                )
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "$count 个工具",
                                color = if (count > 0) Success else TextSecondary,
                                fontSize = 10.sp
                            )
                            Spacer(Modifier.weight(1f))
                            PaneAction("测试") { viewModel.test(server) }
                            PaneAction("编辑") { draft = server }
                            PaneAction("删除", Danger) { viewModel.remove(server.id) }
                        }
                        if (count > 0) {
                            Spacer(Modifier.height(6.dp))
                            state.tools.filter { it.serverId == server.id }.take(6).forEach { tool ->
                                Text(
                                    "· ${tool.name}：${tool.description.take(50)}",
                                    color = TextSecondary,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = BorderSoft, thickness = 0.5.dp)
                }
            }
        }

        state.toast?.let { toast ->
            Box(Modifier.fillMaxSize().padding(bottom = 90.dp), contentAlignment = Alignment.BottomCenter) {
                Text(
                    toast,
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .padding(horizontal = 24.dp)
                        .background(Color(0xCC1D2129), RoundedCornerShape(8.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }

    draft?.let { server ->
        McpEditor(
            initial = server,
            onDismiss = { draft = null },
            onSave = {
                viewModel.save(it)
                draft = null
            }
        )
    }
}

@Composable
private fun PaneAction(label: String, color: Color = Accent, onClick: () -> Unit) {
    Text(
        label,
        color = color,
        fontSize = 11.sp,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

@Composable
private fun McpEditor(
    initial: McpServerConfig,
    onDismiss: () -> Unit,
    onSave: (McpServerConfig) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var url by remember { mutableStateOf(initial.url) }
    var token by remember { mutableStateOf(initial.token) }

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
                    if (initial.id.isBlank()) "添加 MCP 服务器" else "编辑 MCP 服务器",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                PaneAction("取消", TextSecondary, onDismiss)
                PaneAction("保存") {
                    onSave(initial.copy(name = name.ifBlank { url }, url = url.trim(), token = token.trim()))
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("名称", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("端点地址（https://…/mcp）", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("Bearer Token（可空）", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(BgElevated, RoundedCornerShape(8.dp))
                    .padding(10.dp)
            ) {
                Text(
                    "只会向这个地址发 JSON-RPC：initialize → tools/list → tools/call。" +
                        "Token 存在本地 SharedPreferences，不上传。",
                    color = TextSecondary,
                    fontSize = 10.sp
                )
            }
        }
    }
}
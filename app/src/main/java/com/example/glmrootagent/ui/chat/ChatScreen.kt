package com.example.glmrootagent.ui.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.content.Intent
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.glmrootagent.ui.Accent
import com.example.glmrootagent.ui.AccentSoft
import com.example.glmrootagent.ui.BgElevated
import com.example.glmrootagent.ui.BgPanel
import com.example.glmrootagent.ui.BubblePhase
import com.example.glmrootagent.ui.ChatBubble
import com.example.glmrootagent.ui.Danger
import com.example.glmrootagent.ui.StepState
import com.example.glmrootagent.ui.TextSecondary

private val BubbleText = Color(0xFF1D2129)

@Composable
fun ChatScreen(
    onOpenSettings: () -> Unit = {},
    viewModel: ChatViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) { viewModel.refreshEngineLabel() }

    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) viewModel.addAttachment(uri, queryName(uri, context), "image/*")
    }
    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) viewModel.addAttachment(uri, queryName(uri, context), "application/octet-stream")
    }

    val activeStep = state.steps.firstOrNull { it.state == StepState.Active }?.title
    val canSend = state.input.isNotBlank() || state.pendingAttachments.isNotEmpty()
    var showSessions by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<com.example.glmrootagent.core.settings.SessionStore.SessionMeta?>(null) }

    // 轻提示：两秒后自动消失
    LaunchedEffect(state.toast) {
        if (state.toast != null) {
            delay(2200)
            viewModel.consumeToast()
        }
    }

    val listState = rememberLazyListState()
    var viewerImage by remember { mutableStateOf<String?>(null) }
    val lastTextLength = state.messages.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(state.messages.size, lastTextLength) {
        if (state.messages.isNotEmpty()) {
            runCatching { listState.scrollToItem(state.messages.lastIndex) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        // 顶部栏：头像 + 标题 + 设置/清空
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(AccentSoft, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("G", color = Accent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "GLM Agent",
                    color = BubbleText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp
                )
                val rootText = if (state.rootStatus?.uidZero == true) "Root 已授权" else "Root 未授权"
                val tokenText = if (state.contextTokens > 0) "≈${state.contextTokens}t" else null
                Text(
                    listOfNotNull(rootText, state.engineLabel, tokenText, activeStep).joinToString(" · "),
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
            IconButton(onClick = { showSessions = true }) {
                Icon(Icons.Outlined.Menu, contentDescription = "会话列表", tint = TextSecondary)
            }
            IconButton(
                onClick = {
                    val markdown = viewModel.exportCurrentSession()
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "GLM Agent 对话")
                        putExtra(Intent.EXTRA_TEXT, markdown)
                    }
                    context.startActivity(Intent.createChooser(send, "导出对话"))
                },
                enabled = state.messages.isNotEmpty()
            ) {
                Icon(
                    Icons.Outlined.Share,
                    contentDescription = "导出对话",
                    tint = if (state.messages.isNotEmpty()) TextSecondary else Color(0xFFC9CDD4)
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Outlined.Settings, contentDescription = "设置", tint = TextSecondary)
            }
        }

        // 消息区
        if (state.messages.isEmpty() && !state.sending) {
            EmptyState(
                modifier = Modifier.weight(1f),
                onPick = { text ->
                    viewModel.updateInput(text)
                    viewModel.sendMessage()
                }
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                items(state.messages) { bubble ->
                    MessageRow(bubble) { path -> viewerImage = path }
                }
                if (state.sending && state.messages.lastOrNull()?.let {
                        it.role == "user" || it.phase == BubblePhase.Action
                    } == true
                ) {
                    item { ThinkingRow() }
                }
            }
        }

        // 待发送附件
        if (state.pendingAttachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.pendingAttachments.forEachIndexed { index, att ->
                    if (att.isImage && att.localPath != null) {
                        Box {
                            ImageThumb(
                                path = att.localPath!!,
                                size = 64.dp,
                                corner = 10.dp,
                                onClick = { viewerImage = att.localPath }
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .size(18.dp)
                                    .background(Color(0xCC000000), CircleShape)
                                    .clickable { viewModel.removeAttachment(index) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("×", color = Color.White, fontSize = 12.sp)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .background(BgElevated, RoundedCornerShape(10.dp))
                                .clickable { viewModel.removeAttachment(index) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(att.displayName, color = TextSecondary, fontSize = 11.sp, maxLines = 1)
                            Spacer(Modifier.width(6.dp))
                            Text("×", color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        state.error?.let {
            Text(
                it,
                color = Danger,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
            )
        }

        // 底部输入栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgPanel, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(Modifier.weight(1f)) {
                OutlinedTextField(
                    value = state.input,
                    onValueChange = viewModel::updateInput,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text("发消息给 GLM Agent…", color = TextSecondary, fontSize = 15.sp)
                    },
                    enabled = true,
                    minLines = 1,
                    maxLines = 5,
                    shape = RoundedCornerShape(0.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        disabledBorderColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        cursorColor = Accent
                    )
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { pickImage.launch("image/*") },
                        enabled = !state.sending,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Image,
                            contentDescription = "图片",
                            tint = TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    IconButton(
                        onClick = { pickFile.launch("*/*") },
                        enabled = !state.sending,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Outlined.AttachFile,
                            contentDescription = "文件",
                            tint = TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (state.sending) {
                        if (state.queuedCount > 0) {
                            Text(
                                "排队 ${state.queuedCount}",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                        // 排队：等本轮结束后自动发送
                        Box(
                            modifier = Modifier
                                .background(Color(0xFFF2F3F5), RoundedCornerShape(16.dp))
                                .clickable(enabled = canSend) {
                                    viewModel.sendMessage(SendMode.QUEUE)
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                "排队",
                                color = if (canSend) BubbleText else Color(0xFFC9CDD4),
                                fontSize = 12.sp
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        // 停止本轮生成
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(Color(0xFFF2F3F5), CircleShape)
                                .clickable { viewModel.stopGeneration() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.Stop,
                                contentDescription = "停止",
                                tint = Danger,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        // 插话：下一轮注入
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(
                                    if (canSend) Accent else Color(0xFFE5E6EB),
                                    CircleShape
                                )
                                .clickable(enabled = canSend) {
                                    viewModel.sendMessage(SendMode.STEER)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Send,
                                contentDescription = "插话",
                                tint = if (canSend) Color.White else Color(0xFFC9CDD4),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(
                                    if (canSend) Accent else Color(0xFFE5E6EB),
                                    CircleShape
                                )
                                .clickable(enabled = canSend) { viewModel.sendMessage() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Send,
                                contentDescription = "发送",
                                tint = if (canSend) Color.White else Color(0xFFC9CDD4),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // 全屏看图
    viewerImage?.let { path ->
        ImageViewerDialog(path = path, onDismiss = { viewerImage = null })
    }

    // 轻提示
    state.toast?.let { message ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 140.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Text(
                message,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier
                    .background(Color(0xCC1D2129), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }

    // 会话列表
    if (showSessions) {
        SessionsDialog(
            state = state,
            onDismiss = { showSessions = false },
            onNew = { viewModel.newSession(); showSessions = false },
            onSwitch = { id -> viewModel.switchSession(id); showSessions = false },
            onRename = { meta -> renameTarget = meta },
            onDelete = { id -> viewModel.deleteSession(id) },
            onClear = { viewModel.clearConversation(); showSessions = false },
            onSearch = viewModel::searchSessions,
            onExportAll = {
                val markdown = viewModel.exportAllSessions()
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "GLM Agent 全部对话")
                    putExtra(Intent.EXTRA_TEXT, markdown)
                }
                context.startActivity(Intent.createChooser(send, "导出全部对话"))
                showSessions = false
            },
            onRegenerate = {
                viewModel.regenerate()
                showSessions = false
            }
        )
    }

    state.approval?.let { request ->
        Dialog(onDismissRequest = { viewModel.resolveApproval(false) }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(18.dp))
                    .padding(18.dp)
            ) {
                Text("需要你确认", color = Danger, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                Text(request.reason, color = BubbleText, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Text(
                    request.detail,
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BgElevated, RoundedCornerShape(10.dp))
                        .padding(10.dp)
                        .heightIn(max = 200.dp)
                )
                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text(
                        "拒绝",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clickable { viewModel.resolveApproval(false) }
                            .padding(8.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "允许执行",
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .background(Danger, RoundedCornerShape(14.dp))
                            .clickable { viewModel.resolveApproval(true) }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }

    renameTarget?.let { target ->
        RenameDialog(
            initial = target.title,
            onDismiss = { renameTarget = null },
            onConfirm = { title ->
                viewModel.renameSession(target.id, title)
                renameTarget = null
            }
        )
    }
}

@Composable
private fun SessionsDialog(
    state: com.example.glmrootagent.ui.ChatUiState,
    onDismiss: () -> Unit,
    onNew: () -> Unit,
    onSwitch: (String) -> Unit,
    onRename: (com.example.glmrootagent.core.settings.SessionStore.SessionMeta) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
    onRegenerate: () -> Unit,
    onSearch: (String) -> Unit,
    onExportAll: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(18.dp))
                .padding(vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("对话", color = BubbleText, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.weight(1f))
                Text(
                    "＋ 新对话",
                    color = Accent,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { onNew() }
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; onSearch(it) },
                placeholder = { Text("搜索标题或对话内容", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                items(state.sessions) { meta ->
                    val selected = meta.id == state.currentSessionId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSwitch(meta.id) }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                meta.title,
                                color = if (selected) Accent else BubbleText,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1
                            )
                            Text(
                                "${meta.messageCount} 条消息",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Text(
                            "改名",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clickable { onRename(meta) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                        Text(
                            "删除",
                            color = Danger,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clickable { onDelete(meta.id) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    "导出全部",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable { onExportAll() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
                Text(
                    "重新生成",
                    color = Accent,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable { onRegenerate() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
                Text(
                    "清空当前",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable { onClear() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun RenameDialog(initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(18.dp))
                .padding(18.dp)
        ) {
            Text("重命名对话", color = BubbleText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "取消",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clickable { onDismiss() }
                        .padding(8.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "保存",
                    color = Accent,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clickable { onConfirm(value) }
                        .padding(8.dp)
                )
            }
        }
    }
}

@Composable
private fun ImageThumb(
    path: String,
    size: Dp,
    corner: Dp,
    onClick: () -> Unit
) {
    val bitmap = remember(path) { BitmapFactory.decodeFile(path) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .clickable(onClick = onClick)
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .background(BgElevated, RoundedCornerShape(corner)),
            contentAlignment = Alignment.Center
        ) {
            Text("图片", color = TextSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ImageViewerDialog(path: String, onDismiss: () -> Unit) {
    val bitmap = remember(path) { BitmapFactory.decodeFile(path) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable { onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text("图片无法加载", color = Color.White)
            }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    val suggestions = listOf(
        "列一下 Download 目录里有什么文件",
        "这个目录里有可疑 APK 吗",
        "读一下这个配置文件的内容"
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(AccentSoft, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("G", color = Accent, fontWeight = FontWeight.Bold, fontSize = 24.sp)
        }
        Spacer(Modifier.height(18.dp))
        Text("有什么可以帮你？", color = BubbleText, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "我能真实读取手机里的文件和目录，也可以看图。",
            color = TextSecondary,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(20.dp))
        suggestions.forEach { text ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BgPanel, RoundedCornerShape(14.dp))
                    .clickable { onPick(text) }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(text, color = BubbleText, fontSize = 14.sp)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(bubble: ChatBubble, onOpenImage: (String) -> Unit) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    Box(
        modifier = Modifier.combinedClickable(
            onClick = {},
            onLongClick = {
                if (bubble.text.isNotBlank()) {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(bubble.text))
                    android.widget.Toast.makeText(context, "已复制", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        )
    ) {
        when {
            bubble.phase == BubblePhase.Action -> ToolRow(bubble)
            bubble.role == "user" -> UserRow(bubble, onOpenImage)
            else -> AssistantRow(bubble)
        }
    }
}

@Composable
private fun ToolRow(bubble: ChatBubble) {
    var expanded by remember(bubble.id) { mutableStateOf(false) }
    val collapsible = bubble.text.length > 200
    val shown = if (collapsible && !expanded) bubble.text.take(200) + "…" else bubble.text
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgPanel, RoundedCornerShape(12.dp))
            .clickable(enabled = collapsible) { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row {
            Text("⛏", fontSize = 12.sp)
            Spacer(Modifier.width(8.dp))
            Text(
                shown,
                color = TextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
        if (collapsible) {
            Spacer(Modifier.height(4.dp))
            Text(
                if (expanded) "收起" else "展开全部",
                color = Accent,
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 20.dp)
            )
        }
    }
}

@Composable
private fun UserRow(bubble: ChatBubble, onOpenImage: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .background(BgElevated, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            if (bubble.imagePaths.isNotEmpty()) {
                bubble.imagePaths.forEach { path ->
                    val bitmap = remember(path) { BitmapFactory.decodeFile(path) }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(170.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenImage(path) }
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                                .background(BgPanel, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("图片已清理", color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (bubble.attachmentNames.isNotEmpty()) {
                Text(
                    "📎 " + bubble.attachmentNames.joinToString("、"),
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(4.dp))
            }
            val shownText = cleanForDisplay(bubble.text)
            if (shownText.isNotBlank()) {
                Text(shownText, color = BubbleText, fontSize = 15.sp, lineHeight = 23.sp)
            }
        }
    }
}

@Composable
private fun AssistantRow(bubble: ChatBubble) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(AccentSoft, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("G", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (bubble.phase == BubblePhase.Thinking) {
                Text("正在生成…", color = TextSecondary, fontSize = 11.sp)
                Spacer(Modifier.height(3.dp))
            }
            MarkdownText(cleanForDisplay(bubble.text).ifBlank { "…" })
        }
    }
}

@Composable
private fun ThinkingRow() {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(AccentSoft, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("G", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Text("正在思考…", color = TextSecondary, fontSize = 13.sp)
    }
}

private fun queryName(uri: android.net.Uri, context: android.content.Context): String {
    return runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }.getOrNull() ?: "附件"
}


/** 渲染前最后一道过滤：任何工具标签/JSON 都不该出现在气泡里。 */
private fun cleanForDisplay(raw: String): String {
    if (raw.isBlank()) return raw
    var out = com.example.glmrootagent.core.tool.ToolInvocationParser.stripToolBlocks(raw)
    out = out.replace(Regex("<tool_call>.*$", RegexOption.DOT_MATCHES_ALL), "")
    out = out.replace(Regex("\\{\\s*\"tool\"\\s*:.*$", RegexOption.DOT_MATCHES_ALL), "")
    out = out.replace(Regex("\\{\\s*\"action\"\\s*:.*$", RegexOption.DOT_MATCHES_ALL), "")
    return out.trim()
}

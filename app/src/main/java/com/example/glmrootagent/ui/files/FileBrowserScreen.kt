package com.example.glmrootagent.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.Image
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.example.glmrootagent.ui.BorderSoft
import com.example.glmrootagent.ui.Danger
import com.example.glmrootagent.ui.TextPrimary
import com.example.glmrootagent.ui.TextSecondary
import kotlinx.coroutines.delay

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FileBrowserScreen(
    onOpenInTerminal: ((String) -> Unit)? = null,
    viewModel: FileBrowserViewModel = viewModel()
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(state.toast) {
        if (state.toast != null) {
            delay(2000)
            viewModel.consumeToast()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDeep)
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("文件", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(10.dp))
            Text(
                "${state.entries.size} 项",
                color = TextSecondary,
                fontSize = 11.sp
            )
            Spacer(Modifier.weight(1f))
            FileAction("上级") { viewModel.up() }
            if (onOpenInTerminal != null) {
                FileAction("终端") { onOpenInTerminal(state.path) }
            }
            FileAction("刷新") { viewModel.refresh() }
        }

        // 当前路径
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                state.path.ifBlank { "-" },
                color = TextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("排序", color = TextSecondary, fontSize = 10.sp)
            FileBrowserViewModel.Sort.entries.forEach { sort ->
                val selected = state.sort == sort
                Box(
                    modifier = Modifier
                        .background(if (selected) AccentSoft else Color.Transparent, RoundedCornerShape(6.dp))
                        .border(1.dp, if (selected) Accent else BorderSoft, RoundedCornerShape(6.dp))
                        .clickable { viewModel.setSort(sort) }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        sort.label,
                        color = if (selected) Accent else TextSecondary,
                        fontSize = 10.sp
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (state.showHidden) "隐藏文件：显示" else "隐藏文件：隐藏",
                color = if (state.showHidden) Accent else TextSecondary,
                fontSize = 10.sp,
                modifier = Modifier
                    .clickable { viewModel.toggleHidden() }
                    .padding(4.dp)
            )
        }

        // 快捷入口
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SHORTCUTS.forEach { (label, path) ->
                Box(
                    modifier = Modifier
                        .border(1.dp, BorderSoft, RoundedCornerShape(8.dp))
                        .clickable { viewModel.open(path) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(label, color = TextSecondary, fontSize = 11.sp)
                }
            }
        }

        state.error?.let {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(it, color = Danger, fontSize = 11.sp, modifier = Modifier.weight(1f))
                FileAction("授予权限") { StoragePermission.open(context) }
            }
        }

        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::setQuery,
            singleLine = true,
            placeholder = { Text("在当前目录里按名字搜，最多 200 条", fontSize = 12.sp, color = TextSecondary) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        )
        if (state.query.isNotBlank()) {
            Text(
                if (state.searching) "搜索中…" else "命中 ${state.entries.size} 条（清空搜索框回到目录）",
                color = TextSecondary,
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }

        HorizontalDivider(color = BorderSoft, thickness = 0.5.dp)
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(state.entries, key = { it.path }) { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = {
                                when {
                                    entry.isDir -> viewModel.open(entry.path)
                                    entry.name.endsWith(".zip", ignoreCase = true) -> viewModel.askUnzip(entry.path)
                                    isImage(entry.name) -> viewModel.openPreview(entry)
                                    else -> viewModel.startEdit(entry)
                                }
                            },
                            onLongClick = { viewModel.askDelete(entry.path) }
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (entry.isDir) "DIR" else "FILE",
                        color = if (entry.isDir) Accent else TextSecondary,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .width(34.dp)
                            .background(if (entry.isDir) AccentSoft else BgElevated, RoundedCornerShape(4.dp))
                            .padding(vertical = 2.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            entry.name,
                            color = TextPrimary,
                            fontSize = 14.sp,
                            maxLines = 1
                        )
                        Text(
                            if (entry.isDir) "目录"
                            else "${FileBrowserViewModel.sizeText(entry.size)} · ${FileBrowserViewModel.timeText(entry.modified)}",
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }
                HorizontalDivider(color = BorderSoft, thickness = 0.5.dp)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgElevated)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .background(Accent, RoundedCornerShape(8.dp))
                    .clickable { viewModel.askPrompt(FileBrowserViewModel.PromptKind.NEW_FOLDER) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text("新建文件夹", color = Color.White, fontSize = 12.sp)
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .background(Color.White, RoundedCornerShape(8.dp))
                    .border(1.dp, BorderSoft, RoundedCornerShape(8.dp))
                    .clickable { viewModel.askPrompt(FileBrowserViewModel.PromptKind.NEW_FILE) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text("新建文件", color = TextPrimary, fontSize = 12.sp)
            }
        }
    }

    state.preview?.let { preview ->
        Dialog(
            onDismissRequest = { viewModel.closePreview() },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFF000000))
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        preview.path.substringAfterLast('/'),
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    Text(
                        "${preview.width}×${preview.height}",
                        color = Color(0xFF8B949E),
                        fontSize = 10.sp,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        "关闭",
                        color = Color(0xFF58A6FF),
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clickable { viewModel.closePreview() }
                            .padding(8.dp)
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Image(
                        bitmap = preview.bitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxWidth().aspectRatio(
                            preview.width.toFloat() / preview.height.coerceAtLeast(1)
                        ),
                        contentScale = ContentScale.Fit
                    )
                }
            }
        }
    }

    state.toast?.let { ToastLine(it) }

    // 编辑对话框
    if (state.editingPath != null) {
        EditorDialog(
            path = state.editingPath!!,
            text = state.editingText,
            onChange = viewModel::updateEditing,
            onSave = { viewModel.saveEdit() },
            onCancel = { viewModel.cancelEdit() }
        )
    }

    // 新建输入框
    state.prompt?.let { prompt ->
        InputDialog(
            title = if (prompt.kind == FileBrowserViewModel.PromptKind.NEW_FOLDER) "新建文件夹" else "新建文件",
            value = prompt.value,
            onChange = viewModel::updatePrompt,
            onConfirm = { viewModel.submitPrompt() },
            onCancel = { viewModel.dismissPrompt() }
        )
    }

    // 解压确认
    state.confirmUnzip?.let { path ->
        val target = path.substringAfterLast('/').removeSuffix(".zip").removeSuffix(".ZIP")
        ConfirmDialog(
            title = "解压 ${path.substringAfterLast('/')}",
            message = "会解到同目录下的 $target/，同名文件会被覆盖。",
            onConfirm = { viewModel.confirmUnzipNow() },
            onCancel = { viewModel.dismissUnzip() }
        )
    }

    // 删除确认
    state.confirmDelete?.let { path ->
        ConfirmDialog(
            title = "删除 ${path.substringAfterLast('/')}",
            message = if (java.io.File(path).isDirectory) "目录会被递归删除，不可恢复。"
            else "文件会被删除，不可恢复。",
            onConfirm = { viewModel.confirmDeleteNow() },
            onCancel = { viewModel.dismissDelete() }
        )
    }
}

@Composable
private fun ToastLine(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 80.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Text(
            text,
            color = Color.White,
            fontSize = 12.sp,
            modifier = Modifier
                .background(Color(0xCC1D2129), RoundedCornerShape(8.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun FileAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = Accent,
        fontSize = 12.sp,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

@Composable
private fun EditorDialog(
    path: String,
    text: String,
    onChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit
) {
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDeep)
                .padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("编辑", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(path, color = TextSecondary, fontSize = 10.sp, maxLines = 1)
                }
                FileAction("取消", onCancel)
                FileAction("保存", onSave)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = text,
                onValueChange = onChange,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            )
        }
    }
}

@Composable
private fun InputDialog(
    title: String,
    value: String,
    onChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .background(Color.White, RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                FileAction("取消", onCancel)
                FileAction("确定", onConfirm)
            }
        }
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .background(Color.White, RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Spacer(Modifier.height(8.dp))
            Text(message, fontSize = 12.sp, color = TextSecondary)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                FileAction("取消", onCancel)
                Text(
                    "删除",
                    color = Danger,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable(onClick = onConfirm)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
    }
}

internal fun isImage(name: String): Boolean =
    listOf(".png", ".jpg", ".jpeg", ".webp", ".bmp", ".gif")
        .any { name.endsWith(it, ignoreCase = true) }

private object StoragePermission {
    fun open(context: android.content.Context) {
        runCatching {
            context.startActivity(
                android.content.Intent(
                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    android.net.Uri.parse("package:${context.packageName}")
                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure {
            runCatching {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}

private val SHORTCUTS = listOf(
    "内部存储" to "/sdcard",
    "下载" to "/sdcard/Download",
    "文档" to "/sdcard/Documents",
    "相册" to "/sdcard/DCIM",
    "根目录" to "/"
)
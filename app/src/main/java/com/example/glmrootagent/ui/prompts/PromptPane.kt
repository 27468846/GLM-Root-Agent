package com.example.glmrootagent.ui.prompts

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.glmrootagent.core.prompt.PromptTemplate
import com.example.glmrootagent.core.prompt.PromptTemplateStore
import com.example.glmrootagent.core.prompt.formatPromptTime
import com.example.glmrootagent.ui.Accent
import com.example.glmrootagent.ui.AccentSoft
import com.example.glmrootagent.ui.BgDeep
import com.example.glmrootagent.ui.BgElevated
import com.example.glmrootagent.ui.BorderSoft
import com.example.glmrootagent.ui.Danger
import com.example.glmrootagent.ui.TextPrimary
import com.example.glmrootagent.ui.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 模板库：把常用的一整段指令存起来，点一下复制到剪贴板。
 * 不直接塞进对话框，是因为对话页的输入框有自己的草稿状态，突然被覆盖很容易丢内容。
 */
@Composable
fun PromptPane() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { PromptTemplateStore(context) }
    val items = remember { mutableStateListOf<PromptTemplate>() }
    var editing by remember { mutableStateOf<PromptTemplate?>(null) }
    var deleting by remember { mutableStateOf<PromptTemplate?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    fun reload() {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { store.list() }
            items.clear()
            items.addAll(loaded)
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2000)
            toast = null
        }
    }

    Box(Modifier.fillMaxSize().background(BgDeep)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("模板库", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text("${items.size} 条", color = TextSecondary, fontSize = 10.sp)
                Spacer(Modifier.weight(1f))
                Text(
                    "新建",
                    color = Accent,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable {
                            editing = PromptTemplate(id = "", title = "", category = "通用", body = "")
                        }
                        .padding(8.dp)
                )
            }
            Text(
                "点卡片复制整段，回到对话页粘贴即可；模板只存在本机。",
                color = TextSecondary,
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
            HorizontalDivider(color = BorderSoft, thickness = 0.5.dp, modifier = Modifier.padding(top = 6.dp))

            if (loading) {
                Text("读取中…", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
            } else if (items.isEmpty()) {
                Text(
                    "还没有模板，点右上角「新建」写一条。",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }

            LazyColumn(Modifier.weight(1f)) {
                items(items, key = { it.id }) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                copyToClipboard(context, item.body)
                                toast = "已复制「${item.title}」"
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                item.category,
                                color = Accent,
                                fontSize = 9.sp,
                                modifier = Modifier
                                    .background(AccentSoft, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                "编辑",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .clickable { editing = item }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                            Text(
                                "删除",
                                color = Danger,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .clickable { deleting = item }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            item.body.replace("\n", " ").take(90),
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 2
                        )
                        if (item.updatedAt > 0) {
                            Text(
                                "更新于 ${formatPromptTime(item.updatedAt)}",
                                color = TextSecondary,
                                fontSize = 9.sp,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = BorderSoft, thickness = 0.5.dp)
                }
            }
        }

        toast?.let { text ->
            Box(
                modifier = Modifier.fillMaxSize().padding(bottom = 80.dp),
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
    }

    editing?.let { draft ->
        TemplateEditor(
            initial = draft,
            onDismiss = { editing = null },
            onSave = { title, category, body ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        store.save(draft.copy(title = title, category = category, body = body))
                    }
                    editing = null
                    toast = "已保存"
                    reload()
                }
            }
        )
    }

    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除模板", fontSize = 15.sp) },
            text = { Text("「${item.title}」会被删掉，不能恢复。", fontSize = 12.sp) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { store.delete(item.id) }
                        deleting = null
                        toast = "已删除"
                        reload()
                    }
                }) { Text("删除", color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消", color = TextSecondary) }
            }
        )
    }
}

@Composable
private fun TemplateEditor(
    initial: PromptTemplate,
    onDismiss: () -> Unit,
    onSave: (title: String, category: String, body: String) -> Unit
) {
    var title by remember { mutableStateOf(initial.title) }
    var category by remember { mutableStateOf(initial.category) }
    var body by remember { mutableStateOf(initial.body) }
    val canSave = title.isNotBlank() && body.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "新建模板" else "编辑模板", fontSize = 15.sp) },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text("标题", fontSize = 11.sp) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    singleLine = true,
                    label = { Text("分类", fontSize = 11.sp) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("正文（会整段复制）", fontSize = 11.sp) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 260.dp)
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    onSave(
                        title.trim(),
                        category.ifBlank { "通用" }.trim(),
                        body
                    )
                }
            ) { Text("保存", color = if (canSave) Accent else TextSecondary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = TextSecondary) }
        }
    )
}

private fun copyToClipboard(context: Context, text: String) {
    runCatching {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("prompt", text))
    }
}
package com.example.glmrootagent.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.glmrootagent.core.terminal.ShellSession

private val TermBg = Color(0xFF0D1117)
private val TermText = Color(0xFFC9D1D9)
private val TermDim = Color(0xFF8B949E)
private val TermGreen = Color(0xFF7EE787)
private val TermRed = Color(0xFFFF7B72)
private val TermBlue = Color(0xFF58A6FF)
private val TermBorder = Color(0xFF30363D)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TerminalScreen(
    seedCommand: String? = null,
    onSeedConsumed: () -> Unit = {},
    viewModel: TerminalViewModel = viewModel()
) {
    val state by viewModel.state.collectAsState()
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val plainText = remember(state.lines) { state.lines.joinToString("\n") { it.text } }

    LaunchedEffect(seedCommand) {
        val command = seedCommand
        if (!command.isNullOrBlank()) {
            viewModel.runQuick(command)
            onSeedConsumed()
        }
    }

    LaunchedEffect(state.lines.size) {
        if (state.lines.isNotEmpty()) {
            runCatching { listState.scrollToItem(state.lines.lastIndex) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TermBg)
            .imePadding()
    ) {
        // 标题栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("终端", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(10.dp))
            Text(
                if (state.rootMode) "root" else "shell",
                color = if (state.rootMode) TermRed else TermDim,
                fontSize = 11.sp,
                modifier = Modifier
                    .border(1.dp, TermBorder, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Spacer(Modifier.weight(1f))
            TermAction("root") { viewModel.restart(asRoot = !state.rootMode) }
            TermAction(if (state.busy) "终止" else "重启") {
                if (state.busy) viewModel.interrupt() else viewModel.restart(state.rootMode)
            }
            TermAction("复制") {
                clipboard.setText(AnnotatedString(plainText.takeLast(20000)))
            }
            TermAction("清屏") { viewModel.clear() }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(state.lines) { line ->
                Text(
                    text = line.text,
                    color = when (line.kind) {
                        ShellSession.Kind.INPUT -> TermGreen
                        ShellSession.Kind.ERROR -> TermRed
                        ShellSession.Kind.SYSTEM -> TermDim
                        ShellSession.Kind.OUTPUT -> TermText
                    },
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 16.sp
                )
            }
        }

        // 快捷命令
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QUICK.forEach { command ->
                Box(
                    modifier = Modifier
                        .border(1.dp, TermBorder, RoundedCornerShape(8.dp))
                        .clickable { viewModel.updateInput(command) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(command, color = TermDim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        // 收藏片段
        if (state.snippets.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("片段", color = TermDim, fontSize = 10.sp, modifier = Modifier.padding(top = 5.dp))
                state.snippets.forEach { snippet ->
                    Box(
                        modifier = Modifier
                            .background(Color(0xFF161B22))
                            .border(1.dp, Color(0xFF238636), RoundedCornerShape(8.dp))
                            .combinedClickable(
                                onClick = { viewModel.runQuick(snippet) },
                                onLongClick = { viewModel.removeSnippet(snippet) }
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            snippet.take(28),
                            color = TermGreen,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        // 输入条
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF161B22))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("❯", color = TermGreen, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = state.input,
                onValueChange = viewModel::updateInput,
                modifier = Modifier.weight(1f),
                textStyle = TextStyle(
                    color = TermText,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                ),
                cursorBrush = SolidColor(TermGreen),
                maxLines = 4
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "收藏",
                color = TermBlue,
                fontSize = 11.sp,
                modifier = Modifier
                    .clickable { viewModel.addSnippet() }
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            )
            Box(
                modifier = Modifier
                    .background(if (state.input.isBlank()) Color(0xFF21262D) else Color(0xFF238636))
                    .clickable { viewModel.send() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "运行",
                    color = if (state.input.isBlank()) TermDim else Color.White,
                    fontSize = 12.sp
                )
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun TermAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = TermBlue,
        fontSize = 12.sp,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

private val QUICK = listOf(
    "pwd",
    "ls -la /sdcard",
    "df -h",
    "dumpsys battery",
    "getprop ro.product.model",
    "logcat -d -t 100",
    "top -n 1"
)
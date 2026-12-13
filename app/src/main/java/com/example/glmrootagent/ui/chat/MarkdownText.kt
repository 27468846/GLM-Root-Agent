package com.example.glmrootagent.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.glmrootagent.ui.BgElevated
import com.example.glmrootagent.ui.TextSecondary

private val MdText = Color(0xFF1D2129)

private sealed interface MdBlock {
    data class Para(val lines: List<String>, val heading: Boolean = false) : MdBlock
    data class Code(val code: String) : MdBlock
}

/**
 * 轻量 Markdown 渲染：模型回复里的 # 标题、**加粗**、`代码`、代码块、- 列表
 * 不再裸着显示星号和井号。
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MdText,
    fontSize: TextUnit = 15.sp,
    lineHeight: TextUnit = 24.sp
) {
    val blocks = remember(text) { parseBlocks(text) }
    Column(modifier) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MdBlock.Code -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BgElevated, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            block.code,
                            color = color,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                is MdBlock.Para -> {
                    block.lines.forEachIndexed { lineIndex, line ->
                        val isBullet = line.startsWith("• ")
                        Text(
                            inlineAnnotated(line, color),
                            color = color,
                            fontSize = if (block.heading) 17.sp else fontSize,
                            lineHeight = if (block.heading) 26.sp else lineHeight,
                            fontWeight = if (block.heading) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = if (isBullet) Modifier.padding(start = 6.dp) else Modifier
                        )
                        if (lineIndex != block.lines.lastIndex) Spacer(Modifier.height(3.dp))
                    }
                }
            }
            if (index != blocks.lastIndex) Spacer(Modifier.height(8.dp))
        }
    }
}

private fun parseBlocks(text: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val buffer = mutableListOf<String>()
    val codeBuffer = StringBuilder()
    var inCode = false

    fun flush() {
        if (buffer.isNotEmpty()) {
            blocks.add(MdBlock.Para(buffer.toList()))
            buffer.clear()
        }
    }

    text.replace("\r\n", "\n").lines().forEach { raw ->
        val line = raw.trimEnd()
        if (line.trimStart().startsWith("```")) {
            if (inCode) {
                blocks.add(MdBlock.Code(codeBuffer.toString().trimEnd()))
                codeBuffer.clear()
                inCode = false
            } else {
                flush()
                inCode = true
            }
            return@forEach
        }
        if (inCode) {
            codeBuffer.appendLine(line)
            return@forEach
        }
        when {
            line.isBlank() -> flush()
            line.trimStart().startsWith("#") -> {
                flush()
                val title = line.trimStart().trimStart('#').trim()
                if (title.isNotEmpty()) blocks.add(MdBlock.Para(listOf(title), heading = true))
            }
            line.trimStart().startsWith("- ") || line.trimStart().startsWith("* ") -> {
                val item = line.trimStart().removePrefix("- ").removePrefix("* ")
                buffer.add("• $item")
            }
            else -> buffer.add(line)
        }
    }
    if (inCode && codeBuffer.isNotEmpty()) blocks.add(MdBlock.Code(codeBuffer.toString().trimEnd()))
    flush()
    return blocks
}

private fun inlineAnnotated(line: String, color: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < line.length) {
        if (line.startsWith("**", i)) {
            val end = line.indexOf("**", i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = color)) {
                    append(line.substring(i + 2, end))
                }
                i = end + 2
                continue
            }
        }
        if (line[i] == '`') {
            val end = line.indexOf('`', i + 1)
            if (end > i + 1) {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        color = color,
                        background = BgElevated
                    )
                ) {
                    append(line.substring(i + 1, end))
                }
                i = end + 1
                continue
            }
        }
        append(line[i])
        i++
    }
}

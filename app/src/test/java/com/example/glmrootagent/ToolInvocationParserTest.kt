package com.example.glmrootagent

import com.example.glmrootagent.core.tool.ToolInvocationParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 解析器是「模型说的话」和「真的动手」之间唯一的桥。
 * 它错一次，模型的多行写入就会被丢掉，所以这几条必须锁住。
 */
class ToolInvocationParserTest {

    @Test
    fun `parses canonical tool json`() {
        val call = ToolInvocationParser.parse("""{"tool":"shell","args":{"command":"getprop ro.product.model"}}""")
        assertNotNull(call)
        assertEquals("shell", call!!.name)
        assertEquals("getprop ro.product.model", call.string("command"))
    }

    @Test
    fun `parses legacy action format`() {
        val call = ToolInvocationParser.parse("""{"action":"list","path":"/sdcard/Download"}""")
        assertNotNull(call)
        assertEquals("list", call!!.name)
        assertEquals("/sdcard/Download", call.string("path"))
    }

    @Test
    fun `accepts flattened args`() {
        val call = ToolInvocationParser.parse("""{"tool":"shell","command":"id"}""")
        assertNotNull(call)
        assertEquals("id", call!!.string("command"))
    }

    @Test
    fun `repairs raw newlines inside content`() {
        val raw = """
            {"tool":"write","args":{"path":"/sdcard/note.md","content":"# 标题
            第二行
            第三行"}}
        """.trimIndent()
        val call = ToolInvocationParser.parse(raw)
        assertNotNull(call)
        val content = call!!.string("content").orEmpty()
        assertTrue(content.contains("# 标题"))
        assertTrue(content.lines().size >= 3)
    }

    @Test
    fun `keeps escaped quotes inside content`() {
        val call = ToolInvocationParser.parse(
            """{"tool":"write","args":{"path":"/sdcard/a.json","content":"{\"k\":\"v\"}"}}"""
        )
        assertNotNull(call)
        assertEquals("{\"k\":\"v\"}", call!!.string("content"))
    }

    @Test
    fun `ignores unknown tool names`() {
        assertNull(ToolInvocationParser.parse("""{"tool":"rm_rf_everything","args":{}}"""))
    }

    @Test
    fun `strips tool block from visible text`() {
        val text = "先看一眼目录。\n```json\n{\"tool\":\"list\",\"args\":{\"path\":\"/sdcard\"}}\n```\n然后再说。"
        val visible = ToolInvocationParser.stripToolBlocks(text)
        assertTrue(visible.contains("先看一眼目录"))
        assertTrue(visible.contains("然后再说"))
        assertTrue(!visible.contains("\"tool\""))
    }
}

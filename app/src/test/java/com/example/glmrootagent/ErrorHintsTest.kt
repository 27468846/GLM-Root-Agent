package com.example.glmrootagent

import com.example.glmrootagent.core.glm.ErrorHints
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorHintsTest {

    @Test
    fun `explains missing json method`() {
        val text = ErrorHints.explain(
            "No virtual method put(Ljava/lang/String;F)Lorg/json/JSONObject; in class Lorg/json/JSONObject;",
            "NoSuchMethodError"
        )
        assertTrue(text.contains("最新版") || text.contains("组件和当前系统"))
        assertTrue(text.contains("原始信息"))
    }

    @Test
    fun `explains rate limit`() {
        val text = ErrorHints.explain("HTTP 429 rate limit reached")
        assertTrue(text.contains("限流") || text.contains("额度"))
    }

    @Test
    fun `keeps unknown errors as is`() {
        val text = ErrorHints.explain("something odd happened")
        assertTrue(text.contains("something odd happened"))
    }
}

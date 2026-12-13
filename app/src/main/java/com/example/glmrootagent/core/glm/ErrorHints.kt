package com.example.glmrootagent.core.glm

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * 把底层异常翻译成人能看懂的一句话，同时保留原文（放在括号里）。
 * 真机上最常见的几类：装错版本导致的 NoSuchMethodError、断网、TLS 被拦、Key 不对。
 * 目的不是掩盖错误，而是让人一眼知道下一步该做什么。
 */
object ErrorHints {

    fun explain(error: Throwable): String = explain(error.message.orEmpty(), error.javaClass.simpleName)

    fun explain(message: String, kind: String = ""): String {
        val raw = message.ifBlank { kind.ifBlank { "未知错误" } }
        val lower = raw.lowercase()
        val hint = when {
            kind.contains("NoSuchMethod") || kind.contains("NoClassDefFound") ||
                kind.contains("AbstractMethod") || lower.contains("no virtual method") ->
                "App 内部的组件和当前系统对不上（通常是旧版本残留的依赖）。装最新版 APK 再试；如果还出现，把这段文字发我，我按这条线索改。"

            lower.contains("unable to resolve host") || kind.contains("UnknownHost") ->
                "域名解析失败：当前网络或代理找不到这个服务器地址。检查网络、DNS 或代理设置。"

            kind.contains("SocketTimeout") || lower.contains("timeout") ->
                "请求超时：服务器在约定时间内没有返回。网络慢或服务端排队都可能，稍后重试或换个网络。"

            kind.contains("Connect") || lower.contains("failed to connect") || lower.contains("connection refused") ->
                "连不上服务器：地址或端口不通，也可能是被网络/防火墙拦了。"

            kind.contains("SSL") || lower.contains("certificate") || lower.contains("ssl") ->
                "TLS 握手失败：常见原因是代理做了中间人、系统时间不对，或证书链不完整。"

            lower.contains("401") || lower.contains("unauthorized") || lower.contains("invalid api key") ->
                "鉴权失败（401）：API Key 不对，或这个 Key 与当前 Base URL 不是同一家服务。"

            lower.contains("403") || lower.contains("forbidden") ->
                "被拒绝（403）：Key 没有这个模型的权限，或请求来源被服务端限制。"

            lower.contains("404") || lower.contains("not found") ->
                "接口不存在（404）：Base URL 或模型名写错了，检查是否多了/少了 /v1。"

            lower.contains("queue max_wait_ms") || lower.contains("overloaded") ||
                lower.contains("queue") && lower.contains("limit") ->
                "对方排队超时：这条线路的调度队列在 15 秒内没排到执行位（服务过载），" +
                    "和你的地址、Key、请求内容都无关。换一个轻一点的模型（比如 z-ai/glm-5.3-flash、" +
                    "minimaxai/minimax-m3.1-flash、google/gemma-3-12b-it），或过几分钟再试。"

            lower.contains("503") || lower.contains("502") || lower.contains("service unavailable") ||
                lower.contains("bad gateway") ->
                "服务端暂时不可用（502/503）：请求已经到达对方，是模型后端没起来或在排队。" +
                    "这不是你的地址或 Key 写错。等一两分钟重发，或换一个模型再试。"

            lower.contains("500") || lower.contains("internal server error") ->
                "服务端内部错误（500）：对方处理这次请求时崩了。重发一次；连续出现就换个模型或线路。"

            lower.contains("504") || lower.contains("gateway timeout") ->
                "服务端网关超时（504）：对方上游太久没响应。稍后重试或换线路。"

            lower.contains("429") || lower.contains("rate limit") || lower.contains("quota") ->
                "被限流或额度用完（429）：等一会儿再发，或换个 Key。"

            kind.contains("OutOfMemory") ->
                "内存不够：这次请求或返回的内容太大。缩短输入，或减少一次带上的文件。"

            lower.contains("json") && lower.contains("exception") ->
                "返回内容不是合法 JSON：服务端可能返回了错误页，检查 Base URL 和代理。"

            else -> null
        }
        return if (hint == null) raw else "$hint\n\n原始信息：$raw"
    }
}
package com.example.glmrootagent.core.root

import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * 第一版原型 helper：通过 SukiSU 授权后的 su 执行固定动作。
 * 生产版本应换成 root-helper 模块中的 native bridge，避免拼接自由 shell。
 */
class SukiSuRootHelper : RootHelper {

    override suspend fun status(): RootStatus {
        return runCatching {
            val result = exec(listOf("su", "-c", "id -u"))
            RootStatus(
                available = result.success,
                authorized = result.success,
                uidZero = result.output.trim() == "0",
                detail = result.output.ifEmpty { result.message }
            )
        }.getOrElse {
            RootStatus(available = false, authorized = false, uidZero = false, detail = it.message ?: "Root unavailable")
        }
    }

    override suspend fun execute(request: RootRequest): RootResponse {
        val command = when (request.action) {
            RootActions.CHECK_ROOT -> "id -u"
            RootActions.READ_FILE -> "cat ${request.arguments["path"].orEmpty()}"
            RootActions.BACKUP_FILE -> "true"
            RootActions.WRITE_FILE -> "true"
            RootActions.RESTORE_BACKUP -> "true"
            else -> return RootResponse(false, "UNKNOWN_ACTION", "Unsupported action", emptyMap())
        }
        val result = exec(listOf("su", "-c", command))
        return RootResponse(
            success = result.success,
            code = if (result.success) "OK" else "EXEC_FAILED",
            message = result.message,
            payload = mapOf("content" to result.output)
        )
    }

    private fun exec(command: List<String>): ExecResult {
        return runCatching {
            val process = ProcessBuilder(command).start()
            val output = BufferedReader(InputStreamReader(process.inputStream)).readText()
            val error = BufferedReader(InputStreamReader(process.errorStream)).readText()
            val code = process.waitFor()
            ExecResult(code == 0, output, error.ifEmpty { "exit=$code" })
        }.getOrElse { ExecResult(false, "", it.message ?: "exec failed") }
    }

    private data class ExecResult(
        val success: Boolean,
        val output: String,
        val message: String
    )
}

package com.example.glmrootagent.core.agent

import org.json.JSONObject

sealed class AgentToolCall {
    data class ScanDirectory(val path: String, val extensions: List<String>, val recursive: Boolean) : AgentToolCall()
    data class ReadFile(val path: String, val maxBytes: Int) : AgentToolCall()
    data class PreviewPatch(val path: String, val replacementContent: String, val patchType: PatchType) : AgentToolCall()
    data class BackupFile(val path: String) : AgentToolCall()
    data class WriteFile(val path: String, val content: String, val backupId: String, val confirmToken: String) : AgentToolCall()
    data class RestoreBackup(val backupId: String) : AgentToolCall()
}

enum class PatchType {
    REPLACE_ALL,
    REPLACE_SECTION,
    REWRITE_FILE
}

data class ConfirmToken(
    val token: String,
    val path: String,
    val backupId: String,
    val issuedAt: Long
)

data class ToolCallEnvelope(
    val call: AgentToolCall,
    val riskLevel: RiskLevel,
    val rawArguments: JSONObject
)

enum class RiskLevel {
    READ_ONLY,
    NORMAL_WRITE,
    HIGH_RISK_WRITE,
    BLOCKED
}

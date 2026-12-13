package com.example.glmrootagent.core.agent

import java.io.File

class PathPolicy(
    val authorizedRoots: Set<String>
) {
    fun evaluateRisk(call: AgentToolCall): RiskLevel {
        val path = when (call) {
            is AgentToolCall.ScanDirectory -> call.path
            is AgentToolCall.ReadFile -> call.path
            is AgentToolCall.PreviewPatch -> call.path
            is AgentToolCall.BackupFile -> call.path
            is AgentToolCall.WriteFile -> call.path
            is AgentToolCall.RestoreBackup -> return RiskLevel.NORMAL_WRITE
        }

        if (isBlocked(path)) return RiskLevel.BLOCKED
        if (!isUnderAuthorizedRoot(path)) return RiskLevel.BLOCKED

        return when (call) {
            is AgentToolCall.ScanDirectory,
            is AgentToolCall.ReadFile -> RiskLevel.READ_ONLY
            is AgentToolCall.PreviewPatch,
            is AgentToolCall.BackupFile -> RiskLevel.NORMAL_WRITE
            is AgentToolCall.WriteFile -> if (isSensitive(path)) RiskLevel.HIGH_RISK_WRITE else RiskLevel.NORMAL_WRITE
            is AgentToolCall.RestoreBackup -> RiskLevel.NORMAL_WRITE
        }
    }

    fun isUnderAuthorizedRoot(path: String): Boolean {
        val canonical = File(path).canonicalPath
        return authorizedRoots.any { root ->
            val rootCanonical = File(root).canonicalPath
            canonical == rootCanonical || canonical.startsWith("$rootCanonical${File.separator}")
        }
    }

    private fun isBlocked(path: String): Boolean {
        val blocked = listOf(
            "/boot", "/recovery", "/vendor", "/firmware",
            "/data/adb", "/data/system", "/proc", "/sys"
        )
        val canonical = File(path).canonicalPath
        return blocked.any { canonical.startsWith(it) }
    }

    private fun isSensitive(path: String): Boolean {
        val sensitive = listOf(
            "/data/data/", "/sdcard/Android/data/", "databases/", "shared_prefs/"
        )
        val canonical = File(path).canonicalPath
        return sensitive.any { canonical.contains(it) }
    }
}

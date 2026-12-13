package com.example.glmrootagent.core.agent

import com.example.glmrootagent.core.glm.ToolCall
import org.json.JSONObject

class AgentToolParser(
    private val pathPolicy: PathPolicy
) {
    fun parse(call: ToolCall): ToolCallEnvelope {
        val args = JSONObject(call.arguments)
        val callParsed = when (call.name) {
            "scan_directory" -> AgentToolCall.ScanDirectory(
                path = args.getString("path"),
                extensions = args.optJSONArray("extensions")?.toStringList().orEmpty(),
                recursive = args.optBoolean("recursive", false)
            )
            "read_file" -> AgentToolCall.ReadFile(
                path = args.getString("path"),
                maxBytes = args.optInt("max_bytes", 256 * 1024)
            )
            "preview_patch" -> AgentToolCall.PreviewPatch(
                path = args.getString("path"),
                replacementContent = args.getString("replacement_content"),
                patchType = runCatching { PatchType.valueOf(args.getString("patch_type").uppercase()) }
                    .getOrDefault(PatchType.REWRITE_FILE)
            )
            "backup_file" -> AgentToolCall.BackupFile(args.getString("path"))
            "write_file" -> AgentToolCall.WriteFile(
                path = args.getString("path"),
                content = args.getString("content"),
                backupId = args.getString("backup_id"),
                confirmToken = args.getString("confirm_token")
            )
            "restore_backup" -> AgentToolCall.RestoreBackup(args.getString("backup_id"))
            else -> throw IllegalArgumentException("Unknown tool: ${call.name}")
        }

        val risk = pathPolicy.evaluateRisk(callParsed)
        return ToolCallEnvelope(callParsed, risk, args)
    }

    private fun org.json.JSONArray.toStringList(): List<String> =
        (0 until length()).map { getString(it) }
}

package com.example.glmrootagent.core.agent

import com.example.glmrootagent.core.glm.AgentToolDefinition

object AgentToolCatalog {
    fun definitions(): List<AgentToolDefinition> = listOf(
        AgentToolDefinition(
            name = "scan_directory",
            description = "扫描已授权目录中的文件和子目录。",
            parametersJsonSchema = """
            {
              "type": "object",
              "properties": {
                "path": {"type": "string"},
                "extensions": {"type": "array", "items": {"type": "string"}},
                "recursive": {"type": "boolean"}
              },
              "required": ["path"]
            }
            """.trimIndent()
        ),
        AgentToolDefinition(
            name = "read_file",
            description = "读取授权目录内的文本文件。",
            parametersJsonSchema = """
            {
              "type": "object",
              "properties": {
                "path": {"type": "string"},
                "max_bytes": {"type": "integer"}
              },
              "required": ["path"]
            }
            """.trimIndent()
        ),
        AgentToolDefinition(
            name = "preview_patch",
            description = "生成文件修改预览，不直接写入磁盘。",
            parametersJsonSchema = """
            {
              "type": "object",
              "properties": {
                "path": {"type": "string"},
                "replacement_content": {"type": "string"},
                "patch_type": {"type": "string", "enum": ["REPLACE_ALL", "REPLACE_SECTION", "REWRITE_FILE"]}
              },
              "required": ["path", "replacement_content", "patch_type"]
            }
            """.trimIndent()
        ),
        AgentToolDefinition(
            name = "backup_file",
            description = "写入前备份目标文件。",
            parametersJsonSchema = """
            {
              "type": "object",
              "properties": {"path": {"type": "string"}},
              "required": ["path"]
            }
            """.trimIndent()
        ),
        AgentToolDefinition(
            name = "write_file",
            description = "用户确认后，用备份保护机制写回文件。",
            parametersJsonSchema = """
            {
              "type": "object",
              "properties": {
                "path": {"type": "string"},
                "content": {"type": "string"},
                "backup_id": {"type": "string"},
                "confirm_token": {"type": "string"}
              },
              "required": ["path", "content", "backup_id", "confirm_token"]
            }
            """.trimIndent()
        ),
        AgentToolDefinition(
            name = "restore_backup",
            description = "从已有备份恢复文件。",
            parametersJsonSchema = """
            {
              "type": "object",
              "properties": {"backup_id": {"type": "string"}},
              "required": ["backup_id"]
            }
            """.trimIndent()
        )
    )
}

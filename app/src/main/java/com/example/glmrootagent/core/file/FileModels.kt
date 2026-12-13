package com.example.glmrootagent.core.file

data class FileNode(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val readable: Boolean
)

data class FileContent(
    val path: String,
    val content: String,
    val charset: String,
    val truncated: Boolean,
    val bytesRead: Long
)

data class PatchPreview(
    val path: String,
    val original: String,
    val revised: String,
    val addedLines: Int,
    val removedLines: Int,
    val riskLevel: String
)

data class BackupRecord(
    val backupId: String,
    val originalPath: String,
    val backupPath: String,
    val beforeHash: String,
    val afterHash: String?,
    val permission: String,
    val createdAt: Long,
    val restoredAt: Long?
)

data class WriteResult(
    val success: Boolean,
    val path: String,
    val afterHash: String?,
    val message: String
)

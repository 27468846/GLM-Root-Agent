package com.example.glmrootagent.core.file

import com.example.glmrootagent.core.agent.PathPolicy
import com.example.glmrootagent.core.root.RootHelper
import com.example.glmrootagent.core.root.RootRequest
import java.io.File
import java.security.MessageDigest

class LocalFileService(
    private val rootHelper: RootHelper,
    private val pathPolicy: PathPolicy
) : FileService {

    override suspend fun scanDirectory(
        root: String,
        extensions: List<String>,
        recursive: Boolean
    ): List<FileNode> {
        val rootFile = File(root)
        if (!rootFile.exists()) return emptyList()
        return rootFile.walkTopDown()
            .let { if (recursive) it else it.take(1) }
            .filter { file ->
                file.isDirectory || extensions.isEmpty() || extensions.any { file.name.endsWith(it, ignoreCase = true) }
            }
            .map { file ->
                FileNode(
                    path = file.canonicalPath,
                    name = file.name,
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isFile) file.length() else 0,
                    lastModified = file.lastModified(),
                    readable = file.canRead()
                )
            }
            .toList()
    }

    override suspend fun readFile(path: String, maxBytes: Int): FileContent {
        val response = rootHelper.execute(
            RootRequest(
                action = "read_file",
                arguments = mapOf("path" to path, "max_bytes" to maxBytes.toString()),
                requestId = "read-$path"
            )
        )
        if (!response.success) throw IllegalStateException(response.message)
        return FileContent(
            path = path,
            content = response.payload["content"].orEmpty(),
            charset = response.payload["charset"] ?: "UTF-8",
            truncated = response.payload["truncated"] == "true",
            bytesRead = response.payload["bytes_read"]?.toLongOrNull() ?: 0
        )
    }

    override suspend fun previewPatch(path: String, revised: String, patchType: String): PatchPreview {
        val original = readFile(path, Int.MAX_VALUE).content
        val removed = original.lines().size - revised.lines().size
        return PatchPreview(
            path = path,
            original = original,
            revised = revised,
            addedLines = revised.lines().size,
            removedLines = removed.coerceAtLeast(0),
            riskLevel = pathPolicy.evaluateRisk(
                com.example.glmrootagent.core.agent.AgentToolCall.PreviewPatch(
                    path, revised,
                    com.example.glmrootagent.core.agent.PatchType.valueOf(patchType.uppercase())
                )
            ).name
        )
    }

    override suspend fun backupFile(path: String): BackupRecord {
        val response = rootHelper.execute(
            RootRequest(
                action = "backup_file",
                arguments = mapOf("path" to path),
                requestId = "backup-$path"
            )
        )
        if (!response.success) throw IllegalStateException(response.message)
        return BackupRecord(
            backupId = response.payload["backup_id"].orEmpty(),
            originalPath = path,
            backupPath = response.payload["backup_path"].orEmpty(),
            beforeHash = response.payload["before_hash"].orEmpty(),
            afterHash = null,
            permission = response.payload["permission"].orEmpty(),
            createdAt = System.currentTimeMillis(),
            restoredAt = null
        )
    }

    override suspend fun writeFile(
        path: String,
        content: String,
        backupId: String,
        confirmToken: String
    ): WriteResult {
        val response = rootHelper.execute(
            RootRequest(
                action = "write_file",
                arguments = mapOf(
                    "path" to path,
                    "content" to content,
                    "backup_id" to backupId,
                    "confirm_token" to confirmToken
                ),
                requestId = "write-$path"
            )
        )
        return WriteResult(
            success = response.success,
            path = path,
            afterHash = response.payload["after_hash"],
            message = response.message
        )
    }

    override suspend fun restoreBackup(backupId: String): WriteResult {
        val response = rootHelper.execute(
            RootRequest(
                action = "restore_backup",
                arguments = mapOf("backup_id" to backupId),
                requestId = "restore-$backupId"
            )
        )
        return WriteResult(
            success = response.success,
            path = response.payload["original_path"].orEmpty(),
            afterHash = response.payload["after_hash"],
            message = response.message
        )
    }

    internal fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

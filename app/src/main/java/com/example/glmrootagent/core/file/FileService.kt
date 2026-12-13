package com.example.glmrootagent.core.file

interface FileService {
    suspend fun scanDirectory(root: String, extensions: List<String>, recursive: Boolean): List<FileNode>
    suspend fun readFile(path: String, maxBytes: Int): FileContent
    suspend fun previewPatch(path: String, revised: String, patchType: String): PatchPreview
    suspend fun backupFile(path: String): BackupRecord
    suspend fun writeFile(path: String, content: String, backupId: String, confirmToken: String): WriteResult
    suspend fun restoreBackup(backupId: String): WriteResult
}

package com.example.glmrootagent.core.root

interface RootHelper {
    suspend fun status(): RootStatus
    suspend fun execute(request: RootRequest): RootResponse
}

object RootActions {
    const val CHECK_ROOT = "check_root"
    const val READ_FILE = "read_file"
    const val BACKUP_FILE = "backup_file"
    const val WRITE_FILE = "write_file"
    const val RESTORE_BACKUP = "restore_backup"
}

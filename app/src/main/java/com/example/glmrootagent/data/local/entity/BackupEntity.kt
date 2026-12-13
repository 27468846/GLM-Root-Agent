package com.example.glmrootagent.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "backups")
data class BackupEntity(
    @PrimaryKey val backupId: String,
    val originalPath: String,
    val backupPath: String,
    val beforeHash: String,
    val afterHash: String?,
    val permission: String,
    val createdAt: Long,
    val restoredAt: Long?
)

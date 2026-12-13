package com.example.glmrootagent.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "authorized_directories")
data class AuthorizedDirectoryEntity(
    @PrimaryKey val path: String,
    val displayName: String,
    val accessLevel: String,
    val grantedAt: Long
)

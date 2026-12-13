package com.example.glmrootagent.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.glmrootagent.data.local.entity.BackupEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BackupDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(backup: BackupEntity)

    @Query("SELECT * FROM backups ORDER BY createdAt DESC")
    fun observeBackups(): Flow<List<BackupEntity>>

    @Query("SELECT * FROM backups WHERE backupId = :id")
    suspend fun getBackup(id: String): BackupEntity?
}

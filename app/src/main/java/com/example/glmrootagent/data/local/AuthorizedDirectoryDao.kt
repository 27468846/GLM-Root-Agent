package com.example.glmrootagent.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.glmrootagent.data.local.entity.AuthorizedDirectoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AuthorizedDirectoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(directory: AuthorizedDirectoryEntity)

    @Query("SELECT * FROM authorized_directories ORDER BY grantedAt DESC")
    fun observeDirectories(): Flow<List<AuthorizedDirectoryEntity>>

    @Query("DELETE FROM authorized_directories WHERE path = :path")
    suspend fun remove(path: String)
}

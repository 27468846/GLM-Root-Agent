package com.example.glmrootagent.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.glmrootagent.data.local.entity.AuthorizedDirectoryEntity
import com.example.glmrootagent.data.local.entity.BackupEntity
import com.example.glmrootagent.data.local.entity.MessageEntity
import com.example.glmrootagent.data.local.entity.SessionEntity

@Database(
    entities = [
        SessionEntity::class,
        MessageEntity::class,
        BackupEntity::class,
        AuthorizedDirectoryEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao
    abstract fun backupDao(): BackupDao
    abstract fun directoryDao(): AuthorizedDirectoryDao
}

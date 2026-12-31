package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        RecentItemEntity::class,
        SkillEntity::class,
        PatchEntity::class,
        BackupEntity::class,
        ExecutionReportEntity::class,
        TaskHistoryEntity::class,
        MemoryScanEntity::class,
        BuildRecordEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun recentItemDao(): RecentItemDao
    abstract fun skillDao(): SkillDao
    abstract fun patchDao(): PatchDao
    abstract fun backupDao(): BackupDao
    abstract fun executionReportDao(): ExecutionReportDao
    abstract fun taskHistoryDao(): TaskHistoryDao
    abstract fun memoryScanDao(): MemoryScanDao
    abstract fun buildRecordDao(): BuildRecordDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "apk_agent_pro.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

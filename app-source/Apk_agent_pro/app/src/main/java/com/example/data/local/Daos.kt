package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RecentItemDao {
    @Query("SELECT * FROM recent_items ORDER BY openedAt DESC LIMIT 20")
    fun observeAll(): Flow<List<RecentItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: RecentItemEntity)

    @Query("DELETE FROM recent_items WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SkillDao {
    @Query("SELECT * FROM skills ORDER BY isBuiltIn ASC, createdAt DESC")
    fun observeAll(): Flow<List<SkillEntity>>

    @Query("SELECT COUNT(*) FROM skills")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(skills: List<SkillEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(skill: SkillEntity)

    @Update
    suspend fun update(skill: SkillEntity)

    @Query("UPDATE skills SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE skills SET executionCount = executionCount + 1, lastExecutedAt = :now WHERE id = :id")
    suspend fun recordExecution(id: String, now: Long)

    @Query("SELECT * FROM skills WHERE isEnabled = 1 AND isTrusted = 1")
    suspend fun getActiveTrustedSkills(): List<SkillEntity>

    @Query("DELETE FROM skills WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteUserSkill(id: String)
}

@Dao
interface PatchDao {
    @Query("SELECT * FROM patches ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<PatchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(patch: PatchEntity)

    @Query("DELETE FROM patches WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface BackupDao {
    @Query("SELECT * FROM backups ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BackupEntity>>

    @Query("SELECT * FROM backups WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): BackupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(backup: BackupEntity)

    @Query("DELETE FROM backups WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ExecutionReportDao {
    @Query("SELECT * FROM execution_reports ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ExecutionReportEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(report: ExecutionReportEntity)

    @Query("DELETE FROM execution_reports WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface TaskHistoryDao {
    @Query("SELECT * FROM task_history ORDER BY createdAt DESC LIMIT 50")
    fun observeAll(): Flow<List<TaskHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: TaskHistoryEntity)
}

@Dao
interface MemoryScanDao {
    @Query("SELECT * FROM memory_scans ORDER BY createdAt DESC LIMIT 30")
    fun observeAll(): Flow<List<MemoryScanEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(scan: MemoryScanEntity)

    @Query("DELETE FROM memory_scans")
    suspend fun clearAll()
}

@Dao
interface BuildRecordDao {
    @Query("SELECT * FROM build_records ORDER BY createdAt DESC LIMIT 30")
    fun observeAll(): Flow<List<BuildRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: BuildRecordEntity)
}

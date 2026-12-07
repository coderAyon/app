package com.example.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PolicyDao {
    @Query("SELECT * FROM policies WHERE id = :id LIMIT 1")
    fun observePolicy(id: String = PolicyEntity.ACTIVE_POLICY_ID): Flow<PolicyEntity?>

    @Query("SELECT * FROM policies WHERE id = :id LIMIT 1")
    suspend fun getPolicy(id: String = PolicyEntity.ACTIVE_POLICY_ID): PolicyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPolicy(policy: PolicyEntity)

    @Query("UPDATE policies SET isDeviceLocked = :locked, emergencyUnlockedUntilMs = :unlockedUntilMs, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateLockState(
        locked: Boolean,
        unlockedUntilMs: Long,
        updatedAt: Long,
        id: String = PolicyEntity.ACTIVE_POLICY_ID
    )

    @Query("UPDATE policies SET mindfulBreakUntilMs = :untilMs, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateMindfulBreak(
        untilMs: Long,
        updatedAt: Long,
        id: String = PolicyEntity.ACTIVE_POLICY_ID
    )

    @Query("DELETE FROM policies")
    suspend fun clearAll()
}

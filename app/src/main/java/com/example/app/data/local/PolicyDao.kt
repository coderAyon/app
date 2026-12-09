package com.example.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PolicyDao {
    @Query("SELECT * FROM policies WHERE id = :id LIMIT 1")
    fun observePolicy(id: String = PolicyEntity.ACTIVE_POLICY_ID): Flow<PolicyEntity?>

    @Query("SELECT * FROM policies WHERE id = :id LIMIT 1")
    suspend fun getPolicy(id: String = PolicyEntity.ACTIVE_POLICY_ID): PolicyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPolicy(policy: PolicyEntity)

    @Transaction
    suspend fun upsertRemotePolicyPreservingLocalWindows(
        remote: PolicyEntity,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val existing = getPolicy(remote.id)
        if (existing == null) {
            upsertPolicy(remote)
            return
        }

        val preservedMindfulBreak = if (!remote.doomscrollGuardEnabled) {
            0L
        } else if (existing.mindfulBreakUntilMs > nowMs && existing.mindfulBreakUntilMs > remote.mindfulBreakUntilMs) {
            existing.mindfulBreakUntilMs
        } else {
            remote.mindfulBreakUntilMs
        }

        val useLockSequence = remote.lockSequence > 0L || existing.lockSequence > 0L
        val parentReLockedAfterUnlock = remote.isDeviceLocked && if (useLockSequence) {
            remote.lockSequence > existing.lockSequence
        } else {
            remote.lockUpdatedAt > existing.lockUpdatedAt ||
                (remote.lockUpdatedAt == 0L &&
                    !existing.isDeviceLocked &&
                    existing.emergencyUnlockedUntilMs == 0L &&
                    remote.updatedAt > existing.updatedAt)
        }
        val keepLocalEmergencyUnlock = !parentReLockedAfterUnlock &&
            existing.emergencyUnlockedUntilMs > nowMs &&
            existing.emergencyUnlockedUntilMs > remote.emergencyUnlockedUntilMs

        val keepLocalSetupActivated = existing.childSetupComplete && !remote.childSetupComplete

        upsertPolicy(
            remote.copy(
                mindfulBreakUntilMs = preservedMindfulBreak,
                lockUpdatedAt = maxOf(remote.lockUpdatedAt, existing.lockUpdatedAt),
                lockSequence = maxOf(remote.lockSequence, existing.lockSequence),
                childSetupComplete = existing.childSetupComplete || remote.childSetupComplete,
                protectionEnabled = if (keepLocalSetupActivated) existing.protectionEnabled else remote.protectionEnabled,
                emergencyUnlockedUntilMs = if (keepLocalEmergencyUnlock) {
                    existing.emergencyUnlockedUntilMs
                } else {
                    remote.emergencyUnlockedUntilMs
                },
                isDeviceLocked = if (keepLocalEmergencyUnlock) false else remote.isDeviceLocked
            )
        )
    }

    @Query(
        "UPDATE policies SET isDeviceLocked = :locked, emergencyUnlockedUntilMs = :unlockedUntilMs, " +
            "lockUpdatedAt = CASE WHEN :updatedAt > lockUpdatedAt THEN :updatedAt ELSE lockUpdatedAt END, " +
            "lockSequence = lockSequence + 1, updatedAt = :updatedAt WHERE id = :id"
    )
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

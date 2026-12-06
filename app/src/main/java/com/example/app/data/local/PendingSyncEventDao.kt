package com.example.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface PendingSyncEventDao {
    @Query("SELECT * FROM pending_sync_events ORDER BY createdAt ASC")
    suspend fun getAll(): List<PendingSyncEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: PendingSyncEventEntity): Long

    @Query("DELETE FROM pending_sync_events WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pending_sync_events")
    suspend fun clearAll()
}

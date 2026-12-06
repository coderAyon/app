package com.example.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pending_sync_events")
data class PendingSyncEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val eventType: String,
    val payloadJson: String,
    val createdAt: Long
)

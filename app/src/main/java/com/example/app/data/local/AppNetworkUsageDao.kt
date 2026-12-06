package com.example.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AppNetworkUsageDao {
    @Query("SELECT * FROM app_network_usage WHERE date = :date ORDER BY (wifiBytes + mobileBytes) DESC")
    fun observeByDate(date: String): Flow<List<AppNetworkUsageEntity>>

    @Query("SELECT * FROM app_network_usage WHERE date = :date ORDER BY (wifiBytes + mobileBytes) DESC")
    suspend fun getByDate(date: String): List<AppNetworkUsageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<AppNetworkUsageEntity>)

    @Query("UPDATE app_network_usage SET syncedToRemote = 1 WHERE date = :date")
    suspend fun markDateSynced(date: String)

    @Query("DELETE FROM app_network_usage WHERE date < :cutoffDate")
    suspend fun deleteOlderThan(cutoffDate: String)

    @Query("DELETE FROM app_network_usage")
    suspend fun clearAll()
}

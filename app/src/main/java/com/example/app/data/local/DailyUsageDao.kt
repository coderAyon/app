package com.example.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.app.domain.model.IntMapCodec
import com.example.app.domain.model.LongMapCodec
import com.example.app.domain.model.SocialAppCatalog
import kotlinx.coroutines.flow.Flow

@Dao
interface DailyUsageDao {
    @Query("SELECT * FROM daily_usage WHERE date = :date LIMIT 1")
    fun observeByDate(date: String): Flow<DailyUsageEntity?>

    @Query("SELECT * FROM daily_usage WHERE date = :date LIMIT 1")
    suspend fun getByDate(date: String): DailyUsageEntity?

    @Query("SELECT * FROM daily_usage ORDER BY date DESC LIMIT :limit")
    fun observeRecentDays(limit: Int = 7): Flow<List<DailyUsageEntity>>

    @Query("SELECT * FROM daily_usage WHERE syncedToRemote = 0")
    suspend fun getUnsyncedEntries(): List<DailyUsageEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: DailyUsageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DailyUsageEntity)

    @Query("UPDATE daily_usage SET dailyReelsCount = dailyReelsCount + 1, lastUpdatedAt = :nowMs, syncedToRemote = 0 WHERE date = :date")
    suspend fun incrementReelsInternal(date: String, nowMs: Long)

    @Query("UPDATE daily_usage SET appReelsCountsJson = :appReelsJson, lastUpdatedAt = :nowMs, syncedToRemote = 0 WHERE date = :date")
    suspend fun updateAppReelsCountsInternal(date: String, appReelsJson: String, nowMs: Long)

    @Transaction
    suspend fun incrementReelsCount(date: String, nowMs: Long, sourcePackage: String = ""): DailyUsageEntity {
        insertIfAbsent(DailyUsageEntity(date = date, lastUpdatedAt = nowMs))
        incrementReelsInternal(date = date, nowMs = nowMs)
        val after = getByDate(date) ?: DailyUsageEntity(date = date, dailyReelsCount = 1, lastUpdatedAt = nowMs)
        val cleanPkg = sourcePackage.trim()
        if (cleanPkg.isNotBlank()) {
            val canonical = SocialAppCatalog.canonicalPackageFor(cleanPkg)
            val updatedMap = after.perAppReelsMap().toMutableMap()
            updatedMap[canonical] = (updatedMap[canonical] ?: 0) + 1
            val json = IntMapCodec.encode(updatedMap)
            updateAppReelsCountsInternal(date = date, appReelsJson = json, nowMs = nowMs)
            return after.copy(appReelsCountsJson = json, lastUpdatedAt = nowMs, syncedToRemote = false)
        }
        return after
    }

    @Query("UPDATE daily_usage SET doomscrollBursts = doomscrollBursts + 1, lastUpdatedAt = :nowMs, syncedToRemote = 0 WHERE date = :date")
    suspend fun incrementDoomscrollBurstsInternal(date: String, nowMs: Long)

    @Transaction
    suspend fun incrementDoomscrollBursts(date: String, nowMs: Long): DailyUsageEntity {
        insertIfAbsent(DailyUsageEntity(date = date, lastUpdatedAt = nowMs))
        incrementDoomscrollBurstsInternal(date = date, nowMs = nowMs)
        return getByDate(date) ?: DailyUsageEntity(date = date, doomscrollBursts = 1, lastUpdatedAt = nowMs)
    }

    @Transaction
    suspend fun updateScreenTimeMetrics(
        date: String,
        totalScreenTimeMs: Long,
        facebookTimeMs: Long,
        instagramTimeMs: Long,
        youtubeTimeMs: Long,
        tiktokTimeMs: Long,
        nowMs: Long,
        appUsageMs: Map<String, Long> = emptyMap()
    ): DailyUsageEntity {
        val current = getByDate(date) ?: DailyUsageEntity(date = date, lastUpdatedAt = nowMs)
        val nextTotal = maxOf(current.totalScreenTimeMs, totalScreenTimeMs)
        val nextFb = maxOf(current.facebookTimeMs, facebookTimeMs)
        val nextIg = maxOf(current.instagramTimeMs, instagramTimeMs)
        val nextYt = maxOf(current.youtubeTimeMs, youtubeTimeMs)
        val nextTt = maxOf(current.tiktokTimeMs, tiktokTimeMs)
        val recordedApps = current.appUsageMap()
        val nextApps = recordedApps.toMutableMap()
        appUsageMs.forEach { (pkg, ms) -> if (ms > (nextApps[pkg] ?: 0L)) nextApps[pkg] = ms }
        val recordedReels = current.perAppReelsMap()
        val filteredReels = recordedReels.filterKeys(SocialAppCatalog::isShortFormCapablePackage)
        val removedCount = recordedReels.entries.sumOf { (pkg, count) ->
            if (pkg in filteredReels) 0L else count.toLong()
        }
        val metricsChanged = nextTotal != current.totalScreenTimeMs ||
            nextFb != current.facebookTimeMs ||
            nextIg != current.instagramTimeMs ||
            nextYt != current.youtubeTimeMs ||
            nextTt != current.tiktokTimeMs ||
            nextApps != recordedApps ||
            removedCount > 0L
        val updated = current.copy(
            totalScreenTimeMs = nextTotal,
            facebookTimeMs = nextFb,
            instagramTimeMs = nextIg,
            youtubeTimeMs = nextYt,
            tiktokTimeMs = nextTt,
            appUsageMsJson = if (nextApps != recordedApps) LongMapCodec.encode(nextApps) else current.appUsageMsJson,
            dailyReelsCount = (current.dailyReelsCount - removedCount).coerceAtLeast(0L).toInt(),
            appReelsCountsJson = if (removedCount > 0L) IntMapCodec.encode(filteredReels) else current.appReelsCountsJson,
            lastUpdatedAt = if (metricsChanged || current.lastUpdatedAt == 0L) nowMs else current.lastUpdatedAt,
            syncedToRemote = if (metricsChanged) false else current.syncedToRemote
        )
        if (metricsChanged || current.lastUpdatedAt == 0L) {
            upsert(updated)
        }
        return updated
    }

    @Query(
        "UPDATE daily_usage SET syncedToRemote = 1 " +
            "WHERE date = :date AND dailyReelsCount = :expectedReelsCount " +
            "AND doomscrollBursts = :expectedBursts AND lastUpdatedAt = :expectedUpdatedAt"
    )
    suspend fun markSyncedIfUnchanged(
        date: String,
        expectedReelsCount: Int,
        expectedBursts: Int,
        expectedUpdatedAt: Long
    )

    @Query("UPDATE daily_usage SET syncedToRemote = 1 WHERE date = :date")
    suspend fun markSynced(date: String)

    @Query("DELETE FROM daily_usage WHERE date < :cutoffDate")
    suspend fun deleteOlderThan(cutoffDate: String)

    @Query("DELETE FROM daily_usage")
    suspend fun clearAll()
}

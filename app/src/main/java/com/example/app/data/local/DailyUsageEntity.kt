package com.example.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.app.domain.model.IntMapCodec
import com.example.app.domain.model.LongMapCodec
import com.example.app.domain.model.SocialApp

@Entity(tableName = "daily_usage")
data class DailyUsageEntity(
    @PrimaryKey
    val date: String,
    val dailyReelsCount: Int = 0,
    val appReelsCountsJson: String = "{}",
    val totalScreenTimeMs: Long = 0L,
    val facebookTimeMs: Long = 0L,
    val instagramTimeMs: Long = 0L,
    val youtubeTimeMs: Long = 0L,
    val tiktokTimeMs: Long = 0L,
    val doomscrollBursts: Int = 0,
    val lastUpdatedAt: Long = 0L,
    val syncedToRemote: Boolean = false,
    val appUsageMsJson: String = "{}"
) {
    fun perAppReelsMap(): Map<String, Int> = IntMapCodec.decode(appReelsCountsJson)

    /** Screen time of every app that day, by package. Empty for days recorded before this was kept. */
    fun appUsageMap(): Map<String, Long> = LongMapCodec.decode(appUsageMsJson)

    fun socialUsageMap(): Map<String, Long> = mapOf(
        SocialApp.FACEBOOK.primaryPackage to facebookTimeMs,
        SocialApp.INSTAGRAM.primaryPackage to instagramTimeMs,
        SocialApp.YOUTUBE.primaryPackage to youtubeTimeMs,
        SocialApp.TIKTOK.primaryPackage to tiktokTimeMs
    )
}

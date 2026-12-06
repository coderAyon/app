package com.example.app.data.local

import androidx.room.Entity
import com.example.app.domain.model.AppNetworkStats

@Entity(
    tableName = "app_network_usage",
    primaryKeys = ["date", "packageName"]
)
data class AppNetworkUsageEntity(
    val date: String,
    val packageName: String,
    val appName: String,
    val wifiBytes: Long,
    val mobileBytes: Long,
    val isSocialApp: Boolean,
    val lastUpdatedAt: Long,
    val syncedToRemote: Boolean = false
) {
    fun toDomain(): AppNetworkStats {
        return AppNetworkStats(
            packageName = packageName,
            appName = appName,
            wifiBytes = wifiBytes,
            mobileBytes = mobileBytes,
            isSocialApp = isSocialApp
        )
    }
}

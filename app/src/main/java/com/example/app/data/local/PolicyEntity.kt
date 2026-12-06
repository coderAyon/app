package com.example.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.app.domain.model.ChildDevicePolicy

@Entity(tableName = "policies")
data class PolicyEntity(
    @PrimaryKey
    val id: String = ACTIVE_POLICY_ID,
    val childDeviceId: String,
    val parentId: String,
    val deviceName: String,
    val parentPinHash: String,
    val reelsLimit: Int,
    val isDeviceLocked: Boolean,
    val studyModeEnabled: Boolean,
    val cutAllSocialInternet: Boolean,
    val blockedPackagesCsv: String,
    val internetBlockedPackagesCsv: String,
    val emergencyUnlockedUntilMs: Long,
    val updatedAt: Long
) {
    fun toDomain(): ChildDevicePolicy {
        return ChildDevicePolicy(
            childDeviceId = childDeviceId,
            parentId = parentId,
            deviceName = deviceName,
            parentPinHash = parentPinHash,
            reelsLimit = reelsLimit,
            isDeviceLocked = isDeviceLocked,
            studyModeEnabled = studyModeEnabled,
            cutAllSocialInternet = cutAllSocialInternet,
            blockedPackages = decodeSet(blockedPackagesCsv),
            internetBlockedPackages = decodeSet(internetBlockedPackagesCsv),
            emergencyUnlockedUntilMs = emergencyUnlockedUntilMs,
            updatedAt = updatedAt
        )
    }

    companion object {
        const val ACTIVE_POLICY_ID = "active_policy"

        fun fromDomain(policy: ChildDevicePolicy): PolicyEntity {
            return PolicyEntity(
                id = ACTIVE_POLICY_ID,
                childDeviceId = policy.childDeviceId,
                parentId = policy.parentId,
                deviceName = policy.deviceName,
                parentPinHash = policy.parentPinHash,
                reelsLimit = policy.reelsLimit,
                isDeviceLocked = policy.isDeviceLocked,
                studyModeEnabled = policy.studyModeEnabled,
                cutAllSocialInternet = policy.cutAllSocialInternet,
                blockedPackagesCsv = encodeSet(policy.blockedPackages),
                internetBlockedPackagesCsv = encodeSet(policy.internetBlockedPackages),
                emergencyUnlockedUntilMs = policy.emergencyUnlockedUntilMs,
                updatedAt = policy.updatedAt
            )
        }

        private fun encodeSet(items: Set<String>): String =
            items.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString(",")

        private fun decodeSet(csv: String): Set<String> =
            csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }
}

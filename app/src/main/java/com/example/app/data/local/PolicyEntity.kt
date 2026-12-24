package com.example.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.DoomscrollLimit
import com.example.app.domain.model.HideAppMode
import com.example.app.domain.model.IntMapCodec
import com.example.app.domain.model.LongMapCodec
import com.example.app.domain.model.PrayerReminderSettings
import com.example.app.domain.model.ScheduleRule
import com.example.app.domain.model.ScheduleType
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "policies")
data class PolicyEntity(
    @PrimaryKey
    val id: String = ACTIVE_POLICY_ID,
    val childDeviceId: String,
    val parentId: String,
    val deviceName: String,
    val deviceManufacturer: String = "",
    val deviceModel: String = "",
    val productName: String = "",
    val androidVersion: String = "",
    val phoneFinish: String = "",
    val devicePhotoBase64: String = "",
    val parentNickname: String = "",
    val parentAvatarBase64: String = "",
    val parentPinHash: String,
    val reelsLimit: Int,
    val isDeviceLocked: Boolean,
    val studyModeEnabled: Boolean,
    val youtubeStudyModeEnabled: Boolean = false,
    val browserStudyModeEnabled: Boolean = false,
    val examModeEnabled: Boolean = false,
    val examDateMs: Long = 0L,
    val cutAllSocialInternet: Boolean,
    val blockedPackagesCsv: String,
    val internetBlockedPackagesCsv: String,
    val emergencyUnlockedUntilMs: Long,
    val dnsFilterEnabled: Boolean = true,
    val blockSocialWeb: Boolean = false,
    val blockAdultDomains: Boolean = true,
    val blockedDomainsCsv: String = "",
    val doomscrollGuardEnabled: Boolean = true,
    val doomscrollReelsThreshold: Int = DoomscrollLimit.DEFAULT,
    val prayerRemindersConfig: String = "",
    val mindfulBreakUntilMs: Long = 0L,
    val hideAppIcon: Boolean = false,
    val hideAppMode: String = HideAppMode.VISIBLE.name,
    val protectionEnabled: Boolean = true,
    val childSetupComplete: Boolean = true,
    val requirePinAfterBoot: Boolean = true,
    val blockPowerMenu: Boolean = true,
    val antiBypassGuardEnabled: Boolean = true,
    val lockUpdatedAt: Long = 0L,
    val lockSequence: Long = 0L,
    val schedulesJson: String = "",
    val perAppReelsLimitsJson: String = "{}",
    val perAppTimeLimitsMinutesJson: String = "{}",
    val perAppTempUnlockUntilJson: String = "{}",
    val studyModeBlockedPackagesCsv: String = "",
    val cutSocialInternetPackagesCsv: String = "",
    val updatedAt: Long
) {
    fun toDomain(): ChildDevicePolicy {
        return ChildDevicePolicy(
            childDeviceId = childDeviceId,
            parentId = parentId,
            deviceName = deviceName,
            deviceManufacturer = deviceManufacturer,
            deviceModel = deviceModel,
            productName = productName,
            androidVersion = androidVersion,
            phoneFinish = phoneFinish,
            devicePhotoBase64 = devicePhotoBase64,
            parentNickname = parentNickname,
            parentAvatarBase64 = parentAvatarBase64,
            parentPinHash = parentPinHash,
            reelsLimit = reelsLimit,
            isDeviceLocked = isDeviceLocked,
            studyModeEnabled = studyModeEnabled,
            youtubeStudyModeEnabled = youtubeStudyModeEnabled,
            browserStudyModeEnabled = browserStudyModeEnabled,
            examModeEnabled = examModeEnabled,
            examDateMs = examDateMs,
            cutAllSocialInternet = cutAllSocialInternet,
            blockedPackages = decodeSet(blockedPackagesCsv),
            internetBlockedPackages = decodeSet(internetBlockedPackagesCsv),
            emergencyUnlockedUntilMs = emergencyUnlockedUntilMs,
            dnsFilterEnabled = dnsFilterEnabled,
            blockSocialWeb = blockSocialWeb,
            blockAdultDomains = blockAdultDomains,
            blockedDomains = decodeSet(blockedDomainsCsv),
            doomscrollGuardEnabled = doomscrollGuardEnabled,
            doomscrollReelsThreshold = DoomscrollLimit.fromStored(doomscrollReelsThreshold.toLong()),
            prayerReminders = PrayerReminderSettings.decode(prayerRemindersConfig),
            mindfulBreakUntilMs = mindfulBreakUntilMs,
            hideAppIcon = hideAppIcon,
            hideAppMode = HideAppMode.fromRaw(hideAppMode, fallbackHidden = hideAppIcon),
            protectionEnabled = protectionEnabled,
            childSetupComplete = childSetupComplete,
            requirePinAfterBoot = requirePinAfterBoot,
            blockPowerMenu = blockPowerMenu,
            antiBypassGuardEnabled = antiBypassGuardEnabled,
            lockUpdatedAt = lockUpdatedAt,
            lockSequence = lockSequence,
            schedules = ScheduleCodec.decode(schedulesJson),
            perAppReelsLimits = IntMapCodec.decode(perAppReelsLimitsJson),
            perAppTimeLimitsMinutes = IntMapCodec.decode(perAppTimeLimitsMinutesJson),
            perAppTempUnlockUntilMs = LongMapCodec.decode(perAppTempUnlockUntilJson),
            studyModeBlockedPackages = decodeSet(studyModeBlockedPackagesCsv),
            cutSocialInternetPackages = decodeSet(cutSocialInternetPackagesCsv),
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
                deviceManufacturer = policy.deviceManufacturer,
                deviceModel = policy.deviceModel,
                productName = policy.productName,
                androidVersion = policy.androidVersion,
                phoneFinish = policy.phoneFinish,
                devicePhotoBase64 = policy.devicePhotoBase64,
                parentNickname = policy.parentNickname,
                parentAvatarBase64 = policy.parentAvatarBase64,
                parentPinHash = policy.parentPinHash,
                reelsLimit = policy.reelsLimit,
                isDeviceLocked = policy.isDeviceLocked,
                studyModeEnabled = policy.studyModeEnabled,
                youtubeStudyModeEnabled = policy.youtubeStudyModeEnabled,
                browserStudyModeEnabled = policy.browserStudyModeEnabled,
                examModeEnabled = policy.examModeEnabled,
                examDateMs = policy.examDateMs,
                cutAllSocialInternet = policy.cutAllSocialInternet,
                blockedPackagesCsv = encodeSet(policy.blockedPackages),
                internetBlockedPackagesCsv = encodeSet(policy.internetBlockedPackages),
                emergencyUnlockedUntilMs = policy.emergencyUnlockedUntilMs,
                dnsFilterEnabled = policy.dnsFilterEnabled,
                blockSocialWeb = policy.blockSocialWeb,
                blockAdultDomains = policy.blockAdultDomains,
                blockedDomainsCsv = encodeSet(policy.blockedDomains),
                doomscrollGuardEnabled = policy.doomscrollGuardEnabled,
                doomscrollReelsThreshold = policy.doomscrollReelsThreshold,
                prayerRemindersConfig = policy.prayerReminders.encode(),
                mindfulBreakUntilMs = policy.mindfulBreakUntilMs,
                hideAppIcon = policy.hideAppIcon,
                hideAppMode = policy.effectiveHideAppMode().name,
                protectionEnabled = policy.protectionEnabled,
                childSetupComplete = policy.childSetupComplete,
                requirePinAfterBoot = policy.requirePinAfterBoot,
                blockPowerMenu = policy.blockPowerMenu,
                antiBypassGuardEnabled = policy.antiBypassGuardEnabled,
                lockUpdatedAt = policy.lockUpdatedAt,
                lockSequence = policy.lockSequence,
                schedulesJson = ScheduleCodec.encode(policy.schedules),
                perAppReelsLimitsJson = IntMapCodec.encode(policy.perAppReelsLimits),
                perAppTimeLimitsMinutesJson = IntMapCodec.encode(policy.perAppTimeLimitsMinutes),
                perAppTempUnlockUntilJson = LongMapCodec.encode(policy.perAppTempUnlockUntilMs),
                studyModeBlockedPackagesCsv = encodeSet(policy.studyModeBlockedPackages),
                cutSocialInternetPackagesCsv = encodeSet(policy.cutSocialInternetPackages),
                updatedAt = policy.updatedAt
            )
        }

        private fun encodeSet(items: Set<String>): String =
            items.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString(",")

        private fun decodeSet(csv: String): Set<String> =
            csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }
}

object ScheduleCodec {
    fun encode(list: List<ScheduleRule>): String {
        val arr = JSONArray()
        for (rule in list) {
            arr.put(
                JSONObject().apply {
                    put("id", rule.id)
                    put("label", rule.label)
                    put("type", rule.type.name)
                    put("startHour", rule.startHour)
                    put("startMinute", rule.startMinute)
                    put("endHour", rule.endHour)
                    put("endMinute", rule.endMinute)
                    put("enabled", rule.enabled)
                }
            )
        }
        return arr.toString()
    }

    fun decode(raw: String): List<ScheduleRule> {
        if (raw.isBlank()) return ScheduleRule.defaults()
        return runCatching {
            val arr = JSONArray(raw)
            val result = ArrayList<ScheduleRule>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val type = runCatching {
                    ScheduleType.valueOf(obj.optString("type", ScheduleType.BEDTIME_LOCK.name))
                }.getOrDefault(ScheduleType.BEDTIME_LOCK)
                result.add(
                    ScheduleRule(
                        id = obj.optString("id", "rule_$i"),
                        label = obj.optString("label", "Schedule"),
                        type = type,
                        startHour = obj.optInt("startHour", 23).coerceIn(0, 23),
                        startMinute = obj.optInt("startMinute", 0).coerceIn(0, 59),
                        endHour = obj.optInt("endHour", 6).coerceIn(0, 23),
                        endMinute = obj.optInt("endMinute", 0).coerceIn(0, 59),
                        enabled = obj.optBoolean("enabled", false)
                    )
                )
            }
            if (result.isEmpty()) ScheduleRule.defaults() else result
        }.getOrDefault(ScheduleRule.defaults())
    }
}

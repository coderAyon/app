package com.example.app.data.local

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.DeviceHardwareCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class AppPreferences(context: Context) {
    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _roleFlow = MutableStateFlow(readRole())
    val roleFlow: StateFlow<AppRole> = _roleFlow.asStateFlow()

    private val _setupCompleteFlow = MutableStateFlow(isChildSetupComplete())
    val setupCompleteFlow: StateFlow<Boolean> = _setupCompleteFlow.asStateFlow()

    fun getRole(): AppRole = _roleFlow.value

    fun setRole(role: AppRole) {
        prefs.edit().putString(KEY_ROLE, role.name).apply()
        _roleFlow.value = role
    }

    private fun readRole(): AppRole {
        val raw = prefs.getString(KEY_ROLE, AppRole.UNASSIGNED.name)
        return runCatching { AppRole.valueOf(raw ?: AppRole.UNASSIGNED.name) }
            .getOrDefault(AppRole.UNASSIGNED)
    }

    fun getParentId(): String = prefs.getString(KEY_PARENT_ID, "") ?: ""

    fun setParentId(parentId: String) {
        prefs.edit().putString(KEY_PARENT_ID, parentId).apply()
    }

    fun getParentEmail(): String = prefs.getString(KEY_PARENT_EMAIL, "") ?: ""

    fun setParentEmail(email: String) {
        prefs.edit().putString(KEY_PARENT_EMAIL, email).apply()
    }

    fun getParentNickname(): String = prefs.getString(KEY_PARENT_NICKNAME, "") ?: ""

    fun setParentNickname(nickname: String) {
        prefs.edit().putString(KEY_PARENT_NICKNAME, nickname.trim()).apply()
    }

    fun getParentAvatarBase64(): String = prefs.getString(KEY_PARENT_AVATAR_BASE64, "") ?: ""

    fun setParentAvatarBase64(base64: String) {
        prefs.edit().putString(KEY_PARENT_AVATAR_BASE64, base64).apply()
    }

    fun getEffectiveParentDisplayName(): String {
        val nick = getParentNickname().trim()
        if (nick.isNotBlank()) return nick
        val emailPrefix = getParentEmail().substringBefore('@').trim()
        return emailPrefix.ifBlank { "Parent" }
    }

    fun getParentPinHash(): String = prefs.getString(KEY_PARENT_PIN_HASH, "") ?: ""

    fun setParentPinHash(hash: String) {
        prefs.edit().putString(KEY_PARENT_PIN_HASH, hash).apply()
    }

    fun getOrCreateChildDeviceId(): String {
        val existing = prefs.getString(KEY_CHILD_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = "child_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        prefs.edit().putString(KEY_CHILD_DEVICE_ID, generated).apply()
        return generated
    }

    data class DeviceHardwareSnapshot(
        val manufacturer: String,
        val model: String,
        val productName: String,
        val androidVersion: String
    )

    fun readDeviceHardwareSnapshot(): DeviceHardwareSnapshot {
        val rawMaker = Build.MANUFACTURER.orEmpty().trim().replaceFirstChar { it.uppercase() }
        val rawBrand = Build.BRAND.orEmpty().trim().replaceFirstChar { it.uppercase() }
        val effectiveMaker = if (rawBrand.isNotBlank() &&
            !rawBrand.equals(rawMaker, ignoreCase = true) &&
            !rawBrand.equals("Android", ignoreCase = true) &&
            !rawBrand.equals("google", ignoreCase = true)
        ) {
            rawBrand
        } else {
            rawMaker
        }
        val model = Build.MODEL.orEmpty().trim()
        val release = Build.VERSION.RELEASE.orEmpty().trim()
        val product = DeviceHardwareCatalog.resolveProductName(
            manufacturer = rawMaker,
            model = model,
            brand = rawBrand
        )
        return DeviceHardwareSnapshot(
            manufacturer = effectiveMaker,
            model = model,
            productName = product,
            androidVersion = release
        )
    }

    fun getDefaultDeviceName(): String {
        val systemDeviceName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            runCatching {
                Settings.Global.getString(appContext.contentResolver, Settings.Global.DEVICE_NAME)
            }.getOrNull()?.trim().orEmpty()
        } else {
            ""
        }
        if (systemDeviceName.isNotBlank() && !systemDeviceName.equals(Build.MODEL, ignoreCase = true)) {
            return systemDeviceName
        }
        val hw = readDeviceHardwareSnapshot()
        if (hw.productName.isNotBlank() && hw.productName != "Android Smartphone") {
            return hw.productName
        }
        return listOf(hw.manufacturer, hw.model)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "Child Android Device" }
    }

    fun getChildDeviceName(): String =
        prefs.getString(KEY_CHILD_DEVICE_NAME, null) ?: getDefaultDeviceName()

    fun setChildDeviceName(name: String) {
        prefs.edit().putString(KEY_CHILD_DEVICE_NAME, name).apply()
    }

    fun isChildPaired(): Boolean = getParentId().isNotBlank() && prefs.getBoolean(KEY_CHILD_PAIRED, false)

    fun setChildPaired(paired: Boolean) {
        prefs.edit().putBoolean(KEY_CHILD_PAIRED, paired).apply()
    }

    fun isChildSetupComplete(): Boolean = prefs.getBoolean(KEY_CHILD_SETUP_COMPLETE, false)

    fun setChildSetupComplete(complete: Boolean) {
        prefs.edit().putBoolean(KEY_CHILD_SETUP_COMPLETE, complete).apply()
        _setupCompleteFlow.value = complete
    }

    fun getSelectedChildId(): String = prefs.getString(KEY_SELECTED_CHILD_ID, "") ?: ""

    fun setSelectedChildId(childId: String) {
        prefs.edit().putString(KEY_SELECTED_CHILD_ID, childId).apply()
    }

    fun grantTamperBypass(durationMs: Long = 120_000L) {
        val until = System.currentTimeMillis() + durationMs
        prefs.edit().putLong(KEY_TAMPER_BYPASS_UNTIL, until).apply()
    }

    fun clearTamperBypass() {
        prefs.edit().putLong(KEY_TAMPER_BYPASS_UNTIL, 0L).apply()
    }

    fun isTamperBypassActive(nowMs: Long = System.currentTimeMillis()): Boolean {
        return nowMs < prefs.getLong(KEY_TAMPER_BYPASS_UNTIL, 0L)
    }

    fun clearChildBinding() {
        prefs.edit()
            .remove(KEY_PARENT_ID)
            .remove(KEY_PARENT_PIN_HASH)
            .putBoolean(KEY_CHILD_PAIRED, false)
            .putBoolean(KEY_CHILD_SETUP_COMPLETE, false)
            .putLong(KEY_TAMPER_BYPASS_UNTIL, 0L)
            .putString(KEY_ROLE, AppRole.UNASSIGNED.name)
            .apply()
        _setupCompleteFlow.value = false
        _roleFlow.value = AppRole.UNASSIGNED
    }

    fun clearParentSession() {
        prefs.edit()
            .remove(KEY_PARENT_ID)
            .remove(KEY_PARENT_EMAIL)
            .remove(KEY_PARENT_NICKNAME)
            .remove(KEY_PARENT_AVATAR_BASE64)
            .remove(KEY_PARENT_PIN_HASH)
            .remove(KEY_SELECTED_CHILD_ID)
            .putString(KEY_ROLE, AppRole.UNASSIGNED.name)
            .apply()
        _roleFlow.value = AppRole.UNASSIGNED
    }

    companion object {
        private const val PREFS_NAME = "shieldguard_prefs"
        private const val KEY_ROLE = "app_role"
        private const val KEY_PARENT_ID = "parent_id"
        private const val KEY_PARENT_EMAIL = "parent_email"
        private const val KEY_PARENT_NICKNAME = "parent_nickname"
        private const val KEY_PARENT_AVATAR_BASE64 = "parent_avatar_base64"
        private const val KEY_PARENT_PIN_HASH = "parent_pin_hash"
        private const val KEY_CHILD_DEVICE_ID = "child_device_id"
        private const val KEY_CHILD_DEVICE_NAME = "child_device_name"
        private const val KEY_CHILD_PAIRED = "child_paired"
        private const val KEY_CHILD_SETUP_COMPLETE = "child_setup_complete"
        private const val KEY_SELECTED_CHILD_ID = "selected_child_id"
        private const val KEY_TAMPER_BYPASS_UNTIL = "tamper_bypass_until_ms"

        fun todayDateKey(nowMs: Long = System.currentTimeMillis()): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        }
    }
}

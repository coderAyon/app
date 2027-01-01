package com.example.app.data.local

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import com.example.app.domain.model.AppPinUnlocks
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.DoomscrollLimit
import com.example.app.domain.model.PrayerReminderSettings
import com.example.app.domain.model.ChildPresence
import com.example.app.domain.model.DeviceHardwareCatalog
import com.example.app.domain.model.HideAppMode
import com.example.app.domain.model.IntMapCodec
import com.example.app.domain.model.PinLockoutPolicy
import com.example.app.domain.model.PinLockoutState
import com.example.app.domain.model.SavedParentAccount
import com.example.app.domain.model.SavedParentAccountCodec
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.domain.model.SocialAppCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class AppPreferences(context: Context) {
    private val appContext: Context = context.applicationContext
    private val rolePrefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val personalPrefs = appContext.getSharedPreferences("shieldguard_personal", Context.MODE_PRIVATE)
    private val prefs: SharedPreferences
        get() = if (readRole() == AppRole.PERSONAL) personalPrefs else rolePrefs

    private fun alertPrefsFor(parentId: String): SharedPreferences =
        if (parentId == "personal") personalPrefs else rolePrefs

    private val _roleFlow = MutableStateFlow(readRole())
    val roleFlow: StateFlow<AppRole> = _roleFlow.asStateFlow()

    private val _personalUsageCounterEnabled = MutableStateFlow(personalPrefs.getBoolean("floating_usage_counter", true))
    val personalUsageCounterEnabled: StateFlow<Boolean> = _personalUsageCounterEnabled.asStateFlow()

    fun setPersonalUsageCounterEnabled(enabled: Boolean) {
        personalPrefs.edit().putBoolean("floating_usage_counter", enabled).apply()
        _personalUsageCounterEnabled.value = enabled
    }

    private val _personalUsageCounterOpacity = MutableStateFlow(
        personalPrefs.getInt("floating_usage_counter_opacity", 100).coerceIn(35, 100)
    )
    val personalUsageCounterOpacity = _personalUsageCounterOpacity.asStateFlow()

    fun setPersonalUsageCounterOpacity(percent: Int) {
        val opacity = percent.coerceIn(35, 100)
        personalPrefs.edit().putInt("floating_usage_counter_opacity", opacity).apply()
        _personalUsageCounterOpacity.value = opacity
    }

    fun getPersonalUsageCounterPosition(): Pair<Int, Int> =
        personalPrefs.getInt("floating_usage_counter_right", 12) to
            personalPrefs.getInt("floating_usage_counter_top", 54)

    fun setPersonalUsageCounterPosition(rightDp: Int, topDp: Int) {
        personalPrefs.edit()
            .putInt("floating_usage_counter_right", rightDp)
            .putInt("floating_usage_counter_top", topDp)
            .apply()
    }

    private val _setupCompleteFlow = MutableStateFlow(isChildSetupComplete())
    val setupCompleteFlow: StateFlow<Boolean> = _setupCompleteFlow.asStateFlow()

    private val _childPairedFlow = MutableStateFlow(readChildPaired())
    val childPairedFlow: StateFlow<Boolean> = _childPairedFlow.asStateFlow()

    private val _childHideAppModeFlow = MutableStateFlow(getChildHideAppMode())
    val childHideAppModeFlow: StateFlow<HideAppMode> = _childHideAppModeFlow.asStateFlow()

    private val _savedParentAccountsFlow = MutableStateFlow(readSavedParentAccounts())
    val savedParentAccountsFlow: StateFlow<List<SavedParentAccount>> = _savedParentAccountsFlow.asStateFlow()

    private val _parentActivityVersionFlow = MutableStateFlow(0L)
    private val _dismissedAlertsVersionFlow = MutableStateFlow(0L)

    fun getRole(): AppRole = readRole()

    fun isPersonalUse(): Boolean = getRole() == AppRole.PERSONAL

    /** The id this phone had while it was last linked. Its parent can ask to link it again. */
    fun getLastLinkedDeviceId(): String = rolePrefs.getString(KEY_LAST_LINKED_DEVICE_ID, "").orEmpty()

    fun clearLastLinkedDeviceId() {
        rolePrefs.edit().remove(KEY_LAST_LINKED_DEVICE_ID).apply()
    }

    /** When the PIN last allowed an uninstall. */
    fun getRemovalAllowedAtMs(): Long = rolePrefs.getLong(KEY_REMOVAL_ALLOWED_AT, 0L)

    fun setRemovalAllowedAtMs(atMs: Long) {
        rolePrefs.edit().putLong(KEY_REMOVAL_ALLOWED_AT, atMs).commit()
    }

    data class ParkedInvite(val url: String, val relink: Boolean, val untilMs: Long)

    /** An invite put aside with "Not now". */
    fun getParkedInvite(): ParkedInvite? {
        val url = rolePrefs.getString(KEY_PARKED_INVITE_URL, "").orEmpty()
        if (url.isBlank()) return null
        return ParkedInvite(
            url,
            rolePrefs.getBoolean(KEY_PARKED_INVITE_RELINK, false),
            rolePrefs.getLong(KEY_PARKED_INVITE_UNTIL, 0L)
        )
    }

    fun setParkedInvite(invite: ParkedInvite?) {
        val editor = rolePrefs.edit()
        if (invite == null) {
            editor.remove(KEY_PARKED_INVITE_URL).remove(KEY_PARKED_INVITE_RELINK).remove(KEY_PARKED_INVITE_UNTIL)
        } else {
            editor.putString(KEY_PARKED_INVITE_URL, invite.url)
                .putBoolean(KEY_PARKED_INVITE_RELINK, invite.relink)
                .putLong(KEY_PARKED_INVITE_UNTIL, invite.untilMs)
        }
        editor.apply()
    }

    /** The last invite that was answered with "Not now", so it does not ask again by itself. */
    fun getDeclinedInviteUrl(): String = rolePrefs.getString(KEY_DECLINED_INVITE_URL, "").orEmpty()

    fun setDeclinedInviteUrl(url: String) {
        rolePrefs.edit().putString(KEY_DECLINED_INVITE_URL, url).apply()
    }

    fun isLocalProtectionDevice(): Boolean =
        isPersonalUse() || (getRole() == AppRole.CHILD && isChildPaired())

    fun getPersonalPinHash(): String = personalPrefs.getString("pin_hash", "").orEmpty()

    fun setPersonalPinHash(hash: String) {
        personalPrefs.edit().putString("pin_hash", hash).apply()
    }

    fun setRole(role: AppRole) {
        rolePrefs.edit().putString(KEY_ROLE, role.name).apply()
        _setupCompleteFlow.value = isChildSetupComplete()
        _childPairedFlow.value = readChildPaired()
        _childHideAppModeFlow.value = getChildHideAppMode()
        _roleFlow.value = role
    }

    private fun readRole(): AppRole {
        val raw = rolePrefs.getString(KEY_ROLE, AppRole.UNASSIGNED.name)
        return runCatching { AppRole.valueOf(raw ?: AppRole.UNASSIGNED.name) }
            .getOrDefault(AppRole.UNASSIGNED)
    }

    fun getParentId(): String = rolePrefs.getString(KEY_PARENT_ID, "") ?: ""

    fun setParentId(parentId: String) {
        rolePrefs.edit().putString(KEY_PARENT_ID, parentId).apply()
        _childPairedFlow.value = readChildPaired()
    }

    fun getParentEmail(): String = rolePrefs.getString(KEY_PARENT_EMAIL, "") ?: ""

    fun setParentEmail(email: String) {
        rolePrefs.edit().putString(KEY_PARENT_EMAIL, email).apply()
    }

    fun getParentNickname(): String = rolePrefs.getString(KEY_PARENT_NICKNAME, "") ?: ""

    fun setParentNickname(nickname: String) {
        rolePrefs.edit().putString(KEY_PARENT_NICKNAME, nickname.trim()).apply()
    }

    fun getParentAvatarBase64(): String = rolePrefs.getString(KEY_PARENT_AVATAR_BASE64, "") ?: ""

    fun setParentAvatarBase64(base64: String) {
        rolePrefs.edit().putString(KEY_PARENT_AVATAR_BASE64, base64).apply()
    }

    fun getEffectiveParentDisplayName(): String {
        val nick = getParentNickname().trim()
        if (nick.isNotBlank()) return nick
        val emailPrefix = getParentEmail().substringBefore('@').trim()
        return emailPrefix.ifBlank { "Parent" }
    }

    fun getParentPinHash(): String = rolePrefs.getString(KEY_PARENT_PIN_HASH, "") ?: ""

    fun setParentPinHash(hash: String) {
        rolePrefs.edit().putString(KEY_PARENT_PIN_HASH, hash).apply()
    }

    private fun readSavedParentAccounts(): List<SavedParentAccount> =
        SavedParentAccountCodec.decode(rolePrefs.getString(KEY_SAVED_PARENT_ACCOUNTS, "").orEmpty())

    fun getSavedParentAccounts(): List<SavedParentAccount> = synchronized(PREFS_LOCK) {
        readSavedParentAccounts()
    }

    fun saveParentAccountFromSession(
        uid: String,
        email: String,
        nickname: String,
        avatarBase64: String,
        encryptedPassword: String = "",
        lastUsedAt: Long = System.currentTimeMillis()
    ) = synchronized(PREFS_LOCK) {
        val updated = SavedParentAccountCodec.upsertFromSession(
            existing = readSavedParentAccounts(),
            uid = uid,
            email = email,
            nickname = nickname,
            avatarBase64 = avatarBase64,
            encryptedPassword = encryptedPassword,
            lastUsedAt = lastUsedAt
        )
        rolePrefs.edit()
            .putString(KEY_SAVED_PARENT_ACCOUNTS, SavedParentAccountCodec.encode(updated))
            .apply()
        _savedParentAccountsFlow.value = updated
    }

    fun updateSavedParentAccountProfile(
        uid: String,
        email: String,
        nickname: String,
        avatarBase64: String
    ) = synchronized(PREFS_LOCK) {
        val updated = SavedParentAccountCodec.updateProfile(
            existing = readSavedParentAccounts(),
            uid = uid,
            email = email,
            nickname = nickname,
            avatarBase64 = avatarBase64
        )
        rolePrefs.edit()
            .putString(KEY_SAVED_PARENT_ACCOUNTS, SavedParentAccountCodec.encode(updated))
            .apply()
        _savedParentAccountsFlow.value = updated
    }

    fun clearSavedParentAccountCredential(uidOrEmail: String) = synchronized(PREFS_LOCK) {
        val needle = uidOrEmail.trim()
        if (needle.isBlank()) return
        val updated = readSavedParentAccounts().map { acc ->
            if (acc.uid == needle || acc.email.equals(needle, ignoreCase = true)) {
                acc.copy(encryptedPassword = "")
            } else {
                acc
            }
        }
        rolePrefs.edit()
            .putString(KEY_SAVED_PARENT_ACCOUNTS, SavedParentAccountCodec.encode(updated))
            .apply()
        _savedParentAccountsFlow.value = updated
    }

    fun removeSavedParentAccount(uidOrEmail: String) = synchronized(PREFS_LOCK) {
        val updated = SavedParentAccountCodec.removeAccount(
            existing = readSavedParentAccounts(),
            uidOrEmail = uidOrEmail
        )
        rolePrefs.edit()
            .putString(KEY_SAVED_PARENT_ACCOUNTS, SavedParentAccountCodec.encode(updated))
            .apply()
        _savedParentAccountsFlow.value = updated
    }

    fun resolveEffectiveParentAuthPair(): Pair<String, String> {
        if (isPersonalUse()) return getOrCreateChildDeviceId() to getPersonalPinHash()
        if (getRole() == AppRole.CHILD) {
            val childParentId = getChildParentId()
            val childPinHash = getChildParentPinHash()
            if (childParentId.isNotBlank() && childPinHash.isNotBlank()) {
                return childParentId to childPinHash
            }
        }
        val parentId = getParentId()
        val parentPinHash = getParentPinHash()
        if (parentId.isNotBlank() && parentPinHash.isNotBlank()) {
            return parentId to parentPinHash
        }
        return getChildParentId() to getChildParentPinHash()
    }

    fun isTamperGuardSetupActive(): Boolean {
        when (getRole()) {
            AppRole.PERSONAL -> return isChildSetupComplete()
            AppRole.CHILD -> return isChildPaired() && isChildSetupComplete()
            else -> Unit
        }
        val (pid, phash) = resolveEffectiveParentAuthPair()
        return pid.isNotBlank() && phash.isNotBlank()
    }

    fun getOrCreateChildDeviceId(): String = synchronized(PREFS_LOCK) {
        val existing = prefs.getString(KEY_CHILD_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = "child_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        prefs.edit().putString(KEY_CHILD_DEVICE_ID, generated).commit()
        return generated
    }

    /** The same after the app was removed and installed again. Not the id Android gives, only its hash. */
    fun phoneId(): String {
        val androidId = runCatching {
            android.provider.Settings.Secure.getString(appContext.contentResolver, android.provider.Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        if (androidId.isBlank()) return ""
        return java.security.MessageDigest.getInstance("SHA-256").digest("shieldguard:$androidId".toByteArray())
            .joinToString("") { "%02x".format(it) }.take(32)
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

    fun getChildParentId(): String {
        val dedicated = prefs.getString(KEY_CHILD_PARENT_ID, "") ?: ""
        if (dedicated.isNotBlank()) return dedicated
        return if (prefs.getBoolean(KEY_CHILD_PAIRED, false)) {
            prefs.getString(KEY_PARENT_ID, "") ?: ""
        } else {
            ""
        }
    }

    fun setChildParentId(parentId: String) {
        prefs.edit().putString(KEY_CHILD_PARENT_ID, parentId).apply()
        _childPairedFlow.value = readChildPaired()
    }

    fun getChildParentPinHash(): String {
        val dedicated = prefs.getString(KEY_CHILD_PARENT_PIN_HASH, "") ?: ""
        if (dedicated.isNotBlank()) return dedicated
        return if (prefs.getBoolean(KEY_CHILD_PAIRED, false)) {
            prefs.getString(KEY_PARENT_PIN_HASH, "") ?: ""
        } else {
            ""
        }
    }

    fun setChildParentPinHash(hash: String) {
        prefs.edit().putString(KEY_CHILD_PARENT_PIN_HASH, hash).apply()
    }

    fun markLocalEmergencyUnlock(untilMs: Long, setAtMs: Long = System.currentTimeMillis()) = synchronized(PREFS_LOCK) {
        prefs.edit()
            .putLong(KEY_LOCAL_EMERGENCY_UNLOCK_UNTIL, untilMs)
            .putLong(KEY_LOCAL_EMERGENCY_UNLOCK_SET_AT, setAtMs)
            .apply()
    }

    fun clearLocalEmergencyUnlock() = synchronized(PREFS_LOCK) {
        prefs.edit()
            .putLong(KEY_LOCAL_EMERGENCY_UNLOCK_UNTIL, 0L)
            .putLong(KEY_LOCAL_EMERGENCY_UNLOCK_SET_AT, 0L)
            .apply()
    }

    fun isLocalEmergencyUnlockActive(
        policyLocked: Boolean,
        policyLockUpdatedAt: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean = synchronized(PREFS_LOCK) {
        val untilMs = prefs.getLong(KEY_LOCAL_EMERGENCY_UNLOCK_UNTIL, 0L)
        if (untilMs <= nowMs) return false
        val setAtMs = prefs.getLong(KEY_LOCAL_EMERGENCY_UNLOCK_SET_AT, 0L)
        if (policyLocked && setAtMs > 0L && policyLockUpdatedAt > setAtMs + 2_000L) {
            return false
        }
        return true
    }

    fun resolveAnchoredTempUnlockUntilMs(
        childId: String,
        canonicalPkg: String,
        grantToken: String,
        fallbackUntilMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Long = synchronized(PREFS_LOCK) {
        if (childId.isBlank() || canonicalPkg.isBlank() || grantToken.isBlank()) return fallbackUntilMs
        val durationMs = grantToken.substringAfterLast(':', "").toLongOrNull() ?: return fallbackUntilMs
        if (durationMs <= 0L) return fallbackUntilMs
        val prefKey = "$KEY_ANCHORED_TEMP_UNLOCK_PREFIX${childId}_$canonicalPkg"
        val stored = prefs.getString(prefKey, "").orEmpty()
        val storedToken = stored.substringBefore('|', "")
        val storedUntil = stored.substringAfter('|', "").toLongOrNull() ?: 0L
        if (storedToken == grantToken && storedUntil > 0L) {
            return storedUntil
        }
        val anchoredUntil = nowMs + durationMs.coerceIn(60_000L, 24 * 60 * 60_000L)
        prefs.edit().putString(prefKey, "$grantToken|$anchoredUntil").apply()
        return anchoredUntil
    }

    fun addPendingRemoteUnlink(childId: String) = synchronized(PREFS_LOCK) {
        if (childId.isBlank()) return
        val existing = getPendingRemoteUnlinks().toMutableSet()
        existing.add(childId)
        val arr = JSONArray()
        existing.forEach { arr.put(it) }
        prefs.edit().putString(KEY_PENDING_REMOTE_UNLINKS, arr.toString()).apply()
    }

    fun getPendingRemoteUnlinks(): Set<String> = synchronized(PREFS_LOCK) {
        val raw = prefs.getString(KEY_PENDING_REMOTE_UNLINKS, null) ?: return emptySet()
        runCatching {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrDefault(emptySet())
    }

    fun removePendingRemoteUnlink(childId: String) = synchronized(PREFS_LOCK) {
        if (childId.isBlank()) return
        val existing = getPendingRemoteUnlinks().toMutableSet()
        if (!existing.remove(childId)) return
        val arr = JSONArray()
        existing.forEach { arr.put(it) }
        prefs.edit().putString(KEY_PENDING_REMOTE_UNLINKS, arr.toString()).apply()
    }

    private fun readChildPaired(): Boolean =
        getChildParentId().isNotBlank() && prefs.getBoolean(KEY_CHILD_PAIRED, false)

    fun isChildPaired(): Boolean = readChildPaired()

    fun setChildPaired(paired: Boolean) {
        prefs.edit().putBoolean(KEY_CHILD_PAIRED, paired).apply()
        if (paired) clearLastLinkedDeviceId()
        _childPairedFlow.value = readChildPaired()
    }

    fun isChildSetupComplete(): Boolean = prefs.getBoolean(KEY_CHILD_SETUP_COMPLETE, false) &&
        (!isPersonalUse() || getPersonalPinHash().isNotEmpty())

    fun setChildSetupComplete(complete: Boolean) {
        if (complete) {
            prefs.edit()
                .putBoolean(KEY_CHILD_SETUP_COMPLETE, true)
                .putBoolean(KEY_CHILD_SETUP_COMPLETED_ONCE, true)
                .apply()
        } else {
            prefs.edit().putBoolean(KEY_CHILD_SETUP_COMPLETE, false).apply()
        }
        _setupCompleteFlow.value = complete
    }

    /**
     * Persists across unlinks and mode switches so a device whose OS permissions were already
     * configured does not get pushed back into a full onboarding flow on re-link or role switch.
     */
    fun hasCompletedChildSetupOnce(): Boolean =
        rolePrefs.getBoolean(KEY_CHILD_SETUP_COMPLETED_ONCE, false) ||
            rolePrefs.getBoolean(KEY_CHILD_SETUP_COMPLETE, false) ||
            personalPrefs.getBoolean(KEY_CHILD_SETUP_COMPLETED_ONCE, false) ||
            personalPrefs.getBoolean(KEY_CHILD_SETUP_COMPLETE, false)

    fun markChildSetupCompletedOnce() {
        prefs.edit().putBoolean(KEY_CHILD_SETUP_COMPLETED_ONCE, true).apply()
        rolePrefs.edit().putBoolean(KEY_CHILD_SETUP_COMPLETED_ONCE, true).apply()
    }

    fun getChildUsageSessionStartMs(): Long = prefs.getLong(KEY_CHILD_USAGE_SESSION_START_MS, 0L)

    fun setChildUsageSessionStartMs(timestampMs: Long) {
        prefs.edit().putLong(KEY_CHILD_USAGE_SESSION_START_MS, timestampMs.coerceAtLeast(0L)).apply()
        clearDualAppUsage()
    }

    fun isPendingActivationSync(): Boolean = prefs.getBoolean(KEY_PENDING_ACTIVATION_SYNC, false)

    fun setPendingActivationSync(pending: Boolean) {
        prefs.edit().putBoolean(KEY_PENDING_ACTIVATION_SYNC, pending).apply()
    }

    fun getChildNetworkBaseline(dateKey: String): Map<String, Pair<Long, Long>> {
        val raw = prefs.getString(KEY_CHILD_NETWORK_BASELINE_JSON, null) ?: return emptyMap()
        return runCatching {
            val root = org.json.JSONObject(raw)
            if (root.optString("date") != dateKey) return emptyMap()
            val apps = root.optJSONObject("apps") ?: return emptyMap()
            buildMap {
                val keys = apps.keys()
                while (keys.hasNext()) {
                    val pkg = keys.next()
                    val parts = apps.optString(pkg, "").split(':')
                    if (parts.size == 2) {
                        val w = parts[0].toLongOrNull() ?: 0L
                        val m = parts[1].toLongOrNull() ?: 0L
                        put(pkg, w to m)
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun setChildNetworkBaseline(dateKey: String, baseline: Map<String, Pair<Long, Long>>) {
        val apps = org.json.JSONObject()
        baseline.forEach { (pkg, pair) ->
            apps.put(pkg, "${pair.first}:${pair.second}")
        }
        val root = org.json.JSONObject().apply {
            put("date", dateKey)
            put("apps", apps)
        }
        prefs.edit().putString(KEY_CHILD_NETWORK_BASELINE_JSON, root.toString()).apply()
    }

    fun getCustomReelsDraftLimits(childDeviceId: String): Map<String, Int> {
        if (childDeviceId.isBlank()) return emptyMap()
        val raw = prefs.getString("$KEY_CUSTOM_REELS_DRAFTS_PREFIX$childDeviceId", null) ?: return emptyMap()
        return runCatching {
            val obj = org.json.JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val pkg = keys.next()
                    val limit = obj.optInt(pkg, 0)
                    if (limit in 1..500) put(pkg, limit)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun setCustomReelsDraftLimit(childDeviceId: String, packageName: String, limit: Int?) {
        if (childDeviceId.isBlank() || packageName.isBlank()) return
        val existing = getCustomReelsDraftLimits(childDeviceId).toMutableMap()
        if (limit == null || limit <= 0) {
            existing.remove(packageName)
        } else {
            existing[packageName] = limit.coerceIn(1, 500)
        }
        val obj = org.json.JSONObject()
        existing.forEach { (pkg, cap) -> obj.put(pkg, cap) }
        prefs.edit().putString("$KEY_CUSTOM_REELS_DRAFTS_PREFIX$childDeviceId", obj.toString()).apply()
    }

    fun getSelectedChildId(): String = rolePrefs.getString(KEY_SELECTED_CHILD_ID, "") ?: ""

    fun setSelectedChildId(childId: String) {
        rolePrefs.edit().putString(KEY_SELECTED_CHILD_ID, childId).apply()
    }

    private fun readSystemBootCount(): Int {
        return runCatching {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, -1)
        }.getOrDefault(-1)
    }

    fun grantTamperBypass(durationMs: Long = 120_000L) {
        val safeDuration = durationMs.coerceIn(0L, MAX_BYPASS_DURATION_MS)
        val untilElapsed = SystemClock.elapsedRealtime() + safeDuration
        prefs.edit()
            .putLong(KEY_TAMPER_BYPASS_UNTIL, untilElapsed)
            .putInt(KEY_TAMPER_BYPASS_BOOT_COUNT, readSystemBootCount())
            .putLong(KEY_TAMPER_BYPASS_DURATION_CAP, safeDuration)
            .apply()
    }

    fun clearTamperBypass() {
        prefs.edit()
            .putLong(KEY_TAMPER_BYPASS_UNTIL, 0L)
            .remove(KEY_TAMPER_BYPASS_BOOT_COUNT)
            .remove(KEY_TAMPER_BYPASS_DURATION_CAP)
            .apply()
    }

    fun isTamperBypassActive(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Boolean {
        val until = prefs.getLong(KEY_TAMPER_BYPASS_UNTIL, 0L)
        if (until <= 0L) return false
        val storedBoot = prefs.getInt(KEY_TAMPER_BYPASS_BOOT_COUNT, -1)
        if (storedBoot > 0) {
            val currentBoot = readSystemBootCount()
            if (currentBoot > 0 && currentBoot != storedBoot) return false
        }
        val cap = prefs.getLong(KEY_TAMPER_BYPASS_DURATION_CAP, MAX_BYPASS_DURATION_MS)
            .coerceIn(0L, MAX_BYPASS_DURATION_MS)
        val remaining = until - nowElapsedMs
        return remaining in 1L..cap
    }

    /** Lets one app past its limit or block for a short while, after its popup was unlocked with the PIN. */
    fun grantContentOverrideBypass(packageName: String, durationMs: Long = 300_000L) = synchronized(PREFS_LOCK) {
        val now = SystemClock.elapsedRealtime()
        val until = now + durationMs.coerceIn(0L, MAX_BYPASS_DURATION_MS)
        prefs.edit()
            .putString(KEY_CONTENT_OVERRIDE_APPS, AppPinUnlocks.add(contentOverrideApps(), packageName, until, now))
            .putInt(KEY_CONTENT_OVERRIDE_BOOT_COUNT, readSystemBootCount())
            .apply()
    }

    fun endContentOverrideForNewLocks(lockedBefore: Set<String>, lockedNow: Set<String>) = synchronized(PREFS_LOCK) {
        val stored = contentOverrideApps()
        val kept = AppPinUnlocks.removeNewlyLocked(stored, lockedBefore, lockedNow)
        if (kept != stored) prefs.edit().putString(KEY_CONTENT_OVERRIDE_APPS, kept).apply()
    }

    fun clearContentOverrideBypass() {
        prefs.edit()
            .remove(KEY_CONTENT_OVERRIDE_APPS)
            .remove(KEY_CONTENT_OVERRIDE_BOOT_COUNT)
            .apply()
    }

    fun isContentOverrideActive(packageName: String, nowElapsedMs: Long = SystemClock.elapsedRealtime()): Boolean =
        AppPinUnlocks.isUnlocked(contentOverrideApps(), packageName, nowElapsedMs, MAX_BYPASS_DURATION_MS)

    private fun contentOverrideApps(): String {
        val stored = prefs.getString(KEY_CONTENT_OVERRIDE_APPS, null).orEmpty()
        if (stored.isBlank()) return ""
        val storedBoot = prefs.getInt(KEY_CONTENT_OVERRIDE_BOOT_COUNT, -1)
        val currentBoot = if (storedBoot > 0) readSystemBootCount() else 0
        return if (currentBoot > 0 && currentBoot != storedBoot) "" else stored
    }

    fun isRequirePinAfterBootEnabled(): Boolean =
        prefs.getBoolean(KEY_REQUIRE_PIN_AFTER_BOOT, true)

    fun isBlockPowerMenuEnabled(): Boolean =
        prefs.getBoolean(KEY_BLOCK_POWER_MENU, true)

    fun isAntiBypassGuardEnabled(): Boolean =
        prefs.getBoolean(KEY_ANTI_BYPASS_GUARD_ENABLED, true)

    fun setAntiBypassGuardEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ANTI_BYPASS_GUARD_ENABLED, enabled).apply()
    }

    fun setBootSecuritySettings(requirePinAfterBoot: Boolean, blockPowerMenu: Boolean) {
        prefs.edit()
            .putBoolean(KEY_REQUIRE_PIN_AFTER_BOOT, requirePinAfterBoot)
            .putBoolean(KEY_BLOCK_POWER_MENU, blockPowerMenu)
            .apply()
    }

    fun isPendingBootPinVerification(): Boolean =
        prefs.getBoolean(KEY_PENDING_BOOT_PIN, false)

    fun getChildHideAppMode(): HideAppMode {
        val raw = prefs.getString(KEY_CHILD_HIDE_APP_MODE, HideAppMode.VISIBLE.name)
        return HideAppMode.fromRaw(raw, fallbackHidden = false)
    }

    fun setChildHideAppMode(mode: HideAppMode) {
        prefs.edit().putString(KEY_CHILD_HIDE_APP_MODE, mode.name).apply()
        _childHideAppModeFlow.value = mode
    }

    fun getChildDisplayParentNickname(): String =
        prefs.getString(KEY_CHILD_PARENT_NICKNAME, "") ?: ""

    fun getChildDisplayParentAvatar(): String =
        prefs.getString(KEY_CHILD_PARENT_AVATAR, "") ?: ""

    fun setChildParentProfile(nickname: String, avatarBase64: String) {
        prefs.edit()
            .putString(KEY_CHILD_PARENT_NICKNAME, nickname.trim())
            .putString(KEY_CHILD_PARENT_AVATAR, avatarBase64)
            .apply()
    }

    fun isProtectionEnabled(): Boolean =
        prefs.getBoolean(KEY_PROTECTION_ENABLED, true)

    fun setProtectionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PROTECTION_ENABLED, enabled).apply()
    }

    fun getLastVerifiedBootCount(): Int =
        prefs.getInt(KEY_LAST_VERIFIED_BOOT_COUNT, -1)

    fun getLastTriggeredBootCount(): Int =
        prefs.getInt(KEY_LAST_TRIGGERED_BOOT_COUNT, -1)

    fun getLastVerifiedElapsedMs(): Long =
        prefs.getLong(KEY_LAST_VERIFIED_ELAPSED_MS, -1L)

    fun markBootPinPending(currentBootCount: Int) {
        prefs.edit()
            .putBoolean(KEY_PENDING_BOOT_PIN, true)
            .putInt(KEY_LAST_TRIGGERED_BOOT_COUNT, currentBootCount)
            .apply()
    }

    fun markBootPinVerified(currentBootCount: Int, elapsedRealtimeMs: Long = SystemClock.elapsedRealtime()) {
        val editor = prefs.edit()
            .putBoolean(KEY_PENDING_BOOT_PIN, false)
            .putLong(KEY_LAST_VERIFIED_ELAPSED_MS, elapsedRealtimeMs)
        if (currentBootCount > 0) {
            editor.putInt(KEY_LAST_VERIFIED_BOOT_COUNT, currentBootCount)
            editor.putInt(KEY_LAST_TRIGGERED_BOOT_COUNT, currentBootCount)
        }
        editor.apply()
    }

    fun ensureBaselineBootCount(currentBootCount: Int, elapsedRealtimeMs: Long = SystemClock.elapsedRealtime()) {
        val editor = prefs.edit()
        var dirty = false
        if (currentBootCount > 0 && getLastVerifiedBootCount() <= 0 && !isPendingBootPinVerification()) {
            editor.putInt(KEY_LAST_VERIFIED_BOOT_COUNT, currentBootCount)
            editor.putInt(KEY_LAST_TRIGGERED_BOOT_COUNT, currentBootCount)
            dirty = true
        }
        if (getLastVerifiedElapsedMs() <= 0L && !isPendingBootPinVerification()) {
            editor.putLong(KEY_LAST_VERIFIED_ELAPSED_MS, elapsedRealtimeMs)
            dirty = true
        }
        if (dirty) editor.apply()
    }

    fun clearBootPinLock(currentBootCount: Int = -1) {
        markBootPinVerified(currentBootCount)
    }

    fun clearChildBinding() = synchronized(PREFS_LOCK) {
        val currentRole = readRole()
        val linkedId = prefs.getString(KEY_CHILD_DEVICE_ID, null).orEmpty()
        if (linkedId.isNotBlank() && readChildPaired()) {
            rolePrefs.edit().putString(KEY_LAST_LINKED_DEVICE_ID, linkedId).commit()
        }
        val editor = rolePrefs.edit()
            .remove(KEY_CHILD_PARENT_ID)
            .remove(KEY_CHILD_PARENT_PIN_HASH)
            .remove(KEY_CHILD_DEVICE_ID)
            .remove(KEY_CHILD_DEVICE_NAME)
            .putLong(KEY_LOCAL_EMERGENCY_UNLOCK_UNTIL, 0L)
            .putLong(KEY_LOCAL_EMERGENCY_UNLOCK_SET_AT, 0L)
            .putBoolean(KEY_CHILD_PAIRED, false)
            .putBoolean(KEY_CHILD_SETUP_COMPLETE, false)
            .putBoolean(KEY_PENDING_ACTIVATION_SYNC, false)
            .putLong(KEY_CHILD_USAGE_SESSION_START_MS, 0L)
            .remove(KEY_CHILD_NETWORK_BASELINE_JSON)
            .putLong(KEY_TAMPER_BYPASS_UNTIL, 0L)
            .remove(KEY_TAMPER_BYPASS_BOOT_COUNT)
            .remove(KEY_TAMPER_BYPASS_DURATION_CAP)
            .remove(KEY_CONTENT_OVERRIDE_APPS)
            .remove(KEY_CONTENT_OVERRIDE_BOOT_COUNT)
            .putBoolean(KEY_PENDING_BOOT_PIN, false)
            .putBoolean(KEY_REQUIRE_PIN_AFTER_BOOT, true)
            .putBoolean(KEY_BLOCK_POWER_MENU, true)
            .remove(KEY_LAST_VERIFIED_BOOT_COUNT)
            .remove(KEY_LAST_TRIGGERED_BOOT_COUNT)
            .remove(KEY_LAST_VERIFIED_ELAPSED_MS)
            .putString(KEY_CHILD_HIDE_APP_MODE, HideAppMode.VISIBLE.name)
            .putBoolean(KEY_PROTECTION_ENABLED, true)
            .remove(KEY_CHILD_PARENT_NICKNAME)
            .remove(KEY_CHILD_PARENT_AVATAR)
        if (currentRole == AppRole.CHILD) {
            editor.putString(KEY_ROLE, AppRole.UNASSIGNED.name)
        }
        editor.commit()
        if (currentRole != AppRole.PERSONAL) {
            _childHideAppModeFlow.value = HideAppMode.VISIBLE
            _setupCompleteFlow.value = isChildSetupComplete()
            _childPairedFlow.value = false
        }
        if (currentRole == AppRole.CHILD) {
            _roleFlow.value = AppRole.UNASSIGNED
        }
    }

    fun clearParentSession(switchRoleToUnassigned: Boolean = true) = synchronized(PREFS_LOCK) {
        val prevParentId = getParentId()
        val prevEmail = getParentEmail()
        val prevNickname = getEffectiveParentDisplayName()
        val prevAvatar = getParentAvatarBase64()
        val existingSaved = readSavedParentAccounts()
        val updatedSaved = if (prevParentId.isNotBlank() && prevEmail.isNotBlank()) {
            SavedParentAccountCodec.upsertFromSession(
                existing = existingSaved,
                uid = prevParentId,
                email = prevEmail,
                nickname = prevNickname,
                avatarBase64 = prevAvatar
            )
        } else {
            existingSaved
        }
        val currentRole = readRole()
        val editor = rolePrefs.edit()
            .putString(KEY_SAVED_PARENT_ACCOUNTS, SavedParentAccountCodec.encode(updatedSaved))
            .remove(KEY_PARENT_ID)
            .remove(KEY_PARENT_EMAIL)
            .remove(KEY_PARENT_NICKNAME)
            .remove(KEY_PARENT_AVATAR_BASE64)
            .remove(KEY_PARENT_PIN_HASH)
            .remove(KEY_SELECTED_CHILD_ID)
        if (switchRoleToUnassigned && currentRole == AppRole.PARENT) {
            editor.putString(KEY_ROLE, AppRole.UNASSIGNED.name)
        }
        if (prevParentId.isNotBlank()) {
            editor.remove("$KEY_CACHED_DEVICES_PREFIX$prevParentId")
                .remove("$KEY_KNOWN_DEVICES_INIT_PREFIX$prevParentId")
                .remove("$KEY_KNOWN_DEVICE_NAMES_PREFIX$prevParentId")
        }
        editor.apply()
        _savedParentAccountsFlow.value = updatedSaved
        _childPairedFlow.value = readChildPaired()
        if (switchRoleToUnassigned && currentRole == AppRole.PARENT) {
            _roleFlow.value = AppRole.UNASSIGNED
        }
    }

    fun saveCachedPairedDevices(parentId: String, devices: List<ChildDeviceDashboardState>) = synchronized(PREFS_LOCK) {
        if (parentId.isBlank()) return
        val arr = JSONArray()
        for (item in devices) {
            val p = item.policy
            val obj = JSONObject().apply {
                put("childDeviceId", p.childDeviceId)
                put("parentId", p.parentId)
                put("deviceName", p.deviceName)
                put("deviceManufacturer", p.deviceManufacturer)
                put("deviceModel", p.deviceModel)
                put("productName", p.productName)
                put("androidVersion", p.androidVersion)
                put("phoneFinish", p.phoneFinish)
                put("devicePhotoBase64", p.devicePhotoBase64)
                put("parentNickname", p.parentNickname)
                put("parentAvatarBase64", p.parentAvatarBase64)
                put("reelsLimit", p.reelsLimit)
                put("perAppReelsLimitsJson", IntMapCodec.encode(p.perAppReelsLimits))
                put("perAppTimeLimitsMinutesJson", IntMapCodec.encode(p.perAppTimeLimitsMinutes))
                put("isDeviceLocked", p.isDeviceLocked)
                put("studyModeEnabled", p.studyModeEnabled)
                put("youtubeStudyModeEnabled", p.youtubeStudyModeEnabled)
                put("browserStudyModeEnabled", p.browserStudyModeEnabled)
                put("examModeEnabled", p.examModeEnabled)
                put("examDateMs", p.examDateMs)
                put("studyModeBlockedPackagesCsv", p.studyModeBlockedPackages.sorted().joinToString(","))
                put("cutAllSocialInternet", p.cutAllSocialInternet)
                put("cutSocialInternetPackagesCsv", p.cutSocialInternetPackages.sorted().joinToString(","))
                put("dnsFilterEnabled", p.dnsFilterEnabled)
                put("blockSocialWeb", p.blockSocialWeb)
                put("blockAdultDomains", p.blockAdultDomains)
                put("doomscrollGuardEnabled", p.doomscrollGuardEnabled)
                put("doomscrollReelsThreshold", p.doomscrollReelsThreshold)
                put("prayerRemindersConfig", p.prayerReminders.encode())
                put("mindfulBreakUntilMs", p.mindfulBreakUntilMs)
                put("hideAppIcon", p.hideAppIcon)
                put("hideAppMode", p.effectiveHideAppMode().name)
                put("protectionEnabled", p.protectionEnabled)
                put("requirePinAfterBoot", p.requirePinAfterBoot)
                put("blockPowerMenu", p.blockPowerMenu)
                put("antiBypassGuardEnabled", p.antiBypassGuardEnabled)
                put("lockUpdatedAt", p.lockUpdatedAt)
                put("blockedPackagesCsv", p.blockedPackages.sorted().joinToString(","))
                put("internetBlockedPackagesCsv", p.internetBlockedPackages.sorted().joinToString(","))
                put("blockedDomainsCsv", p.blockedDomains.sorted().joinToString(","))
                put("schedulesJson", ScheduleCodec.encode(p.schedules))
                put("pairedAt", p.pairedAt)
                put("dailyReelsCount", item.dailyReelsCount)
                put("perAppReelsCountsJson", IntMapCodec.encode(item.perAppReelsCount))
                val installedObj = JSONObject()
                for ((pkg, label) in item.installedApps) {
                    installedObj.put(pkg, label)
                }
                put("installedAppsJson", installedObj)
                put("installedGamePackagesCsv", item.installedGamePackages.joinToString(","))
                put("installedSocialPackagesCsv", item.installedSocialPackages.joinToString(","))
                put("totalScreenTimeMs", item.totalScreenTimeMs)
                put("wellbeingScore", item.wellbeingScore)
                put("lastTelemetryAt", item.lastTelemetryAt)
                put("batteryLevel", item.presence.batteryLevel)
                put("isCharging", item.presence.isCharging)
                put("activeAppPackage", item.presence.activeAppPackage)
                put("activeAppName", item.presence.activeAppName)
                put("lastSeen", item.presence.lastSeen)
                item.presence.vpnReady?.let { put("vpnReady", it) }
                put("cachedDateKey", todayDateKey())
                val socialObj = JSONObject()
                for ((pkg, ms) in item.socialAppUsageMs) {
                    socialObj.put(pkg, ms)
                }
                put("socialAppUsageJson", socialObj)
                val netArr = JSONArray()
                for (stat in item.appNetworkStats) {
                    netArr.put(
                        JSONObject().apply {
                            put("packageName", stat.packageName)
                            put("appName", stat.appName)
                            put("wifiBytes", stat.wifiBytes)
                            put("mobileBytes", stat.mobileBytes)
                            put("isSocialApp", stat.isSocialApp)
                        }
                    )
                }
                put("networkStatsJson", netArr)
            }
            arr.put(obj)
        }
        rolePrefs.edit().putString("$KEY_CACHED_DEVICES_PREFIX$parentId", arr.toString()).apply()
    }

    fun getCachedPairedDevices(parentId: String): List<ChildDeviceDashboardState> = synchronized(PREFS_LOCK) {
        if (parentId.isBlank()) return emptyList()
        val raw = rolePrefs.getString("$KEY_CACHED_DEVICES_PREFIX$parentId", null).orEmpty()
        if (raw.isBlank()) return emptyList()
        val today = todayDateKey()
        return runCatching {
            val arr = JSONArray(raw)
            val result = ArrayList<ChildDeviceDashboardState>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val cid = obj.optString("childDeviceId")
                if (cid.isBlank()) continue
                val isToday = obj.optString("cachedDateKey", "") == today
                val cachedHideIcon = obj.optBoolean("hideAppIcon", false)
                val cachedHideMode = HideAppMode.fromRaw(obj.optString("hideAppMode", ""), cachedHideIcon)
                val policy = ChildDevicePolicy(
                    childDeviceId = cid,
                    parentId = obj.optString("parentId").ifBlank { parentId },
                    deviceName = obj.optString("deviceName", "Child Phone"),
                    deviceManufacturer = obj.optString("deviceManufacturer"),
                    deviceModel = obj.optString("deviceModel"),
                    productName = obj.optString("productName"),
                    androidVersion = obj.optString("androidVersion"),
                    phoneFinish = obj.optString("phoneFinish"),
                    devicePhotoBase64 = obj.optString("devicePhotoBase64"),
                    parentNickname = obj.optString("parentNickname"),
                    parentAvatarBase64 = obj.optString("parentAvatarBase64"),
                    reelsLimit = obj.optInt("reelsLimit", 0).coerceIn(0, 500),
                    perAppReelsLimits = IntMapCodec.decode(obj.optString("perAppReelsLimitsJson")),
                    perAppTimeLimitsMinutes = IntMapCodec.decode(obj.optString("perAppTimeLimitsMinutesJson")),
                    isDeviceLocked = obj.optBoolean("isDeviceLocked", false),
                    studyModeEnabled = obj.optBoolean("studyModeEnabled", false),
                    youtubeStudyModeEnabled = obj.optBoolean("youtubeStudyModeEnabled", false),
                    browserStudyModeEnabled = obj.optBoolean("browserStudyModeEnabled", false),
                    examModeEnabled = obj.optBoolean("examModeEnabled", false),
                    examDateMs = obj.optLong("examDateMs", 0L),
                    studyModeBlockedPackages = decodeCsvSet(obj.optString("studyModeBlockedPackagesCsv")),
                    cutAllSocialInternet = obj.optBoolean("cutAllSocialInternet", false),
                    cutSocialInternetPackages = decodeCsvSet(obj.optString("cutSocialInternetPackagesCsv")),
                    blockedPackages = decodeCsvSet(obj.optString("blockedPackagesCsv")),
                    internetBlockedPackages = decodeCsvSet(obj.optString("internetBlockedPackagesCsv")),
                    dnsFilterEnabled = obj.optBoolean("dnsFilterEnabled", true),
                    blockSocialWeb = obj.optBoolean("blockSocialWeb", true),
                    blockAdultDomains = obj.optBoolean("blockAdultDomains", true),
                    blockedDomains = decodeCsvSet(obj.optString("blockedDomainsCsv")),
                    doomscrollGuardEnabled = obj.optBoolean("doomscrollGuardEnabled", true),
                    doomscrollReelsThreshold = DoomscrollLimit.fromStored(obj.optLong("doomscrollReelsThreshold")),
                    prayerReminders = PrayerReminderSettings.decode(obj.optString("prayerRemindersConfig")),
                    mindfulBreakUntilMs = obj.optLong("mindfulBreakUntilMs", 0L),
                    hideAppIcon = cachedHideIcon,
                    hideAppMode = cachedHideMode,
                    protectionEnabled = obj.optBoolean("protectionEnabled", true),
                    requirePinAfterBoot = obj.optBoolean("requirePinAfterBoot", true),
                    blockPowerMenu = obj.optBoolean("blockPowerMenu", true),
                    antiBypassGuardEnabled = obj.optBoolean("antiBypassGuardEnabled", true),
                    lockUpdatedAt = obj.optLong("lockUpdatedAt", 0L),
                    schedules = ScheduleCodec.decode(obj.optString("schedulesJson")),
                    pairedAt = obj.optLong("pairedAt", 0L)
                )
                val presence = ChildPresence(
                    online = false,
                    lastSeen = obj.optLong("lastSeen", 0L),
                    batteryLevel = obj.optInt("batteryLevel", -1),
                    isCharging = obj.optBoolean("isCharging", false),
                    activeAppPackage = obj.optString("activeAppPackage"),
                    activeAppName = obj.optString("activeAppName", "Idle"),
                    vpnReady = if (obj.has("vpnReady")) obj.optBoolean("vpnReady") else null
                )
                val cachedSocialUsage = LinkedHashMap<String, Long>()
                val socialObj = obj.optJSONObject("socialAppUsageJson")
                if (isToday && socialObj != null) {
                    val keys = socialObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        cachedSocialUsage[k] = socialObj.optLong(k, 0L)
                    }
                }
                val cachedNetStats = ArrayList<com.example.app.domain.model.AppNetworkStats>()
                val netArr = obj.optJSONArray("networkStatsJson")
                if (isToday && netArr != null) {
                    for (j in 0 until netArr.length()) {
                        val itemObj = netArr.optJSONObject(j) ?: continue
                        val pkg = itemObj.optString("packageName")
                        if (pkg.isBlank()) continue
                        cachedNetStats.add(
                            com.example.app.domain.model.AppNetworkStats(
                                packageName = pkg,
                                appName = itemObj.optString("appName", pkg),
                                wifiBytes = itemObj.optLong("wifiBytes", 0L),
                                mobileBytes = itemObj.optLong("mobileBytes", 0L),
                                isSocialApp = itemObj.optBoolean("isSocialApp", false)
                            )
                        )
                    }
                }
                val cachedPerAppReels = if (isToday) {
                    IntMapCodec.decode(obj.optString("perAppReelsCountsJson"))
                } else {
                    emptyMap()
                }
                val cachedInstalledApps = LinkedHashMap<String, String>()
                val installedObj = obj.optJSONObject("installedAppsJson")
                if (installedObj != null) {
                    val keys = installedObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = installedObj.optString(k, "")
                        if (k.isNotBlank() && v.isNotBlank()) {
                            cachedInstalledApps[SocialAppCatalog.canonicalPackageFor(k)] = v
                        }
                    }
                }
                val games = decodeCsvSet(obj.optString("installedGamePackagesCsv"))
                val social = if (obj.has("installedSocialPackagesCsv")) {
                    decodeCsvSet(obj.optString("installedSocialPackagesCsv"))
                } else {
                    SocialAppCatalog.socialPackagesFor(cachedInstalledApps, games)
                }
                result.add(
                    ChildDeviceDashboardState(
                        policy = policy,
                        presence = presence,
                        dailyReelsCount = if (isToday) obj.optInt("dailyReelsCount", 0) else 0,
                        perAppReelsCount = cachedPerAppReels,
                        installedApps = cachedInstalledApps,
                        installedGamePackages = games,
                        installedSocialPackages = social,
                        totalScreenTimeMs = if (isToday) obj.optLong("totalScreenTimeMs", 0L) else 0L,
                        socialAppUsageMs = cachedSocialUsage,
                        appNetworkStats = cachedNetStats,
                        wellbeingScore = if (isToday) obj.optInt("wellbeingScore", 100) else 100,
                        lastTelemetryAt = obj.optLong("lastTelemetryAt", 0L)
                    )
                )
            }
            result.sortedBy { it.policy.deviceName }
        }.getOrDefault(emptyList())
    }

    fun removeCachedPairedDevice(parentId: String, childDeviceId: String) = synchronized(PREFS_LOCK) {
        if (parentId.isBlank() || childDeviceId.isBlank()) return
        val remaining = getCachedPairedDevices(parentId)
            .filterNot { it.policy.childDeviceId == childDeviceId }
        saveCachedPairedDevices(parentId, remaining)
    }

    fun isKnownDevicesInitialized(parentId: String): Boolean {
        if (parentId.isBlank()) return false
        return rolePrefs.getBoolean("$KEY_KNOWN_DEVICES_INIT_PREFIX$parentId", false)
    }

    fun getKnownDeviceNames(parentId: String): Map<String, String> = synchronized(PREFS_LOCK) {
        if (parentId.isBlank()) return emptyMap()
        val raw = rolePrefs.getString("$KEY_KNOWN_DEVICE_NAMES_PREFIX$parentId", null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val map = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                map[id] = obj.optString(id, "Child Phone")
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun saveKnownDeviceNames(parentId: String, devices: Map<String, String>) = synchronized(PREFS_LOCK) {
        if (parentId.isBlank()) return
        val obj = JSONObject()
        devices.forEach { (id, name) -> obj.put(id, name) }
        rolePrefs.edit()
            .putString("$KEY_KNOWN_DEVICE_NAMES_PREFIX$parentId", obj.toString())
            .putBoolean("$KEY_KNOWN_DEVICES_INIT_PREFIX$parentId", true)
            .apply()
    }

    fun observeParentActivityAlerts(parentId: String): Flow<List<SecurityAlert>> {
        if (parentId.isBlank()) return _parentActivityVersionFlow.map { emptyList() }
        return _parentActivityVersionFlow.map { getParentActivityAlerts(parentId) }
    }

    fun getParentActivityAlerts(parentId: String): List<SecurityAlert> = synchronized(PREFS_LOCK) {
        if (parentId.isBlank()) return emptyList()
        val raw = alertPrefsFor(parentId).getString("$KEY_PARENT_ACTIVITY_ALERTS_PREFIX$parentId", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<SecurityAlert>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val type = runCatching {
                    SecurityAlertType.valueOf(o.optString("type", SecurityAlertType.DEVICE_LINKED.name))
                }.getOrDefault(SecurityAlertType.DEVICE_LINKED)
                list.add(
                    SecurityAlert(
                        id = o.optString("id"),
                        type = type,
                        title = o.optString("title"),
                        detail = o.optString("detail"),
                        timestamp = o.optLong("timestamp", 0L)
                    )
                )
            }
            list.sortedByDescending { it.timestamp }
        }.getOrDefault(emptyList())
    }

    fun appendParentActivityAlert(parentId: String, alert: SecurityAlert) {
        synchronized(PREFS_LOCK) {
            if (parentId.isBlank()) return
            val existing = getParentActivityAlerts(parentId).toMutableList()
            if (existing.any(alert::repeats)) return
            existing.add(0, alert)
            val trimmed = existing.sortedByDescending { it.timestamp }.take(30)
            val arr = JSONArray()
            trimmed.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("type", item.type.name)
                        put("title", item.title)
                        put("detail", item.detail)
                        put("timestamp", item.timestamp)
                    }
                )
            }
            alertPrefsFor(parentId).edit()
                .putString("$KEY_PARENT_ACTIVITY_ALERTS_PREFIX$parentId", arr.toString())
                .apply()
        }
        _parentActivityVersionFlow.value = System.nanoTime()
    }

    fun removeParentActivityAlert(parentId: String, alertKeyOrId: String) {
        synchronized(PREFS_LOCK) {
            if (parentId.isBlank() || alertKeyOrId.isBlank()) return
            val existing = getParentActivityAlerts(parentId)
            val remaining = existing.filterNot { alert ->
                val legacyKey = "${alert.type.name}|${alert.title}|${alert.timestamp / 60_000L}"
                val detailKey = "${alert.type.name}|${alert.title}|${alert.detail}|${alert.timestamp / 60_000L}"
                alert.id == alertKeyOrId || legacyKey == alertKeyOrId || detailKey == alertKeyOrId
            }
            val arr = JSONArray()
            remaining.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("type", item.type.name)
                        put("title", item.title)
                        put("detail", item.detail)
                        put("timestamp", item.timestamp)
                    }
                )
            }
            alertPrefsFor(parentId).edit()
                .putString("$KEY_PARENT_ACTIVITY_ALERTS_PREFIX$parentId", arr.toString())
                .apply()
        }
        _parentActivityVersionFlow.value = System.nanoTime()
    }

    fun clearParentActivityAlerts(parentId: String) {
        synchronized(PREFS_LOCK) {
            if (parentId.isBlank()) return
            alertPrefsFor(parentId).edit().remove("$KEY_PARENT_ACTIVITY_ALERTS_PREFIX$parentId").apply()
        }
        _parentActivityVersionFlow.value = System.nanoTime()
    }

    fun observeDismissedAlertKeys(parentId: String): Flow<Set<String>> {
        if (parentId.isBlank()) return _dismissedAlertsVersionFlow.map { emptySet() }
        return _dismissedAlertsVersionFlow.map { getDismissedAlertKeys(parentId) }
    }

    fun getDismissedAlertKeys(parentId: String): Set<String> = synchronized(PREFS_LOCK) {
        if (parentId.isBlank()) return emptySet()
        val raw = alertPrefsFor(parentId).getString("$KEY_DISMISSED_ALERT_KEYS_PREFIX$parentId", null) ?: return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrDefault(emptySet())
    }

    fun addDismissedAlertKey(parentId: String, alertKey: String) {
        synchronized(PREFS_LOCK) {
            if (parentId.isBlank() || alertKey.isBlank()) return
            val current = getDismissedAlertKeys(parentId).toMutableList()
            current.remove(alertKey)
            current.add(0, alertKey)
            val trimmed = current.take(120)
            val arr = JSONArray()
            trimmed.forEach { arr.put(it) }
            alertPrefsFor(parentId).edit()
                .putString("$KEY_DISMISSED_ALERT_KEYS_PREFIX$parentId", arr.toString())
                .apply()
        }
        _dismissedAlertsVersionFlow.value = System.nanoTime()
    }

    fun getAlertsClearedAtMs(parentId: String): Long {
        if (parentId.isBlank()) return 0L
        return alertPrefsFor(parentId).getLong("$KEY_ALERTS_CLEARED_AT_PREFIX$parentId", 0L)
    }

    fun observeAlertsClearedAtMs(parentId: String): Flow<Long> {
        if (parentId.isBlank()) return _dismissedAlertsVersionFlow.map { 0L }
        return _dismissedAlertsVersionFlow.map { getAlertsClearedAtMs(parentId) }
    }

    fun setAlertsClearedAtMs(parentId: String, clearedAtMs: Long) {
        synchronized(PREFS_LOCK) {
            if (parentId.isBlank()) return
            alertPrefsFor(parentId).edit()
                .putLong("$KEY_ALERTS_CLEARED_AT_PREFIX$parentId", clearedAtMs)
                .apply()
        }
        _dismissedAlertsVersionFlow.value = System.nanoTime()
    }

    fun getAlertsSeenAtMs(parentId: String): Long {
        if (parentId.isBlank()) return 0L
        return alertPrefsFor(parentId).getLong("$KEY_ALERTS_SEEN_AT_PREFIX$parentId", 0L)
    }

    fun observeAlertsSeenAtMs(parentId: String): Flow<Long> {
        if (parentId.isBlank()) return _dismissedAlertsVersionFlow.map { 0L }
        return _dismissedAlertsVersionFlow.map { getAlertsSeenAtMs(parentId) }
    }

    fun setAlertsSeenAtMs(parentId: String, seenAtMs: Long) {
        synchronized(PREFS_LOCK) {
            if (parentId.isBlank()) return
            val store = alertPrefsFor(parentId)
            val current = store.getLong("$KEY_ALERTS_SEEN_AT_PREFIX$parentId", 0L)
            if (seenAtMs <= current) return
            store.edit()
                .putLong("$KEY_ALERTS_SEEN_AT_PREFIX$parentId", seenAtMs)
                .apply()
        }
        _dismissedAlertsVersionFlow.value = System.nanoTime()
    }

    fun getParentPinLockoutState(parentId: String): PinLockoutState = synchronized(PREFS_LOCK) {
        if (parentId.isBlank()) return@synchronized PinLockoutState()
        val wrong = rolePrefs.getInt("$KEY_PIN_LOCKOUT_WRONG_PREFIX$parentId", 0)
        val stage = rolePrefs.getInt("$KEY_PIN_LOCKOUT_STAGE_PREFIX$parentId", 0)
        val until = rolePrefs.getLong("$KEY_PIN_LOCKOUT_UNTIL_PREFIX$parentId", 0L)
        val bio = rolePrefs.getBoolean("$KEY_PIN_LOCKOUT_BIO_PREFIX$parentId", false)
        return@synchronized PinLockoutPolicy.normalizeLoadedState(
            PinLockoutState(
                wrongAttemptsInStage = wrong,
                lockoutStage = stage,
                lockedUntilEpochMs = until,
                requiresBiometric = bio
            ),
            nowEpochMs = System.currentTimeMillis()
        )
    }

    fun setParentPinLockoutState(parentId: String, state: PinLockoutState) = synchronized(PREFS_LOCK) {
        if (parentId.isBlank()) return@synchronized
        rolePrefs.edit()
            .putInt("$KEY_PIN_LOCKOUT_WRONG_PREFIX$parentId", state.wrongAttemptsInStage)
            .putInt("$KEY_PIN_LOCKOUT_STAGE_PREFIX$parentId", state.lockoutStage)
            .putLong("$KEY_PIN_LOCKOUT_UNTIL_PREFIX$parentId", state.lockedUntilEpochMs)
            .putBoolean("$KEY_PIN_LOCKOUT_BIO_PREFIX$parentId", state.requiresBiometric)
            .commit()
    }

    fun clearParentPinLockoutState(parentId: String) = synchronized(PREFS_LOCK) {
        if (parentId.isBlank()) return@synchronized
        prefs.edit()
            .remove("$KEY_PIN_LOCKOUT_WRONG_PREFIX$parentId")
            .remove("$KEY_PIN_LOCKOUT_STAGE_PREFIX$parentId")
            .remove("$KEY_PIN_LOCKOUT_UNTIL_PREFIX$parentId")
            .remove("$KEY_PIN_LOCKOUT_BIO_PREFIX$parentId")
            .commit()
    }

    fun getDualAppUsageMs(dateKey: String): Map<String, Long> = synchronized(PREFS_LOCK) {
        if (dateKey.isBlank()) return@synchronized emptyMap()
        if (prefs.getString(KEY_DUAL_APP_USAGE_DATE, "") != dateKey) return@synchronized emptyMap()
        val raw = prefs.getString(KEY_DUAL_APP_USAGE_MAP, "").orEmpty()
        if (raw.isBlank()) return@synchronized emptyMap()
        val result = LinkedHashMap<String, Long>()
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val pkg = keys.next()
                val ms = obj.optLong(pkg, 0L)
                if (pkg.isNotBlank() && ms > 0L) result[pkg] = ms
            }
        }
        return@synchronized result
    }

    fun addDualAppUsageSlice(dateKey: String, canonicalPkg: String, deltaMs: Long) = synchronized(PREFS_LOCK) {
        if (dateKey.isBlank() || canonicalPkg.isBlank() || deltaMs <= 0L) return@synchronized
        val current = LinkedHashMap<String, Long>()
        if (prefs.getString(KEY_DUAL_APP_USAGE_DATE, "") == dateKey) {
            val raw = prefs.getString(KEY_DUAL_APP_USAGE_MAP, "").orEmpty()
            if (raw.isNotBlank()) {
                runCatching {
                    val obj = JSONObject(raw)
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val pkg = keys.next()
                        val ms = obj.optLong(pkg, 0L)
                        if (pkg.isNotBlank() && ms > 0L) current[pkg] = ms
                    }
                }
            }
        }
        current[canonicalPkg] = (current[canonicalPkg] ?: 0L) + deltaMs
        val out = JSONObject()
        for ((pkg, ms) in current) {
            out.put(pkg, ms)
        }
        prefs.edit()
            .putString(KEY_DUAL_APP_USAGE_DATE, dateKey)
            .putString(KEY_DUAL_APP_USAGE_MAP, out.toString())
            .apply()
    }

    fun markShortCounted(canonicalPkg: String, signature: String, nowMs: Long) = synchronized(PREFS_LOCK) {
        if (canonicalPkg.isBlank() || signature.isBlank()) return@synchronized
        prefs.edit()
            .putString(KEY_LAST_COUNTED_SHORT_PKG, canonicalPkg)
            .putString(KEY_LAST_COUNTED_SHORT_SIG, signature)
            .putLong(KEY_LAST_COUNTED_SHORT_AT, nowMs)
            .apply()
    }

    fun wasShortCountedRecently(
        canonicalPkg: String,
        signature: String,
        nowMs: Long,
        ttlMs: Long = 120_000L
    ): Boolean = synchronized(PREFS_LOCK) {
        if (canonicalPkg.isBlank() || signature.isBlank()) return@synchronized false
        val savedPkg = prefs.getString(KEY_LAST_COUNTED_SHORT_PKG, null) ?: return@synchronized false
        val savedSig = prefs.getString(KEY_LAST_COUNTED_SHORT_SIG, null) ?: return@synchronized false
        val savedAt = prefs.getLong(KEY_LAST_COUNTED_SHORT_AT, 0L)
        savedPkg == canonicalPkg && savedSig == signature && savedAt > 0L && (nowMs - savedAt) in 0L..ttlMs
    }

    fun clearDualAppUsage() = synchronized(PREFS_LOCK) {
        prefs.edit()
            .remove(KEY_DUAL_APP_USAGE_DATE)
            .remove(KEY_DUAL_APP_USAGE_MAP)
            .apply()
    }

    private fun decodeCsvSet(csv: String): Set<String> =
        csv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    companion object {
        private val PREFS_LOCK = Any()
        private const val MAX_BYPASS_DURATION_MS = 15 * 60_000L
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
        private const val KEY_LAST_LINKED_DEVICE_ID = "last_linked_device_id"
        private const val KEY_REMOVAL_ALLOWED_AT = "removal_allowed_at"
        private const val KEY_PARKED_INVITE_URL = "parked_invite_url"
        private const val KEY_PARKED_INVITE_RELINK = "parked_invite_relink"
        private const val KEY_PARKED_INVITE_UNTIL = "parked_invite_until"
        private const val KEY_DECLINED_INVITE_URL = "declined_invite_url"
        private const val KEY_CHILD_SETUP_COMPLETE = "child_setup_complete"
        private const val KEY_CHILD_SETUP_COMPLETED_ONCE = "child_setup_completed_once"
        private const val KEY_SELECTED_CHILD_ID = "selected_child_id"
        private const val KEY_TAMPER_BYPASS_UNTIL = "tamper_bypass_until_ms"
        private const val KEY_TAMPER_BYPASS_BOOT_COUNT = "tamper_bypass_boot_count"
        private const val KEY_TAMPER_BYPASS_DURATION_CAP = "tamper_bypass_duration_cap"
        private const val KEY_CONTENT_OVERRIDE_APPS = "content_override_apps"
        private const val KEY_CONTENT_OVERRIDE_BOOT_COUNT = "content_override_boot_count"
        private const val KEY_REQUIRE_PIN_AFTER_BOOT = "require_pin_after_boot"
        private const val KEY_BLOCK_POWER_MENU = "block_power_menu"
        private const val KEY_ANTI_BYPASS_GUARD_ENABLED = "anti_bypass_guard_enabled"
        private const val KEY_PENDING_BOOT_PIN = "pending_boot_pin"
        private const val KEY_LAST_VERIFIED_BOOT_COUNT = "last_verified_boot_count"
        private const val KEY_LAST_TRIGGERED_BOOT_COUNT = "last_triggered_boot_count"
        private const val KEY_LAST_VERIFIED_ELAPSED_MS = "last_verified_elapsed_ms"
        private const val KEY_CHILD_HIDE_APP_MODE = "child_hide_app_mode"
        private const val KEY_PROTECTION_ENABLED = "protection_enabled"
        private const val KEY_CHILD_PARENT_NICKNAME = "child_parent_nickname"
        private const val KEY_CHILD_PARENT_AVATAR = "child_parent_avatar"
        private const val KEY_CHILD_PARENT_ID = "child_parent_id"
        private const val KEY_CHILD_PARENT_PIN_HASH = "child_parent_pin_hash"
        private const val KEY_LOCAL_EMERGENCY_UNLOCK_UNTIL = "local_emergency_unlock_until_ms"
        private const val KEY_LOCAL_EMERGENCY_UNLOCK_SET_AT = "local_emergency_unlock_set_at_ms"
        private const val KEY_ANCHORED_TEMP_UNLOCK_PREFIX = "anchored_temp_unlock_"
        private const val KEY_PENDING_REMOTE_UNLINKS = "pending_remote_unlinks"
        private const val KEY_CACHED_DEVICES_PREFIX = "cached_paired_devices_"
        private const val KEY_KNOWN_DEVICE_NAMES_PREFIX = "known_device_names_"
        private const val KEY_KNOWN_DEVICES_INIT_PREFIX = "known_devices_init_"
        private const val KEY_PARENT_ACTIVITY_ALERTS_PREFIX = "parent_activity_alerts_"
        private const val KEY_DISMISSED_ALERT_KEYS_PREFIX = "dismissed_alert_keys_"
        private const val KEY_ALERTS_CLEARED_AT_PREFIX = "alerts_cleared_at_"
        private const val KEY_ALERTS_SEEN_AT_PREFIX = "alerts_seen_at_"
        private const val KEY_PIN_LOCKOUT_WRONG_PREFIX = "pin_lockout_wrong_"
        private const val KEY_PIN_LOCKOUT_STAGE_PREFIX = "pin_lockout_stage_"
        private const val KEY_PIN_LOCKOUT_UNTIL_PREFIX = "pin_lockout_until_"
        private const val KEY_PIN_LOCKOUT_BIO_PREFIX = "pin_lockout_bio_"
        private const val KEY_CHILD_USAGE_SESSION_START_MS = "child_usage_session_start_ms"
        private const val KEY_DUAL_APP_USAGE_DATE = "dual_app_usage_date"
        private const val KEY_DUAL_APP_USAGE_MAP = "dual_app_usage_map"
        private const val KEY_CHILD_NETWORK_BASELINE_JSON = "child_network_baseline_json"
        private const val KEY_CUSTOM_REELS_DRAFTS_PREFIX = "custom_reels_drafts_"
        private const val KEY_PENDING_ACTIVATION_SYNC = "pending_activation_sync"
        private const val KEY_SAVED_PARENT_ACCOUNTS = "saved_parent_accounts"
        private const val KEY_LAST_COUNTED_SHORT_PKG = "last_counted_short_pkg"
        private const val KEY_LAST_COUNTED_SHORT_SIG = "last_counted_short_sig"
        private const val KEY_LAST_COUNTED_SHORT_AT = "last_counted_short_at_ms"

        fun todayDateKey(nowMs: Long = System.currentTimeMillis()): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        }
    }
}

package com.example.app.data.remote

import com.example.app.data.local.AppNetworkUsageDao
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.DailyUsageDao
import com.example.app.data.local.DailyUsageEntity
import com.example.app.data.local.PendingSyncEventDao
import com.example.app.data.local.PendingSyncEventEntity
import com.example.app.data.local.PolicyDao
import com.example.app.data.local.PolicyEntity
import com.example.app.domain.model.AppNetworkStats
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ChildPresence
import com.example.app.domain.model.PairingCodeSession
import com.example.app.domain.model.PairingPayloadParser
import com.example.app.domain.model.PinHasher
import com.example.app.domain.model.SocialApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.security.SecureRandom

class FirebaseRepository(
    private val preferences: AppPreferences,
    private val policyDao: PolicyDao,
    private val dailyUsageDao: DailyUsageDao,
    private val networkUsageDao: AppNetworkUsageDao,
    private val pendingSyncEventDao: PendingSyncEventDao
) {
    private val secureRandom = SecureRandom()

    private fun auth(): FirebaseAuth? = runCatching { FirebaseAuth.getInstance() }.getOrNull()
    private fun firestore(): FirebaseFirestore? = runCatching { FirebaseFirestore.getInstance() }.getOrNull()

    fun currentAuthUid(): String? = auth()?.currentUser?.uid

    fun currentParentId(): String = currentAuthUid() ?: preferences.getParentId()

    suspend fun signInParent(email: String, password: String): Result<Pair<String, String>> = runCatching {
        val firebaseAuth = auth() ?: error("Firebase Auth is not initialized")
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val result = firebaseAuth.signInWithEmailAndPassword(email.trim(), password).await()
        val uid = result.user?.uid ?: error("Sign-in succeeded without user ID")
        val userDoc = db.collection(COLLECTION_USERS).document(uid).get().await()
        val pinHash = userDoc.getString("parentPinHash").orEmpty()
        val nickname = userDoc.getString("parentNickname").orEmpty()
        val avatarBase64 = userDoc.getString("parentAvatarBase64").orEmpty()
        preferences.setParentId(uid)
        preferences.setParentEmail(email.trim())
        if (nickname.isNotBlank()) {
            preferences.setParentNickname(nickname)
        }
        if (avatarBase64.isNotBlank()) {
            preferences.setParentAvatarBase64(avatarBase64)
        }
        if (pinHash.isNotBlank()) {
            preferences.setParentPinHash(pinHash)
        }
        uid to pinHash
    }

    suspend fun registerParent(
        email: String,
        password: String,
        pin: String,
        nickname: String = "",
        avatarBase64: String = ""
    ): Result<String> = runCatching {
        require(PinHasher.isValidPinFormat(pin)) { "Parent PIN must be 4 digits" }
        val firebaseAuth = auth() ?: error("Firebase Auth is not initialized")
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val result = firebaseAuth.createUserWithEmailAndPassword(email.trim(), password).await()
        val uid = result.user?.uid ?: error("Registration succeeded without user ID")
        val pinHash = PinHasher.hashPin(pin, uid)
        val cleanNickname = nickname.trim().ifBlank { email.trim().substringBefore('@') }
        val payload = mapOf(
            "email" to email.trim(),
            "parentPinHash" to pinHash,
            "parentNickname" to cleanNickname,
            "parentAvatarBase64" to avatarBase64,
            "createdAt" to System.currentTimeMillis()
        )
        db.collection(COLLECTION_USERS).document(uid).set(payload, SetOptions.merge()).await()
        preferences.setParentId(uid)
        preferences.setParentEmail(email.trim())
        preferences.setParentNickname(cleanNickname)
        preferences.setParentAvatarBase64(avatarBase64)
        preferences.setParentPinHash(pinHash)
        uid
    }

    suspend fun updateParentProfile(
        parentId: String,
        nickname: String,
        avatarBase64: String
    ): Result<Unit> = runCatching {
        val cleanNickname = nickname.trim().ifBlank {
            preferences.getParentEmail().substringBefore('@').ifBlank { "Parent" }
        }
        preferences.setParentNickname(cleanNickname)
        preferences.setParentAvatarBase64(avatarBase64)
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        withTimeout(12_000L) {
            db.collection(COLLECTION_USERS).document(parentId)
                .set(
                    mapOf(
                        "parentNickname" to cleanNickname,
                        "parentAvatarBase64" to avatarBase64,
                        "updatedAt" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                )
                .await()
        }
    }

    suspend fun saveParentPin(parentId: String, pin: String): Result<String> = runCatching {
        require(PinHasher.isValidPinFormat(pin)) { "Parent PIN must be 4 digits" }
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val pinHash = PinHasher.hashPin(pin, parentId)
        db.collection(COLLECTION_USERS).document(parentId)
            .set(mapOf("parentPinHash" to pinHash, "updatedAt" to System.currentTimeMillis()), SetOptions.merge())
            .await()

        val pairedDevices = db.collection(COLLECTION_DEVICES)
            .whereEqualTo("parentId", parentId)
            .get()
            .await()
        for (doc in pairedDevices.documents) {
            doc.reference.update("parentPinHash", pinHash)
        }
        preferences.setParentPinHash(pinHash)
        pinHash
    }

    fun signOutParent() {
        runCatching { auth()?.signOut() }
        preferences.clearParentSession()
    }

    suspend fun generatePairingSession(parentId: String, pinHash: String): Result<PairingCodeSession> = runCatching {
        require(parentId.isNotBlank()) { "Parent account required" }
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val code = "%06d".format(secureRandom.nextInt(1_000_000))
        val now = System.currentTimeMillis()
        val expiresAt = now + PAIRING_CODE_TTL_MS
        val payload = mapOf(
            "code" to code,
            "parentId" to parentId,
            "parentPinHash" to pinHash,
            "createdAt" to now,
            "expiresAt" to expiresAt,
            "used" to false,
            "claimedByDeviceId" to ""
        )
        try {
            withTimeout(12_000L) {
                db.collection(COLLECTION_PAIRING_CODES).document(code).set(payload).await()
            }
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                error("Firestore permission denied. Open Firebase Console -> Firestore -> Rules, paste firestore.rules, and click Publish.")
            }
            throw e
        }
        PairingCodeSession(
            code = code,
            parentId = parentId,
            parentPinHash = pinHash,
            qrPayload = PairingPayloadParser.buildQrPayload(code, parentId),
            createdAt = now,
            expiresAt = expiresAt
        )
    }

    suspend fun pairChildDevice(
        rawCodeOrQr: String,
        childDeviceId: String,
        deviceName: String
    ): Result<ChildDevicePolicy> = runCatching {
        val code = PairingPayloadParser.extractPairingCode(rawCodeOrQr)
            ?: error("Enter a valid 6-digit pairing code or scan a valid ShieldGuard QR code")
        val firebaseAuth = auth() ?: error("Firebase Auth is not initialized")
        val db = firestore() ?: error("Cloud Firestore is not initialized")

        if (firebaseAuth.currentUser == null) {
            firebaseAuth.signInAnonymously().await()
        }

        val codeRef = db.collection(COLLECTION_PAIRING_CODES).document(code)
        val snapshot = codeRef.get().await()
        if (!snapshot.exists()) {
            error("Pairing code $code was not found. Generate a new code in Parent Mode.")
        }
        val used = snapshot.getBoolean("used") ?: false
        val expiresAt = snapshot.getLong("expiresAt") ?: 0L
        val now = System.currentTimeMillis()
        if (used) {
            error("Pairing code $code has already been used.")
        }
        if (expiresAt in 1 until now) {
            error("Pairing code $code has expired. Generate a fresh code on the Parent phone.")
        }

        val parentId = snapshot.getString("parentId")?.takeIf { it.isNotBlank() }
            ?: PairingPayloadParser.extractParentId(rawCodeOrQr)
            ?: error("Pairing record missing Parent ID")
        val parentPinHash = snapshot.getString("parentPinHash").orEmpty()

        val initialPolicy = ChildDevicePolicy(
            childDeviceId = childDeviceId,
            parentId = parentId,
            deviceName = deviceName,
            parentPinHash = parentPinHash,
            reelsLimit = 100,
            isDeviceLocked = false,
            studyModeEnabled = false,
            cutAllSocialInternet = false,
            blockedPackages = emptySet(),
            internetBlockedPackages = emptySet(),
            emergencyUnlockedUntilMs = 0L,
            updatedAt = now
        )

        val deviceDoc = mutableMapOf<String, Any>(
            "childDeviceId" to initialPolicy.childDeviceId,
            "parentId" to initialPolicy.parentId,
            "deviceName" to initialPolicy.deviceName,
            "parentPinHash" to initialPolicy.parentPinHash,
            "reelsLimit" to initialPolicy.reelsLimit,
            "isDeviceLocked" to false,
            "studyModeEnabled" to false,
            "cutAllSocialInternet" to false,
            "blockedPackages" to emptyList<String>(),
            "internetBlockedPackages" to emptyList<String>(),
            "emergencyUnlockedUntilMs" to 0L,
            "pairedAt" to now,
            "updatedAt" to now,
            "dailyReelsCount" to 0,
            "totalScreenTimeMs" to 0L,
            "batteryLevel" to 100,
            "isCharging" to false,
            "activeAppPackage" to "",
            "activeAppName" to "Protected Idle",
            "lastTelemetryAt" to now
        )

        db.collection(COLLECTION_DEVICES).document(childDeviceId)
            .set(deviceDoc, SetOptions.merge())
            .await()

        codeRef.update(
            mapOf(
                "used" to true,
                "claimedByDeviceId" to childDeviceId,
                "claimedAt" to now
            )
        ).await()

        preferences.setParentId(parentId)
        preferences.setParentPinHash(parentPinHash)
        preferences.setChildDeviceName(deviceName)
        preferences.setChildPaired(true)
        policyDao.upsertPolicy(PolicyEntity.fromDomain(initialPolicy))
        initialPolicy
    }

    fun observePairedDevices(parentId: String): Flow<List<ChildDeviceDashboardState>> = callbackFlow {
        val db = firestore()
        if (db == null || parentId.isBlank()) {
            trySend(emptyList())
            awaitClose {}
            return@callbackFlow
        }

        val registration = db.collection(COLLECTION_DEVICES)
            .whereEqualTo("parentId", parentId)
            .addSnapshotListener { snapshots, error ->
                if (error != null || snapshots == null) return@addSnapshotListener
                val list = snapshots.documents.mapNotNull { doc -> parseDashboardState(doc) }
                    .sortedBy { it.policy.deviceName }
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    fun observeChildPolicy(childDeviceId: String): Flow<ChildDevicePolicy> = callbackFlow {
        val db = firestore()
        if (db == null || childDeviceId.isBlank()) {
            awaitClose {}
            return@callbackFlow
        }

        val registration = db.collection(COLLECTION_DEVICES)
            .document(childDeviceId)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val policy = parsePolicy(snapshot) ?: return@addSnapshotListener
                if (policy.parentPinHash.isNotBlank()) {
                    preferences.setParentPinHash(policy.parentPinHash)
                }
                trySend(policy)
            }
        awaitClose { registration.remove() }
    }

    suspend fun setDeviceLocked(childDeviceId: String, locked: Boolean): Result<Unit> {
        val fields = mutableMapOf<String, Any>(
            "isDeviceLocked" to locked,
            "updatedAt" to System.currentTimeMillis()
        )
        if (locked) {
            fields["emergencyUnlockedUntilMs"] = 0L
        }
        return updateDeviceFields(childDeviceId, fields)
    }

    suspend fun setStudyMode(childDeviceId: String, enabled: Boolean): Result<Unit> {
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "studyModeEnabled" to enabled,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setCutAllSocialInternet(childDeviceId: String, enabled: Boolean): Result<Unit> {
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "cutAllSocialInternet" to enabled,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setReelsLimit(childDeviceId: String, limit: Int): Result<Unit> {
        val clamped = limit.coerceIn(1, 500)
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "reelsLimit" to clamped,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setPackageBlocked(
        childDeviceId: String,
        packageName: String,
        blocked: Boolean,
        currentBlocked: Set<String>
    ): Result<Unit> {
        val updated = currentBlocked.toMutableSet().apply {
            if (blocked) add(packageName) else remove(packageName)
        }
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "blockedPackages" to updated.sorted(),
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setPackageInternetBlocked(
        childDeviceId: String,
        packageName: String,
        blocked: Boolean,
        currentBlocked: Set<String>
    ): Result<Unit> {
        val updated = currentBlocked.toMutableSet().apply {
            if (blocked) add(packageName) else remove(packageName)
        }
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "internetBlockedPackages" to updated.sorted(),
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun unlinkChildDevice(childDeviceId: String): Result<Unit> = runCatching {
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        db.collection(COLLECTION_DEVICES).document(childDeviceId).delete().await()
    }

    suspend fun pushChildTelemetry(
        childDeviceId: String,
        dateKey: String,
        dailyUsage: DailyUsageEntity,
        networkStats: List<AppNetworkStats>,
        batteryLevel: Int,
        isCharging: Boolean,
        activeAppPackage: String,
        activeAppName: String
    ): Result<Unit> = runCatching {
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val now = System.currentTimeMillis()
        val socialUsageMap = dailyUsage.socialUsageMap()
        val serializedNetwork = networkStats.take(20).map { item ->
            mapOf(
                "packageName" to item.packageName,
                "appName" to item.appName,
                "wifiBytes" to item.wifiBytes,
                "mobileBytes" to item.mobileBytes,
                "isSocialApp" to item.isSocialApp
            )
        }

        val summaryUpdate = mapOf(
            "currentDateKey" to dateKey,
            "dailyReelsCount" to dailyUsage.dailyReelsCount,
            "totalScreenTimeMs" to dailyUsage.totalScreenTimeMs,
            "socialAppUsageMs" to socialUsageMap,
            "networkStats" to serializedNetwork,
            "batteryLevel" to batteryLevel,
            "isCharging" to isCharging,
            "activeAppPackage" to activeAppPackage,
            "activeAppName" to activeAppName,
            "lastTelemetryAt" to now
        )

        db.collection(COLLECTION_DEVICES)
            .document(childDeviceId)
            .set(summaryUpdate, SetOptions.merge())
            .await()

        val logPayload = mapOf(
            "date" to dateKey,
            "dailyReelsCount" to dailyUsage.dailyReelsCount,
            "totalScreenTimeMs" to dailyUsage.totalScreenTimeMs,
            "socialAppUsageMs" to socialUsageMap,
            "networkStats" to serializedNetwork,
            "updatedAt" to now
        )
        db.collection(COLLECTION_DEVICES)
            .document(childDeviceId)
            .collection(SUBCOLLECTION_DAILY_LOGS)
            .document(dateKey)
            .set(logPayload, SetOptions.merge())
            .await()

        dailyUsageDao.markSynced(dateKey)
        networkUsageDao.markDateSynced(dateKey)
    }

    suspend fun pushEmergencyUnlock(childDeviceId: String, unlockedUntilMs: Long) {
        val fields = mapOf(
            "isDeviceLocked" to false,
            "emergencyUnlockedUntilMs" to unlockedUntilMs,
            "updatedAt" to System.currentTimeMillis()
        )
        val result = updateDeviceFields(childDeviceId, fields)
        if (result.isFailure) {
            val payload = JSONObject().apply {
                put("unlockedUntilMs", unlockedUntilMs)
            }.toString()
            pendingSyncEventDao.insert(
                PendingSyncEventEntity(
                    eventType = EVENT_EMERGENCY_UNLOCK,
                    payloadJson = payload,
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun pushTamperAlert(childDeviceId: String, packageName: String, detail: String) {
        val db = firestore()
        val now = System.currentTimeMillis()
        if (db == null || childDeviceId.isBlank()) return
        val sent = runCatching {
            db.collection(COLLECTION_DEVICES)
                .document(childDeviceId)
                .collection(SUBCOLLECTION_TAMPER_ALERTS)
                .add(
                    mapOf(
                        "packageName" to packageName,
                        "detail" to detail,
                        "timestamp" to now
                    )
                )
                .await()
        }.isSuccess
        if (!sent) {
            val payload = JSONObject().apply {
                put("packageName", packageName)
                put("detail", detail)
                put("timestamp", now)
            }.toString()
            pendingSyncEventDao.insert(
                PendingSyncEventEntity(
                    eventType = EVENT_TAMPER_ALERT,
                    payloadJson = payload,
                    createdAt = now
                )
            )
        }
    }

    suspend fun flushPendingEvents(childDeviceId: String) {
        val db = firestore() ?: return
        if (childDeviceId.isBlank()) return

        // Flush unsynced daily usage history docs first
        val unsyncedDays = dailyUsageDao.getUnsyncedEntries()
        for (entry in unsyncedDays) {
            val networkList = networkUsageDao.getByDate(entry.date).map { it.toDomain() }
            val payload = mapOf(
                "date" to entry.date,
                "dailyReelsCount" to entry.dailyReelsCount,
                "totalScreenTimeMs" to entry.totalScreenTimeMs,
                "socialAppUsageMs" to entry.socialUsageMap(),
                "networkStats" to networkList.take(20).map { item ->
                    mapOf(
                        "packageName" to item.packageName,
                        "appName" to item.appName,
                        "wifiBytes" to item.wifiBytes,
                        "mobileBytes" to item.mobileBytes,
                        "isSocialApp" to item.isSocialApp
                    )
                },
                "updatedAt" to System.currentTimeMillis()
            )
            val ok = runCatching {
                db.collection(COLLECTION_DEVICES)
                    .document(childDeviceId)
                    .collection(SUBCOLLECTION_DAILY_LOGS)
                    .document(entry.date)
                    .set(payload, SetOptions.merge())
                    .await()
            }.isSuccess
            if (ok) {
                dailyUsageDao.markSynced(entry.date)
                networkUsageDao.markDateSynced(entry.date)
            }
        }

        // Flush queued command/alert events
        val events = pendingSyncEventDao.getAll()
        for (event in events) {
            val ok = runCatching {
                val json = JSONObject(event.payloadJson)
                when (event.eventType) {
                    EVENT_EMERGENCY_UNLOCK -> {
                        val until = json.optLong("unlockedUntilMs", 0L)
                        db.collection(COLLECTION_DEVICES)
                            .document(childDeviceId)
                            .set(
                                mapOf(
                                    "isDeviceLocked" to false,
                                    "emergencyUnlockedUntilMs" to until,
                                    "updatedAt" to System.currentTimeMillis()
                                ),
                                SetOptions.merge()
                            )
                            .await()
                    }
                    EVENT_TAMPER_ALERT -> {
                        db.collection(COLLECTION_DEVICES)
                            .document(childDeviceId)
                            .collection(SUBCOLLECTION_TAMPER_ALERTS)
                            .add(
                                mapOf(
                                    "packageName" to json.optString("packageName"),
                                    "detail" to json.optString("detail"),
                                    "timestamp" to json.optLong("timestamp", event.createdAt)
                                )
                            )
                            .await()
                    }
                }
            }.isSuccess
            if (ok) {
                pendingSyncEventDao.deleteById(event.id)
            }
        }
    }

    private suspend fun updateDeviceFields(childDeviceId: String, fields: Map<String, Any>): Result<Unit> = runCatching {
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        db.collection(COLLECTION_DEVICES)
            .document(childDeviceId)
            .set(fields, SetOptions.merge())
            .await()
    }

    private fun parsePolicy(doc: DocumentSnapshot): ChildDevicePolicy? {
        val childId = doc.getString("childDeviceId") ?: doc.id
        val parentId = doc.getString("parentId") ?: return null
        val blockedList = (doc.get("blockedPackages") as? List<*>)
            ?.mapNotNull { it as? String }?.toSet() ?: emptySet()
        val internetBlockedList = (doc.get("internetBlockedPackages") as? List<*>)
            ?.mapNotNull { it as? String }?.toSet() ?: emptySet()

        return ChildDevicePolicy(
            childDeviceId = childId,
            parentId = parentId,
            deviceName = doc.getString("deviceName") ?: "Child Device",
            parentPinHash = doc.getString("parentPinHash").orEmpty(),
            reelsLimit = (doc.getLong("reelsLimit") ?: 100L).toInt().coerceIn(1, 500),
            isDeviceLocked = doc.getBoolean("isDeviceLocked") ?: false,
            studyModeEnabled = doc.getBoolean("studyModeEnabled") ?: false,
            cutAllSocialInternet = doc.getBoolean("cutAllSocialInternet") ?: false,
            blockedPackages = blockedList,
            internetBlockedPackages = internetBlockedList,
            emergencyUnlockedUntilMs = doc.getLong("emergencyUnlockedUntilMs") ?: 0L,
            updatedAt = doc.getLong("updatedAt") ?: 0L
        )
    }

    private fun parseDashboardState(doc: DocumentSnapshot): ChildDeviceDashboardState? {
        val policy = parsePolicy(doc) ?: return null
        val todayKey = AppPreferences.todayDateKey()
        val remoteDateKey = doc.getString("currentDateKey") ?: todayKey
        val isToday = remoteDateKey == todayKey

        val reelsCount = if (isToday) (doc.getLong("dailyReelsCount") ?: 0L).toInt() else 0
        val totalScreenTime = if (isToday) (doc.getLong("totalScreenTimeMs") ?: 0L) else 0L

        val rawSocialMap = doc.get("socialAppUsageMs") as? Map<*, *>
        val socialUsage = buildMap {
            for (app in SocialApp.entries) {
                val value = if (isToday) {
                    (rawSocialMap?.get(app.primaryPackage) as? Number)?.toLong() ?: 0L
                } else {
                    0L
                }
                put(app.primaryPackage, value)
            }
        }

        val rawNetList = doc.get("networkStats") as? List<*>
        val networkStats = if (isToday && rawNetList != null) {
            rawNetList.mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                val pkg = map["packageName"] as? String ?: return@mapNotNull null
                val appName = map["appName"] as? String ?: pkg
                val wifi = (map["wifiBytes"] as? Number)?.toLong() ?: 0L
                val mobile = (map["mobileBytes"] as? Number)?.toLong() ?: 0L
                val isSocial = map["isSocialApp"] as? Boolean ?: false
                AppNetworkStats(
                    packageName = pkg,
                    appName = appName,
                    wifiBytes = wifi,
                    mobileBytes = mobile,
                    isSocialApp = isSocial
                )
            }
        } else {
            emptyList()
        }

        val presence = ChildPresence(
            online = false,
            lastSeen = doc.getLong("lastTelemetryAt") ?: 0L,
            batteryLevel = (doc.getLong("batteryLevel") ?: -1L).toInt(),
            isCharging = doc.getBoolean("isCharging") ?: false,
            activeAppPackage = doc.getString("activeAppPackage").orEmpty(),
            activeAppName = doc.getString("activeAppName") ?: "Idle"
        )

        return ChildDeviceDashboardState(
            policy = policy,
            presence = presence,
            dailyReelsCount = reelsCount,
            totalScreenTimeMs = totalScreenTime,
            socialAppUsageMs = socialUsage,
            appNetworkStats = networkStats,
            lastTelemetryAt = doc.getLong("lastTelemetryAt") ?: 0L
        )
    }

    companion object {
        private const val COLLECTION_USERS = "users"
        private const val COLLECTION_DEVICES = "devices"
        private const val COLLECTION_PAIRING_CODES = "pairing_codes"
        private const val SUBCOLLECTION_DAILY_LOGS = "daily_logs"
        private const val SUBCOLLECTION_TAMPER_ALERTS = "tamper_alerts"

        private const val EVENT_EMERGENCY_UNLOCK = "EMERGENCY_UNLOCK"
        private const val EVENT_TAMPER_ALERT = "TAMPER_ALERT"
        private const val PAIRING_CODE_TTL_MS = 15 * 60_000L
    }
}

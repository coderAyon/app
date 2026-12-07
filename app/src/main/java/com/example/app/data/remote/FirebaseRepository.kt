package com.example.app.data.remote

import com.example.app.data.local.AppNetworkUsageDao
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.DailyUsageDao
import com.example.app.data.local.DailyUsageEntity
import com.example.app.data.local.PendingSyncEventDao
import com.example.app.data.local.PendingSyncEventEntity
import com.example.app.data.local.PolicyDao
import com.example.app.data.local.PolicyEntity
import com.example.app.data.local.ScheduleCodec
import com.example.app.domain.model.AppNetworkStats
import com.example.app.domain.model.BonusRequest
import com.example.app.domain.model.BonusRequestStatus
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ChildPolicySyncEvent
import com.example.app.domain.model.ChildPresence
import com.example.app.domain.model.ChildRemoteSyncEvaluator
import com.example.app.domain.model.DailyLogPoint
import com.example.app.domain.model.PairingCodeSession
import com.example.app.domain.model.PairingPayloadParser
import com.example.app.domain.model.PinHasher
import com.example.app.domain.model.ScheduleRule
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.domain.model.SocialApp
import com.example.app.domain.model.WellbeingScorer
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Locale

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

    fun currentAuthUid(): String? = auth()?.currentUser?.takeIf { !it.isAnonymous }?.uid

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
        preferences.setParentNickname(nickname)
        preferences.setParentAvatarBase64(avatarBase64)
        preferences.setParentPinHash(pinHash)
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
        require(parentId.isNotBlank()) { "Parent account required" }
        val pinHash = PinHasher.hashPin(pin, parentId)
        preferences.setParentPinHash(pinHash)

        val db = firestore() ?: error("Cloud Firestore is not initialized")
        withTimeout(8_000L) {
            db.collection(COLLECTION_USERS).document(parentId)
                .set(mapOf("parentPinHash" to pinHash, "updatedAt" to System.currentTimeMillis()), SetOptions.merge())
                .await()

            val pairedDevices = db.collection(COLLECTION_DEVICES)
                .whereEqualTo("parentId", parentId)
                .get()
                .await()
            for (doc in pairedDevices.documents) {
                runCatching { doc.reference.update("parentPinHash", pinHash).await() }
            }
        }
        pinHash
    }

    suspend fun fetchParentPinHash(parentId: String): String? {
        if (parentId.isBlank()) return null
        val db = firestore() ?: return null
        return withTimeoutOrNull(5_000L) {
            runCatching {
                db.collection(COLLECTION_USERS).document(parentId).get().await()
                    .getString("parentPinHash")
                    ?.takeIf { it.isNotBlank() }
            }.getOrNull()
        }
    }

    fun signOutParent() {
        runCatching { auth()?.signOut() }
        preferences.clearParentSession()
    }

    suspend fun generatePairingSession(parentId: String, pinHash: String): Result<PairingCodeSession> = runCatching {
        require(parentId.isNotBlank()) { "Parent account required" }
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val code = String.format(Locale.US, "%06d", secureRandom.nextInt(1_000_000))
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
        val deviceRef = db.collection(COLLECTION_DEVICES).document(childDeviceId)
        val hw = preferences.readDeviceHardwareSnapshot()
        val now = System.currentTimeMillis()

        val initialPolicy = withTimeout(12_000L) {
            db.runTransaction { tx ->
                val snapshot = tx.get(codeRef)
                if (!snapshot.exists()) {
                    throw IllegalStateException("Pairing code $code was not found. Generate a new code in Parent Mode.")
                }
                val used = snapshot.getBoolean("used") ?: false
                val expiresAt = snapshot.getLong("expiresAt") ?: 0L
                if (used) {
                    throw IllegalStateException("Pairing code $code has already been used.")
                }
                if (expiresAt in 1 until now) {
                    throw IllegalStateException("Pairing code $code has expired. Generate a fresh code on the Parent phone.")
                }

                val parentId = snapshot.getString("parentId")?.takeIf { it.isNotBlank() }
                    ?: PairingPayloadParser.extractParentId(rawCodeOrQr)
                    ?: throw IllegalStateException("Pairing record missing Parent ID")
                val parentPinHash = snapshot.getString("parentPinHash").orEmpty()

                val policy = ChildDevicePolicy(
                    childDeviceId = childDeviceId,
                    parentId = parentId,
                    deviceName = deviceName,
                    deviceManufacturer = hw.manufacturer,
                    deviceModel = hw.model,
                    productName = hw.productName,
                    androidVersion = hw.androidVersion,
                    phoneFinish = "",
                    devicePhotoBase64 = "",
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

                tx.set(deviceRef, buildInitialDeviceDocument(policy, now))
                tx.update(
                    codeRef,
                    mapOf(
                        "used" to true,
                        "claimedByDeviceId" to childDeviceId,
                        "claimedAt" to now
                    )
                )
                policy
            }.await()
        }

        policyDao.upsertPolicy(PolicyEntity.fromDomain(initialPolicy))
        preferences.setParentId(initialPolicy.parentId)
        preferences.setParentPinHash(initialPolicy.parentPinHash)
        preferences.setChildDeviceName(deviceName)
        preferences.setBootSecuritySettings(
            requirePinAfterBoot = initialPolicy.requirePinAfterBoot,
            blockPowerMenu = initialPolicy.blockPowerMenu
        )
        preferences.setChildPaired(true)
        initialPolicy
    }

    private fun buildInitialDeviceDocument(policy: ChildDevicePolicy, now: Long): Map<String, Any> {
        return mapOf(
            "childDeviceId" to policy.childDeviceId,
            "parentId" to policy.parentId,
            "deviceName" to policy.deviceName,
            "deviceManufacturer" to policy.deviceManufacturer,
            "deviceModel" to policy.deviceModel,
            "productName" to policy.productName,
            "androidVersion" to policy.androidVersion,
            "phoneFinish" to policy.phoneFinish,
            "devicePhotoBase64" to policy.devicePhotoBase64,
            "parentPinHash" to policy.parentPinHash,
            "reelsLimit" to policy.reelsLimit,
            "isDeviceLocked" to false,
            "studyModeEnabled" to false,
            "cutAllSocialInternet" to false,
            "blockedPackages" to emptyList<String>(),
            "internetBlockedPackages" to emptyList<String>(),
            "emergencyUnlockedUntilMs" to 0L,
            "dnsFilterEnabled" to true,
            "blockSocialWeb" to true,
            "blockAdultDomains" to true,
            "blockedDomains" to emptyList<String>(),
            "doomscrollGuardEnabled" to true,
            "mindfulBreakUntilMs" to 0L,
            "hideAppIcon" to false,
            "requirePinAfterBoot" to true,
            "blockPowerMenu" to true,
            "schedulesJson" to ScheduleCodec.encode(ScheduleRule.defaults()),
            "wellbeingScore" to 100,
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
    }

    fun observePairedDevices(parentId: String): Flow<List<ChildDeviceDashboardState>> = callbackFlow {
        val db = firestore()
        val cached = preferences.getCachedPairedDevices(parentId)
        trySend(cached)
        if (db == null || parentId.isBlank()) {
            awaitClose {}
            return@callbackFlow
        }

        val registration = db.collection(COLLECTION_DEVICES)
            .whereEqualTo("parentId", parentId)
            .addSnapshotListener { snapshots, error ->
                if (error != null || snapshots == null) return@addSnapshotListener
                val list = snapshots.documents.mapNotNull { doc ->
                    runCatching { parseDashboardState(doc) }.getOrNull()
                }
                    .sortedBy { it.policy.deviceName }
                if (list.isNotEmpty() || !snapshots.metadata.isFromCache) {
                    preferences.saveCachedPairedDevices(parentId, list)
                    trySend(list)
                }
            }
        awaitClose { registration.remove() }
    }

    fun observeChildPolicyEvents(childDeviceId: String): Flow<ChildPolicySyncEvent> = callbackFlow {
        val db = firestore()
        if (db == null || childDeviceId.isBlank()) {
            awaitClose {}
            return@callbackFlow
        }

        var registration: ListenerRegistration? = null
        val regLock = Any()

        fun attachListener() {
            synchronized(regLock) {
                if (!isActive) return
                registration?.remove()
                registration = db.collection(COLLECTION_DEVICES)
                    .document(childDeviceId)
                    .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                        if (error != null) {
                            synchronized(regLock) {
                                registration?.remove()
                                registration = null
                            }
                            launch {
                                delay(5_000L)
                                if (isActive) attachListener()
                            }
                            return@addSnapshotListener
                        }
                        if (snapshot == null) return@addSnapshotListener
                        val parsedPolicy = if (snapshot.exists()) runCatching { parsePolicy(snapshot) }.getOrNull() else null
                        val hasParentId = runCatching { !snapshot.getString("parentId").isNullOrBlank() }.getOrDefault(false)
                        val event = ChildRemoteSyncEvaluator.evaluateDocumentSnapshot(
                            exists = snapshot.exists(),
                            isFromCache = snapshot.metadata.isFromCache,
                            hasParentId = hasParentId,
                            parsedPolicy = parsedPolicy
                        ) ?: return@addSnapshotListener

                        if (event is ChildPolicySyncEvent.Updated) {
                            if (event.policy.parentPinHash.isNotBlank()) {
                                preferences.setParentPinHash(event.policy.parentPinHash)
                            }
                            if (event.policy.deviceName.isNotBlank()) {
                                preferences.setChildDeviceName(event.policy.deviceName)
                            }
                        }
                        trySend(event)
                    }
            }
        }

        val authJob = launch {
            val firebaseAuth = auth()
            if (firebaseAuth != null) {
                while (isActive && firebaseAuth.currentUser == null) {
                    val signedIn = runCatching { firebaseAuth.signInAnonymously().await() }.isSuccess
                    if (!signedIn) {
                        delay(5_000L)
                    }
                }
            }
            if (isActive) {
                attachListener()
            }
        }
        awaitClose {
            authJob.cancel()
            synchronized(regLock) {
                registration?.remove()
                registration = null
            }
        }
    }

    fun observeChildPolicy(childDeviceId: String): Flow<ChildDevicePolicy> =
        observeChildPolicyEvents(childDeviceId)
            .mapNotNull { (it as? ChildPolicySyncEvent.Updated)?.policy }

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

    suspend fun updateChildDeviceProfile(
        childDeviceId: String,
        deviceName: String,
        productName: String,
        phoneFinish: String,
        devicePhotoBase64: String
    ): Result<Unit> {
        val cleanName = deviceName.trim().ifBlank { "Child Phone" }
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "deviceName" to cleanName,
                "productName" to productName.trim(),
                "phoneFinish" to phoneFinish.trim(),
                "devicePhotoBase64" to devicePhotoBase64,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setDnsFilterConfig(
        childDeviceId: String,
        enabled: Boolean,
        blockSocialWeb: Boolean,
        blockAdultDomains: Boolean,
        blockedDomains: Set<String>
    ): Result<Unit> {
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "dnsFilterEnabled" to enabled,
                "blockSocialWeb" to blockSocialWeb,
                "blockAdultDomains" to blockAdultDomains,
                "blockedDomains" to blockedDomains.sorted(),
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setDoomscrollGuard(childDeviceId: String, enabled: Boolean): Result<Unit> {
        val fields = mutableMapOf<String, Any>(
            "doomscrollGuardEnabled" to enabled,
            "updatedAt" to System.currentTimeMillis()
        )
        if (!enabled) {
            fields["mindfulBreakUntilMs"] = 0L
        }
        return updateDeviceFields(childDeviceId, fields)
    }

    suspend fun saveSchedules(childDeviceId: String, schedules: List<ScheduleRule>): Result<Unit> {
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "schedulesJson" to ScheduleCodec.encode(schedules),
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setHideAppIcon(childDeviceId: String, hidden: Boolean): Result<Unit> {
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "hideAppIcon" to hidden,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setRequirePinAfterBoot(childDeviceId: String, enabled: Boolean): Result<Unit> {
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "requirePinAfterBoot" to enabled,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setBlockPowerMenu(childDeviceId: String, enabled: Boolean): Result<Unit> {
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "blockPowerMenu" to enabled,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    fun observeSecurityAlerts(childDeviceId: String): Flow<List<SecurityAlert>> = callbackFlow {
        trySend(emptyList())
        val db = firestore()
        if (db == null || childDeviceId.isBlank()) {
            awaitClose {}
            return@callbackFlow
        }
        val reg = db.collection(COLLECTION_DEVICES)
            .document(childDeviceId)
            .collection(SUBCOLLECTION_SECURITY_ALERTS)
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(30)
            .addSnapshotListener { snapshots, error ->
                if (error != null || snapshots == null) return@addSnapshotListener
                val list = snapshots.documents.mapNotNull { doc ->
                    runCatching {
                        val type = runCatching {
                            SecurityAlertType.valueOf(doc.getString("type") ?: SecurityAlertType.TAMPER_ATTEMPT.name)
                        }.getOrDefault(SecurityAlertType.TAMPER_ATTEMPT)
                        SecurityAlert(
                            id = doc.id,
                            type = type,
                            title = doc.getString("title") ?: "Security Event",
                            detail = doc.getString("detail").orEmpty(),
                            timestamp = doc.getLong("timestamp") ?: 0L
                        )
                    }.getOrNull()
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeBonusRequests(childDeviceId: String): Flow<List<BonusRequest>> = callbackFlow {
        trySend(emptyList())
        val db = firestore()
        if (db == null || childDeviceId.isBlank()) {
            awaitClose {}
            return@callbackFlow
        }
        val reg = db.collection(COLLECTION_DEVICES)
            .document(childDeviceId)
            .collection(SUBCOLLECTION_BONUS_REQUESTS)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(15)
            .addSnapshotListener { snapshots, error ->
                if (error != null || snapshots == null) return@addSnapshotListener
                val list = snapshots.documents.mapNotNull { doc ->
                    runCatching {
                        val status = runCatching {
                            BonusRequestStatus.valueOf(doc.getString("status") ?: BonusRequestStatus.PENDING.name)
                        }.getOrDefault(BonusRequestStatus.PENDING)
                        BonusRequest(
                            id = doc.id,
                            childDeviceId = doc.getString("childDeviceId") ?: childDeviceId,
                            requestedReels = (doc.getLong("requestedReels") ?: 15L).toInt(),
                            reason = doc.getString("reason").orEmpty(),
                            status = status,
                            createdAt = doc.getLong("createdAt") ?: 0L
                        )
                    }.getOrNull()
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    suspend fun submitBonusRequest(
        childDeviceId: String,
        requestedReels: Int = 15,
        reason: String = "Extra Reels requested"
    ): Result<Unit> = runCatching {
        if (!preferences.isChildPaired()) return@runCatching
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val now = System.currentTimeMillis()
        withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
            db.collection(COLLECTION_DEVICES)
                .document(childDeviceId)
                .collection(SUBCOLLECTION_BONUS_REQUESTS)
                .add(
                    mapOf(
                        "childDeviceId" to childDeviceId,
                        "requestedReels" to requestedReels,
                        "reason" to reason,
                        "status" to BonusRequestStatus.PENDING.name,
                        "createdAt" to now
                    )
                )
                .await()
        }
    }

    suspend fun respondToBonusRequest(
        childDeviceId: String,
        request: BonusRequest,
        approved: Boolean,
        currentReelsLimit: Int
    ): Result<Unit> = runCatching {
        require(childDeviceId.isNotBlank() && request.id.isNotBlank()) { "Invalid bonus request" }
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val now = System.currentTimeMillis()
        val newStatus = if (approved) BonusRequestStatus.APPROVED else BonusRequestStatus.DECLINED
        withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
            db.collection(COLLECTION_DEVICES)
                .document(childDeviceId)
                .collection(SUBCOLLECTION_BONUS_REQUESTS)
                .document(request.id)
                .update(
                    mapOf(
                        "status" to newStatus.name,
                        "resolvedAt" to now
                    )
                )
                .await()

            if (approved) {
                val newLimit = (currentReelsLimit + request.requestedReels).coerceIn(1, 500)
                updateDeviceFields(
                    childDeviceId,
                    mapOf(
                        "reelsLimit" to newLimit,
                        "updatedAt" to now
                    )
                ).getOrThrow()
            }
        }
    }

    fun observeSevenDayLogs(childDeviceId: String): Flow<List<DailyLogPoint>> = callbackFlow {
        trySend(emptyList())
        val db = firestore()
        if (db == null || childDeviceId.isBlank()) {
            awaitClose {}
            return@callbackFlow
        }
        val reg = db.collection(COLLECTION_DEVICES)
            .document(childDeviceId)
            .collection(SUBCOLLECTION_DAILY_LOGS)
            .orderBy("date", Query.Direction.DESCENDING)
            .limit(7)
            .addSnapshotListener { snapshots, error ->
                if (error != null || snapshots == null) return@addSnapshotListener
                val points = snapshots.documents.mapNotNull { doc ->
                    runCatching {
                        val date = doc.getString("date") ?: doc.id
                        DailyLogPoint(
                            date = date,
                            dailyReelsCount = (doc.getLong("dailyReelsCount") ?: 0L).toInt(),
                            totalScreenTimeMs = doc.getLong("totalScreenTimeMs") ?: 0L,
                            wellbeingScore = (doc.getLong("wellbeingScore") ?: 100L).toInt()
                        )
                    }.getOrNull()
                }.sortedBy { it.date }
                trySend(points)
            }
        awaitClose { reg.remove() }
    }

    suspend fun pushSecurityAlert(childDeviceId: String, alert: SecurityAlert) {
        val db = firestore()
        val ts = if (alert.timestamp > 0L) alert.timestamp else System.currentTimeMillis()
        if (db == null || childDeviceId.isBlank()) return
        val sent = runCatching {
            withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
                db.collection(COLLECTION_DEVICES)
                    .document(childDeviceId)
                    .collection(SUBCOLLECTION_SECURITY_ALERTS)
                    .add(
                        mapOf(
                            "type" to alert.type.name,
                            "title" to alert.title,
                            "detail" to alert.detail,
                            "timestamp" to ts
                        )
                    )
                    .await()
            }
        }.isSuccess
        if (!sent) {
            val payload = JSONObject().apply {
                put("type", alert.type.name)
                put("title", alert.title)
                put("detail", alert.detail)
                put("timestamp", ts)
            }.toString()
            pendingSyncEventDao.insert(
                PendingSyncEventEntity(
                    eventType = EVENT_SECURITY_ALERT,
                    payloadJson = payload,
                    createdAt = ts
                )
            )
        }
    }

    suspend fun pushChildTelemetry(
        childDeviceId: String,
        dateKey: String,
        dailyUsage: DailyUsageEntity,
        reelsLimit: Int = 100,
        networkStats: List<AppNetworkStats>,
        batteryLevel: Int,
        isCharging: Boolean,
        activeAppPackage: String,
        activeAppName: String,
        extraAppUsageMs: Map<String, Long> = emptyMap()
    ): Result<Unit> = runCatching {
        if (!preferences.isChildPaired()) return@runCatching
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val now = System.currentTimeMillis()
        val socialUsageMap = dailyUsage.socialUsageMap().toMutableMap().apply {
            for ((pkg, ms) in extraAppUsageMs) {
                val existing = this[pkg] ?: 0L
                if (ms > existing) {
                    this[pkg] = ms
                }
            }
        }
        val wellbeingScore = WellbeingScorer.computeScore(
            dailyReelsCount = dailyUsage.dailyReelsCount,
            reelsLimit = reelsLimit,
            totalScreenTimeMs = dailyUsage.totalScreenTimeMs,
            doomscrollBurstsToday = dailyUsage.doomscrollBursts
        )
        val serializedNetwork = networkStats.take(50).map { item ->
            mapOf(
                "packageName" to item.packageName,
                "appName" to item.appName,
                "wifiBytes" to item.wifiBytes,
                "mobileBytes" to item.mobileBytes,
                "isSocialApp" to item.isSocialApp
            )
        }

        val hw = preferences.readDeviceHardwareSnapshot()
        val summaryUpdate = mutableMapOf<String, Any>(
            "currentDateKey" to dateKey,
            "dailyReelsCount" to dailyUsage.dailyReelsCount,
            "totalScreenTimeMs" to dailyUsage.totalScreenTimeMs,
            "doomscrollBursts" to dailyUsage.doomscrollBursts,
            "wellbeingScore" to wellbeingScore,
            "socialAppUsageMs" to socialUsageMap,
            "networkStats" to serializedNetwork,
            "activeAppPackage" to activeAppPackage,
            "activeAppName" to activeAppName,
            "lastTelemetryAt" to now
        )
        if (batteryLevel in 0..100) {
            summaryUpdate["batteryLevel"] = batteryLevel
            summaryUpdate["isCharging"] = isCharging
        }
        if (hw.manufacturer.isNotBlank()) summaryUpdate["deviceManufacturer"] = hw.manufacturer
        if (hw.model.isNotBlank()) summaryUpdate["deviceModel"] = hw.model
        if (hw.androidVersion.isNotBlank()) summaryUpdate["androidVersion"] = hw.androidVersion

        // Update (rather than merge-set) with bounded timeout so offline writes don't hang telemetry
        withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
            db.collection(COLLECTION_DEVICES)
                .document(childDeviceId)
                .update(summaryUpdate)
                .await()

            val logPayload = mapOf(
                "date" to dateKey,
                "dailyReelsCount" to dailyUsage.dailyReelsCount,
                "totalScreenTimeMs" to dailyUsage.totalScreenTimeMs,
                "doomscrollBursts" to dailyUsage.doomscrollBursts,
                "wellbeingScore" to wellbeingScore,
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
        }

        dailyUsageDao.markSyncedIfUnchanged(dateKey, dailyUsage.dailyReelsCount, dailyUsage.doomscrollBursts)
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
        pushSecurityAlert(
            childDeviceId = childDeviceId,
            alert = SecurityAlert(
                type = SecurityAlertType.TAMPER_ATTEMPT,
                title = "Settings Tamper Blocked",
                detail = "$detail ($packageName)",
                timestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun flushPendingEvents(childDeviceId: String) {
        val db = firestore() ?: return
        if (childDeviceId.isBlank() || !preferences.isChildPaired()) return
        val policyReelsLimit = policyDao.getPolicy()?.reelsLimit ?: 100

        // Flush unsynced daily usage history docs first
        val unsyncedDays = dailyUsageDao.getUnsyncedEntries()
        for (entry in unsyncedDays) {
            if (!preferences.isChildPaired()) break
            val networkList = networkUsageDao.getByDate(entry.date).map { it.toDomain() }
            val score = WellbeingScorer.computeScore(
                dailyReelsCount = entry.dailyReelsCount,
                reelsLimit = policyReelsLimit,
                totalScreenTimeMs = entry.totalScreenTimeMs,
                doomscrollBurstsToday = entry.doomscrollBursts
            )
            val payload = mapOf(
                "date" to entry.date,
                "dailyReelsCount" to entry.dailyReelsCount,
                "totalScreenTimeMs" to entry.totalScreenTimeMs,
                "doomscrollBursts" to entry.doomscrollBursts,
                "wellbeingScore" to score,
                "socialAppUsageMs" to entry.socialUsageMap(),
                "networkStats" to networkList.take(50).map { item ->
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
            val result = runCatching {
                withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
                    val parentDoc = db.collection(COLLECTION_DEVICES).document(childDeviceId).get().await()
                    if (!parentDoc.exists()) throw IllegalStateException("UNLINKED")
                    parentDoc.reference
                        .collection(SUBCOLLECTION_DAILY_LOGS)
                        .document(entry.date)
                        .set(payload, SetOptions.merge())
                        .await()
                }
            }
            if (result.isSuccess) {
                dailyUsageDao.markSyncedIfUnchanged(entry.date, entry.dailyReelsCount, entry.doomscrollBursts)
                networkUsageDao.markDateSynced(entry.date)
            } else if (result.exceptionOrNull()?.message == "UNLINKED") {
                return
            }
        }

        // Flush queued command/alert events
        val events = pendingSyncEventDao.getAll()
        val nowMs = System.currentTimeMillis()
        for (event in events) {
            if (!preferences.isChildPaired()) break
            val json = runCatching { JSONObject(event.payloadJson) }.getOrNull()
            if (json == null) {
                pendingSyncEventDao.deleteById(event.id)
                continue
            }
            val result = runCatching {
                withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
                    when (event.eventType) {
                        EVENT_EMERGENCY_UNLOCK -> {
                            val until = json.optLong("unlockedUntilMs", 0L)
                            if (until > nowMs) {
                                db.collection(COLLECTION_DEVICES)
                                    .document(childDeviceId)
                                    .update(
                                        mapOf(
                                            "isDeviceLocked" to false,
                                            "emergencyUnlockedUntilMs" to until,
                                            "updatedAt" to System.currentTimeMillis()
                                        )
                                    )
                                    .await()
                            }
                        }
                        EVENT_TAMPER_ALERT -> {
                            db.collection(COLLECTION_DEVICES)
                                .document(childDeviceId)
                                .collection(SUBCOLLECTION_SECURITY_ALERTS)
                                .add(
                                    mapOf(
                                        "type" to SecurityAlertType.TAMPER_ATTEMPT.name,
                                        "title" to "Settings Tamper Blocked",
                                        "detail" to json.optString("detail"),
                                        "timestamp" to json.optLong("timestamp", event.createdAt)
                                    )
                                )
                                .await()
                        }
                        EVENT_SECURITY_ALERT -> {
                            db.collection(COLLECTION_DEVICES)
                                .document(childDeviceId)
                                .collection(SUBCOLLECTION_SECURITY_ALERTS)
                                .add(
                                    mapOf(
                                        "type" to json.optString("type", SecurityAlertType.TAMPER_ATTEMPT.name),
                                        "title" to json.optString("title", "Security Event"),
                                        "detail" to json.optString("detail"),
                                        "timestamp" to json.optLong("timestamp", event.createdAt)
                                    )
                                )
                                .await()
                        }
                        else -> Unit
                    }
                }
            }
            val err = result.exceptionOrNull()
            val isNotFound = (err as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.NOT_FOUND
            if (result.isSuccess || isNotFound) {
                pendingSyncEventDao.deleteById(event.id)
            }
        }
    }

    private suspend fun updateDeviceFields(childDeviceId: String, fields: Map<String, Any>): Result<Unit> = runCatching {
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
            db.collection(COLLECTION_DEVICES)
                .document(childDeviceId)
                .update(fields)
                .await()
        }
    }

    private fun parsePolicy(doc: DocumentSnapshot): ChildDevicePolicy? {
        val childId = doc.getString("childDeviceId") ?: doc.id
        val parentId = doc.getString("parentId")?.takeIf { it.isNotBlank() } ?: return null
        val blockedList = (doc.get("blockedPackages") as? List<*>)
            ?.mapNotNull { it as? String }?.toSet() ?: emptySet()
        val internetBlockedList = (doc.get("internetBlockedPackages") as? List<*>)
            ?.mapNotNull { it as? String }?.toSet() ?: emptySet()
        val blockedDomainsList = (doc.get("blockedDomains") as? List<*>)
            ?.mapNotNull { it as? String }?.toSet() ?: emptySet()
        val schedulesJson = doc.getString("schedulesJson").orEmpty()

        return ChildDevicePolicy(
            childDeviceId = childId,
            parentId = parentId,
            deviceName = doc.getString("deviceName") ?: "Child Device",
            deviceManufacturer = doc.getString("deviceManufacturer").orEmpty(),
            deviceModel = doc.getString("deviceModel").orEmpty(),
            productName = doc.getString("productName").orEmpty(),
            androidVersion = doc.getString("androidVersion").orEmpty(),
            phoneFinish = doc.getString("phoneFinish").orEmpty(),
            devicePhotoBase64 = doc.getString("devicePhotoBase64").orEmpty(),
            parentPinHash = doc.getString("parentPinHash").orEmpty(),
            reelsLimit = (doc.getLong("reelsLimit") ?: 100L).toInt().coerceIn(1, 500),
            isDeviceLocked = doc.getBoolean("isDeviceLocked") ?: false,
            studyModeEnabled = doc.getBoolean("studyModeEnabled") ?: false,
            cutAllSocialInternet = doc.getBoolean("cutAllSocialInternet") ?: false,
            blockedPackages = blockedList,
            internetBlockedPackages = internetBlockedList,
            emergencyUnlockedUntilMs = doc.getLong("emergencyUnlockedUntilMs") ?: 0L,
            dnsFilterEnabled = doc.getBoolean("dnsFilterEnabled") ?: true,
            blockSocialWeb = doc.getBoolean("blockSocialWeb") ?: true,
            blockAdultDomains = doc.getBoolean("blockAdultDomains") ?: true,
            blockedDomains = blockedDomainsList,
            doomscrollGuardEnabled = doc.getBoolean("doomscrollGuardEnabled") ?: true,
            mindfulBreakUntilMs = doc.getLong("mindfulBreakUntilMs") ?: 0L,
            hideAppIcon = doc.getBoolean("hideAppIcon") ?: false,
            requirePinAfterBoot = doc.getBoolean("requirePinAfterBoot") ?: true,
            blockPowerMenu = doc.getBoolean("blockPowerMenu") ?: true,
            schedules = ScheduleCodec.decode(schedulesJson),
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
            if (isToday && rawSocialMap != null) {
                for ((k, v) in rawSocialMap) {
                    val pkg = k as? String ?: continue
                    val value = (v as? Number)?.toLong() ?: 0L
                    put(pkg, value)
                }
            }
            for (app in SocialApp.entries) {
                if (!containsKey(app.primaryPackage)) {
                    put(app.primaryPackage, 0L)
                }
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

        val bursts = if (isToday) (doc.getLong("doomscrollBursts") ?: 0L).toInt() else 0
        val wellbeingScore = if (isToday) {
            (doc.getLong("wellbeingScore") ?: WellbeingScorer.computeScore(
                dailyReelsCount = reelsCount,
                reelsLimit = policy.reelsLimit,
                totalScreenTimeMs = totalScreenTime,
                doomscrollBurstsToday = bursts
            ).toLong()).toInt()
        } else {
            100
        }

        return ChildDeviceDashboardState(
            policy = policy,
            presence = presence,
            dailyReelsCount = reelsCount,
            totalScreenTimeMs = totalScreenTime,
            socialAppUsageMs = socialUsage,
            appNetworkStats = networkStats,
            wellbeingScore = wellbeingScore,
            lastTelemetryAt = doc.getLong("lastTelemetryAt") ?: 0L
        )
    }

    companion object {
        private const val COLLECTION_USERS = "users"
        private const val COLLECTION_DEVICES = "devices"
        private const val COLLECTION_PAIRING_CODES = "pairing_codes"
        private const val SUBCOLLECTION_DAILY_LOGS = "daily_logs"
        private const val SUBCOLLECTION_TAMPER_ALERTS = "tamper_alerts"
        private const val SUBCOLLECTION_SECURITY_ALERTS = "security_alerts"
        private const val SUBCOLLECTION_BONUS_REQUESTS = "bonus_requests"

        private const val EVENT_EMERGENCY_UNLOCK = "EMERGENCY_UNLOCK"
        private const val EVENT_TAMPER_ALERT = "TAMPER_ALERT"
        private const val EVENT_SECURITY_ALERT = "SECURITY_ALERT"
        private const val PAIRING_CODE_TTL_MS = 15 * 60_000L
        private const val FIRESTORE_WRITE_TIMEOUT_MS = 4_500L
    }
}

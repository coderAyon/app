package com.example.app.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.app.data.local.AppNetworkUsageDao
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.DailyUsageDao
import com.example.app.data.local.DailyUsageEntity
import com.example.app.data.local.PendingSyncEventDao
import com.example.app.data.local.PendingSyncEventEntity
import com.example.app.data.local.PolicyDao
import com.example.app.data.local.PolicyEntity
import com.example.app.data.local.ScheduleCodec
import com.example.app.data.local.SecureAccountVault
import com.example.app.domain.model.AppNetworkStats
import com.example.app.domain.model.SavedParentAccount
import com.example.app.domain.model.BonusRequest
import com.example.app.domain.model.BonusRequestStatus
import com.example.app.domain.model.BonusRequestType
import com.example.app.domain.model.ChildDeviceCatalogEntry
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.InstalledAppInventory
import com.example.app.domain.model.DoomscrollLimit
import com.example.app.domain.model.PrayerReminderSettings
import com.example.app.domain.model.ChildPolicySyncEvent
import com.example.app.domain.model.ChildPresence
import com.example.app.domain.model.ChildRemoteSyncEvaluator
import com.example.app.domain.model.ChildTelemetryGate
import com.example.app.domain.model.DailyLogPoint
import com.example.app.domain.model.HideAppMode
import com.example.app.domain.model.InvitePreview
import com.example.app.domain.model.PairingCodeSession
import com.example.app.domain.model.PairingPayloadParser
import com.example.app.domain.model.PinHasher
import com.example.app.domain.model.ScheduleRule
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.domain.model.WellbeingScorer
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val pendingSyncEventDao: PendingSyncEventDao,
    private val context: Context? = null
) {
    private val secureRandom = SecureRandom()
    private val flushMutex = Mutex()

    private fun auth(): FirebaseAuth? = runCatching { FirebaseAuth.getInstance() }.getOrNull()
    private fun firestore(): FirebaseFirestore? = runCatching { FirebaseFirestore.getInstance() }.getOrNull()

    fun isOnline(): Boolean {
        val ctx = context ?: return true
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun currentAuthUid(): String? = auth()?.currentUser?.takeIf { !it.isAnonymous }?.uid

    fun currentParentId(): String = currentAuthUid() ?: preferences.getParentId()

    suspend fun signInParent(email: String, password: String): Result<Pair<String, String>> = runCatching {
        val firebaseAuth = auth() ?: error("Firebase Auth is not initialized")
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val result = firebaseAuth.signInWithEmailAndPassword(email.trim(), password).await()
        val uid = result.user?.uid ?: error("Sign-in succeeded without user ID")
        val userRef = db.collection(COLLECTION_USERS).document(uid)
        val userDoc = runCatching {
            withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
                userRef.get(Source.SERVER).await()
            }
        }.getOrElse {
            val cached = runCatching { userRef.get(Source.CACHE).await() }.getOrNull()
            if (cached != null && cached.exists()) cached else throw it
        }
        val pinHash = userDoc.getString("parentPinHash").orEmpty()
        val nickname = userDoc.getString("parentNickname").orEmpty()
        val avatarBase64 = userDoc.getString("parentAvatarBase64").orEmpty()
        preferences.setParentId(uid)
        preferences.setParentEmail(email.trim())
        preferences.setParentNickname(nickname)
        preferences.setParentAvatarBase64(avatarBase64)
        preferences.setParentPinHash(pinHash)
        preferences.saveParentAccountFromSession(
            uid = uid,
            email = email.trim(),
            nickname = nickname,
            avatarBase64 = avatarBase64,
            encryptedPassword = SecureAccountVault.encrypt(password)
        )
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
        preferences.saveParentAccountFromSession(
            uid = uid,
            email = email.trim(),
            nickname = cleanNickname,
            avatarBase64 = avatarBase64,
            encryptedPassword = SecureAccountVault.encrypt(password)
        )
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
        preferences.updateSavedParentAccountProfile(
            uid = parentId,
            email = preferences.getParentEmail(),
            nickname = cleanNickname,
            avatarBase64 = avatarBase64
        )
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val now = System.currentTimeMillis()
        withTimeout(12_000L) {
            db.collection(COLLECTION_USERS).document(parentId)
                .set(
                    mapOf(
                        "parentNickname" to cleanNickname,
                        "parentAvatarBase64" to avatarBase64,
                        "updatedAt" to now
                    ),
                    SetOptions.merge()
                )
                .await()

            val pairedDevices = db.collection(COLLECTION_DEVICES)
                .whereEqualTo("parentId", parentId)
                .get()
                .await()
            for (doc in pairedDevices.documents) {
                runCatching {
                    doc.reference.update(
                        mapOf(
                            "parentNickname" to cleanNickname,
                            "parentAvatarBase64" to avatarBase64,
                            "updatedAt" to now
                        )
                    ).await()
                }
            }
        }
    }

    suspend fun saveParentPin(parentId: String, pin: String): Result<String> = runCatching {
        require(PinHasher.isValidPinFormat(pin)) { "Parent PIN must be 4 digits" }
        require(parentId.isNotBlank()) { "Parent account required" }
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val pinHash = PinHasher.hashPin(pin, parentId)
        val now = System.currentTimeMillis()
        val userUpdate = mutableMapOf<String, Any>(
            "parentPinHash" to pinHash,
            "updatedAt" to now
        )
        preferences.getParentEmail().takeIf { it.isNotBlank() }?.let { userUpdate["email"] = it }
        preferences.getParentNickname().takeIf { it.isNotBlank() }?.let { userUpdate["parentNickname"] = it }

        withTimeout(8_000L) {
            db.collection(COLLECTION_USERS).document(parentId)
                .set(userUpdate, SetOptions.merge())
                .await()
        }
        preferences.setParentPinHash(pinHash)

        runCatching {
            withTimeout(8_000L) {
                val pairedDevices = db.collection(COLLECTION_DEVICES)
                    .whereEqualTo("parentId", parentId)
                    .get()
                    .await()
                for (doc in pairedDevices.documents) {
                    runCatching {
                        doc.reference.update(
                            mapOf(
                                "parentPinHash" to pinHash,
                                "updatedAt" to now
                            )
                        ).await()
                    }
                }
            }
        }
        pinHash
    }

    suspend fun fetchParentPinHashResult(parentId: String): Result<String?> {
        if (parentId.isBlank()) return Result.success(null)
        val db = firestore() ?: return Result.failure(IllegalStateException("Cloud Firestore unavailable"))
        return withTimeoutOrNull(5_000L) {
            runCatching {
                db.collection(COLLECTION_USERS).document(parentId).get().await()
                    .getString("parentPinHash")
                    ?.takeIf { it.isNotBlank() }
            }
        } ?: Result.failure(IllegalStateException("Timed out verifying Parent PIN"))
    }

    suspend fun fetchParentPinHash(parentId: String): String? =
        fetchParentPinHashResult(parentId).getOrNull()

    suspend fun pullParentProfileFromCloudIfAvailable(parentId: String): Pair<String, String> {
        if (parentId.isBlank()) {
            return preferences.getEffectiveParentDisplayName() to preferences.getParentAvatarBase64()
        }
        val db = firestore() ?: return preferences.getEffectiveParentDisplayName() to preferences.getParentAvatarBase64()
        val userDoc = withTimeoutOrNull(5_000L) {
            runCatching { db.collection(COLLECTION_USERS).document(parentId).get(Source.SERVER).await() }.getOrNull()
                ?: runCatching { db.collection(COLLECTION_USERS).document(parentId).get(Source.CACHE).await() }.getOrNull()
        }
        val cloudNick = userDoc?.getString("parentNickname")?.trim().orEmpty()
        val cloudAvatar = userDoc?.getString("parentAvatarBase64")?.trim().orEmpty()
        val docExists = userDoc != null && userDoc.exists()
        val finalNick = cloudNick.ifBlank { preferences.getParentNickname() }
        val finalAvatar = if (docExists) cloudAvatar else preferences.getParentAvatarBase64()
        if (cloudNick.isNotBlank()) preferences.setParentNickname(cloudNick)
        if (docExists) {
            preferences.setParentAvatarBase64(cloudAvatar)
        }
        val resolvedEmail = preferences.getParentEmail()
        if (docExists || cloudNick.isNotBlank()) {
            preferences.updateSavedParentAccountProfile(
                uid = parentId,
                email = resolvedEmail,
                nickname = finalNick.ifBlank { preferences.getEffectiveParentDisplayName() },
                avatarBase64 = finalAvatar
            )
        }
        return finalNick.ifBlank { preferences.getEffectiveParentDisplayName() } to finalAvatar
    }

    suspend fun syncParentProfileToPairedDevices(
        parentId: String,
        nickname: String,
        avatarBase64: String
    ): Result<Unit> = runCatching {
        if (parentId.isBlank()) return@runCatching
        val db = firestore() ?: return@runCatching
        val cleanNick = nickname.trim().ifBlank { preferences.getEffectiveParentDisplayName() }
        val now = System.currentTimeMillis()
        withTimeout(10_000L) {
            val pairedDevices = db.collection(COLLECTION_DEVICES)
                .whereEqualTo("parentId", parentId)
                .get()
                .await()
            for (doc in pairedDevices.documents) {
                runCatching {
                    doc.reference.update(
                        mapOf(
                            "parentNickname" to cleanNick,
                            "parentAvatarBase64" to avatarBase64,
                            "updatedAt" to now
                        )
                    ).await()
                }
            }
        }
    }

    suspend fun verifyPasswordAndResetParentPin(
        emailInput: String,
        password: String,
        newPin: String
    ): Result<Pair<String, String>> = runCatching {
        require(PinHasher.isValidPinFormat(newPin)) { "New PIN must be 4 digits" }
        require(password.length >= 6) { "Enter your account password (at least 6 characters)" }
        val firebaseAuth = auth() ?: error("Firebase Auth is not initialized")
        val targetEmail = emailInput.trim().ifBlank { preferences.getParentEmail().trim() }
        require(targetEmail.isNotBlank()) { "Account email is required to verify your identity" }

        val currentUser = firebaseAuth.currentUser
        if (currentUser != null &&
            !currentUser.email.isNullOrBlank() &&
            !currentUser.email.equals(targetEmail, ignoreCase = true)
        ) {
            error("Signed in as ${currentUser.email}. Enter your active account email or switch account.")
        }
        val uid = if (currentUser != null &&
            currentUser.email.equals(targetEmail, ignoreCase = true)
        ) {
            val cred = EmailAuthProvider.getCredential(targetEmail, password)
            withTimeout(10_000L) {
                currentUser.reauthenticate(cred).await()
            }
            currentUser.uid
        } else {
            val authRes = withTimeout(10_000L) {
                firebaseAuth.signInWithEmailAndPassword(targetEmail, password).await()
            }
            authRes.user?.uid ?: error("Verification succeeded without user ID")
        }

        preferences.setParentId(uid)
        preferences.setParentEmail(targetEmail)
        val pinHash = saveParentPin(uid, newPin).getOrThrow()
        pullParentProfileFromCloudIfAvailable(uid)
        preferences.saveParentAccountFromSession(
            uid = uid,
            email = targetEmail,
            nickname = preferences.getEffectiveParentDisplayName(),
            avatarBase64 = preferences.getParentAvatarBase64(),
            encryptedPassword = SecureAccountVault.encrypt(password)
        )
        uid to pinHash
    }

    suspend fun resetParentPinAfterDeviceVerification(newPin: String): Result<Pair<String, String>> = runCatching {
        require(PinHasher.isValidPinFormat(newPin)) { "New PIN must be 4 digits" }
        val uid = currentAuthUid() ?: preferences.getParentId()
        require(uid.isNotBlank()) { "Parent account is not signed in" }
        val pinHash = saveParentPin(uid, newPin).getOrThrow()
        uid to pinHash
    }

    suspend fun sendPasswordResetEmail(emailInput: String): Result<String> = runCatching {
        val targetEmail = emailInput.trim().ifBlank { preferences.getParentEmail().trim() }
        require(targetEmail.isNotBlank() && targetEmail.contains("@")) {
            "Enter a valid email address"
        }
        if (!isOnline()) {
            error("Internet offline. Connect to internet to send reset email.")
        }
        val firebaseAuth = auth() ?: error("Firebase Auth is not initialized")
        withTimeout(10_000L) {
            firebaseAuth.sendPasswordResetEmail(targetEmail).await()
        }
        targetEmail
    }

    sealed class SavedAccountSignInResult {
        data class SignedIn(val uid: String, val pinHash: String) : SavedAccountSignInResult()
        data class NeedsPassword(
            val account: SavedParentAccount,
            val message: String? = null
        ) : SavedAccountSignInResult()
    }

    suspend fun signInWithSavedAccount(account: SavedParentAccount): Result<SavedAccountSignInResult> = runCatching {
        val currentUser = auth()?.currentUser
        if (currentUser != null && !currentUser.isAnonymous &&
            ((account.uid.isNotBlank() && currentUser.uid == account.uid) ||
                (account.email.isNotBlank() && currentUser.email.equals(account.email, ignoreCase = true)))
        ) {
            val uid = currentUser.uid
            val email = currentUser.email?.trim().orEmpty().ifBlank { account.email }
            preferences.setParentId(uid)
            preferences.setParentEmail(email)
            preferences.setParentNickname(account.displayName)
            preferences.setParentAvatarBase64(account.avatarBase64)
            val pinHash = fetchParentPinHashResult(uid).getOrNull().orEmpty()
                .ifBlank { preferences.getParentPinHash() }
            if (pinHash.isNotBlank()) {
                preferences.setParentPinHash(pinHash)
            }
            val (finalNick, finalAvatar) = runCatching {
                pullParentProfileFromCloudIfAvailable(uid)
            }.getOrDefault(account.displayName to account.avatarBase64)
            preferences.saveParentAccountFromSession(
                uid = uid,
                email = email,
                nickname = finalNick,
                avatarBase64 = finalAvatar,
                encryptedPassword = account.encryptedPassword
            )
            return@runCatching SavedAccountSignInResult.SignedIn(uid, pinHash)
        }

        val decryptedPassword = SecureAccountVault.decrypt(account.encryptedPassword)
        if (decryptedPassword.isBlank()) {
            return@runCatching SavedAccountSignInResult.NeedsPassword(
                account = account,
                message = "Enter your password once to enable 1-tap sign-in for ${account.displayName}."
            )
        }

        try {
            val (uid, pinHash) = signInParent(account.email, decryptedPassword).getOrThrow()
            SavedAccountSignInResult.SignedIn(uid, pinHash)
        } catch (authErr: FirebaseAuthInvalidCredentialsException) {
            preferences.clearSavedParentAccountCredential(account.uid.ifBlank { account.email })
            SavedAccountSignInResult.NeedsPassword(
                account = account,
                message = "Saved password expired or changed. Enter your password once to continue as ${account.displayName}."
            )
        } catch (userErr: FirebaseAuthInvalidUserException) {
            preferences.clearSavedParentAccountCredential(account.uid.ifBlank { account.email })
            SavedAccountSignInResult.NeedsPassword(
                account = account,
                message = "Enter your password to sign in as ${account.displayName}."
            )
        }
    }

    fun signOutParent(switchRoleToUnassigned: Boolean = true) {
        runCatching { auth()?.signOut() }
        preferences.clearParentSession(switchRoleToUnassigned = switchRoleToUnassigned)
    }

    suspend fun generatePairingSession(
        parentId: String,
        pinHash: String,
        relinkTarget: ChildDeviceCatalogEntry? = null
    ): Result<PairingCodeSession> = runCatching {
        require(parentId.isNotBlank()) { "Parent account required" }
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val now = System.currentTimeMillis()
        val expiresAt = now + PAIRING_CODE_TTL_MS
        val linkKey = newInviteLinkKey()
        var finalCode = ""

        val (effectiveNickname, effectiveAvatar) = if (
            preferences.getParentAvatarBase64().isBlank() || preferences.getParentNickname().isBlank()
        ) {
            pullParentProfileFromCloudIfAvailable(parentId)
        } else {
            preferences.getEffectiveParentDisplayName() to preferences.getParentAvatarBase64()
        }

        try {
            withTimeout(12_000L) {
                repeat(4) { attempt ->
                    val candidate = String.format(Locale.US, "%06d", secureRandom.nextInt(1_000_000))
                    val docRef = db.collection(COLLECTION_PAIRING_CODES).document(candidate)
                    val claimed = db.runTransaction { tx ->
                        val existing = tx.get(docRef)
                        val existingUsed = existing.getBoolean("used") ?: false
                        val existingExpiresAt = existing.getLong("expiresAt") ?: 0L
                        val activeCollision = existing.exists() &&
                            !existingUsed &&
                            (existingExpiresAt == 0L || existingExpiresAt > now) &&
                            attempt < 3
                        if (activeCollision) {
                            false
                        } else {
                            val payload = LinkedHashMap<String, Any>(
                                mapOf(
                                    "code" to candidate,
                                    "parentId" to parentId,
                                    "parentPinHash" to pinHash,
                                    "parentNickname" to effectiveNickname,
                                    "parentAvatarBase64" to effectiveAvatar,
                                    "createdAt" to now,
                                    "expiresAt" to expiresAt,
                                    "used" to false,
                                    "claimedByDeviceId" to "",
                                    "linkKey" to linkKey
                                )
                            )
                            if (relinkTarget != null) {
                                payload["relinkCatalogDeviceId"] = relinkTarget.childDeviceId
                                payload["relinkDeviceName"] = relinkTarget.deviceName
                                payload["relinkPhoneFinish"] = relinkTarget.phoneFinish
                                payload["relinkDevicePhotoBase64"] = relinkTarget.devicePhotoBase64
                                payload["relinkReelsLimit"] = relinkTarget.reelsLimit
                                payload["relinkPerAppReelsLimits"] = relinkTarget.perAppReelsLimits
                                payload["relinkPerAppTimeLimitsMinutes"] = relinkTarget.perAppTimeLimitsMinutes
                                payload["relinkBlockedPackages"] = relinkTarget.blockedPackages.toList()
                                payload["relinkInternetBlockedPackages"] = relinkTarget.internetBlockedPackages.toList()
                                payload["relinkBlockedDomains"] = relinkTarget.blockedDomains.toList()
                                payload["relinkStudyModeBlockedPackages"] = relinkTarget.studyModeBlockedPackages.toList()
                                payload["relinkCutSocialInternetPackages"] = relinkTarget.cutSocialInternetPackages.toList()
                                payload["relinkDnsFilterEnabled"] = relinkTarget.dnsFilterEnabled
                                payload["relinkBlockSocialWeb"] = relinkTarget.blockSocialWeb
                                payload["relinkBlockAdultDomains"] = relinkTarget.blockAdultDomains
                                payload["relinkHideAppMode"] = relinkTarget.hideAppMode.name
                                payload["relinkDoomscrollGuardEnabled"] = relinkTarget.doomscrollGuardEnabled
                                payload["relinkDoomscrollReelsThreshold"] = relinkTarget.doomscrollReelsThreshold
                                payload["relinkPrayerRemindersConfig"] = relinkTarget.prayerReminders.encode()
                                payload["relinkYoutubeStudyModeEnabled"] = relinkTarget.youtubeStudyModeEnabled
                                payload["relinkBrowserStudyModeEnabled"] = relinkTarget.browserStudyModeEnabled
                                payload["relinkExamModeEnabled"] = relinkTarget.examModeEnabled
                                payload["relinkExamDateMs"] = relinkTarget.examDateMs
                                payload["relinkRequirePinAfterBoot"] = relinkTarget.requirePinAfterBoot
                                payload["relinkBlockPowerMenu"] = relinkTarget.blockPowerMenu
                                payload["relinkAntiBypassGuardEnabled"] = relinkTarget.antiBypassGuardEnabled
                                if (relinkTarget.schedules.isNotEmpty()) {
                                    payload["relinkSchedulesJson"] = ScheduleCodec.encode(relinkTarget.schedules)
                                }
                            }
                            tx.set(docRef, payload)
                            tx.set(
                                db.collection(COLLECTION_PAIRING_CODES).document(linkKey),
                                payload + ("expiresAt" to now + INVITE_LINK_TTL_MS)
                            )
                            if (relinkTarget != null) {
                                // The phone still knows the id it had, so it can find this without a code.
                                tx.set(
                                    db.collection(COLLECTION_PAIRING_CODES).document(relinkInviteId(relinkTarget.childDeviceId)),
                                    mapOf(
                                        "parentId" to parentId,
                                        "inviteUrl" to PairingPayloadParser.buildInviteUrl(candidate, parentId, linkKey),
                                        "createdAt" to now,
                                        "expiresAt" to now + INVITE_LINK_TTL_MS
                                    )
                                )
                            }
                            true
                        }
                    }.await()
                    if (claimed) {
                        finalCode = candidate
                        return@withTimeout
                    }
                }
            }
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                error("Firestore permission denied. Open Firebase Console -> Firestore -> Rules, paste firestore.rules, and click Publish.")
            }
            throw e
        }

        if (finalCode.isBlank()) error("Could not allocate unique pairing code. Please try again.")

        PairingCodeSession(
            code = finalCode,
            parentId = parentId,
            parentPinHash = pinHash,
            qrPayload = PairingPayloadParser.buildQrPayload(finalCode, parentId),
            createdAt = now,
            expiresAt = expiresAt,
            relinkDeviceName = relinkTarget?.deviceName.orEmpty(),
            linkKey = linkKey
        )
    }

    private fun relinkInviteId(childDeviceId: String) = "relink_$childDeviceId"

    /** The invites a parent sends to a phone that was linked before, by the id it had then. */
    fun observeRelinkInvite(lastDeviceId: String): Flow<String> = callbackFlow {
        val db = firestore()
        val firebaseAuth = auth()
        if (db == null || firebaseAuth == null || lastDeviceId.isBlank()) {
            awaitClose {}
            return@callbackFlow
        }
        var registration: ListenerRegistration? = null
        launch {
            var retryDelayMs = 4_000L
            while (isActive) {
                val failed = kotlinx.coroutines.CompletableDeferred<Unit>()
                val listening = runCatching {
                    if (firebaseAuth.currentUser == null) firebaseAuth.signInAnonymously().await()
                    registration = db.collection(COLLECTION_PAIRING_CODES).document(relinkInviteId(lastDeviceId))
                        .addSnapshotListener { doc, error ->
                            if (error != null) {
                                failed.complete(Unit)
                                return@addSnapshotListener
                            }
                            // The invite of an earlier relink must not ask again from the cache.
                            if (doc == null || !doc.exists() || doc.metadata.isFromCache) return@addSnapshotListener
                            retryDelayMs = 4_000L
                            val url = doc.getString("inviteUrl").orEmpty()
                            val expiresAt = doc.getLong("expiresAt") ?: 0L
                            if (url.isNotBlank() && System.currentTimeMillis() < expiresAt) trySend(url)
                        }
                }.isSuccess
                if (listening) failed.await()
                registration?.remove()
                registration = null
                delay(retryDelayMs)
                retryDelayMs = (retryDelayMs * 2).coerceAtMost(60_000L)
            }
        }
        awaitClose { registration?.remove() }
    }

    private fun newInviteLinkKey(): String {
        val bytes = ByteArray(18).also(secureRandom::nextBytes)
        return android.util.Base64.encodeToString(
            bytes,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP
        )
    }

    /** Looks an invite up without using it. Fails only when the phone cannot reach the server. */
    suspend fun previewInvite(rawInvite: String): Result<InvitePreview> = runCatching {
        val key = PairingPayloadParser.extractLinkKey(rawInvite)
            ?: PairingPayloadParser.extractPairingCode(rawInvite)
            ?: return@runCatching InvitePreview("", "This invite link is incomplete. Ask for a new one.")
        val firebaseAuth = auth() ?: error("Firebase Auth is not initialized")
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val doc = withTimeout(12_000L) {
            if (firebaseAuth.currentUser == null) firebaseAuth.signInAnonymously().await()
            db.collection(COLLECTION_PAIRING_CODES).document(key).get(Source.SERVER).await()
        }
        val expiresAt = doc.getLong("expiresAt") ?: 0L
        val problem = when {
            !doc.exists() -> "This invite was not found. Ask for a new one."
            doc.getBoolean("used") == true -> "This invite has already been used. Ask for a new one."
            expiresAt > 0L && System.currentTimeMillis() > expiresAt + PAIRING_CLOCK_SKEW_TOLERANCE_MS ->
                "This invite has expired. Ask for a new one."
            else -> null
        }
        InvitePreview(doc.getString("parentNickname").orEmpty().trim(), problem)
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

        // A shared link carries its own long key; typed codes and QR codes do not.
        val linkKey = PairingPayloadParser.extractLinkKey(rawCodeOrQr)
        val label = if (linkKey != null) "This invite link" else "Pairing code $code"
        val codeRef = db.collection(COLLECTION_PAIRING_CODES).document(linkKey ?: code)
        val deviceRef = db.collection(COLLECTION_DEVICES).document(childDeviceId)
        val hw = preferences.readDeviceHardwareSnapshot()
        val now = System.currentTimeMillis()
        var consumedRelinkCatalogId = ""

        val initialPolicy = try {
            withTimeout(12_000L) {
                db.runTransaction { tx ->
                    val snapshot = tx.get(codeRef)
                    if (!snapshot.exists()) {
                        throw IllegalStateException("$label was not found. Generate a new one in Parent Mode.")
                    }
                    val used = snapshot.getBoolean("used") ?: false
                    val expiresAt = snapshot.getLong("expiresAt") ?: 0L
                    if (used) {
                        throw IllegalStateException("$label has already been used.")
                    }
                    if (expiresAt > 0L && now > expiresAt + PAIRING_CLOCK_SKEW_TOLERANCE_MS) {
                        throw IllegalStateException("$label has expired. Generate a new one on the Parent phone.")
                    }

                    // The link and its 6-digit code are one invite: using either one ends both.
                    val sharedKey = snapshot.getString("linkKey").orEmpty()
                    val twinId = if (linkKey != null) snapshot.getString("code").orEmpty() else sharedKey
                    val twinRef = twinId.takeIf { it.isNotBlank() && sharedKey.isNotBlank() }
                        ?.let { db.collection(COLLECTION_PAIRING_CODES).document(it) }
                        ?.takeIf { tx.get(it).getString("linkKey") == sharedKey }

                    val parentId = snapshot.getString("parentId")?.takeIf { it.isNotBlank() }
                        ?: PairingPayloadParser.extractParentId(rawCodeOrQr)
                        ?: throw IllegalStateException("Pairing record missing Parent ID")
                    val parentPinHash = snapshot.getString("parentPinHash").orEmpty()
                    val parentNickname = snapshot.getString("parentNickname").orEmpty()
                    val parentAvatarBase64 = snapshot.getString("parentAvatarBase64").orEmpty()

                    val relinkCatalogId = snapshot.getString("relinkCatalogDeviceId").orEmpty()
                    consumedRelinkCatalogId = relinkCatalogId
                    val hasRelinkTemplate = relinkCatalogId.isNotBlank()
                    val resolvedName = if (hasRelinkTemplate) {
                        snapshot.getString("relinkDeviceName")?.trim()?.takeIf { it.isNotBlank() } ?: deviceName
                    } else {
                        deviceName
                    }
                    val relinkSchedulesJson = snapshot.getString("relinkSchedulesJson").orEmpty()
                    val relinkSchedules = if (hasRelinkTemplate && relinkSchedulesJson.isNotBlank()) {
                        ScheduleCodec.decode(relinkSchedulesJson)
                    } else {
                        ScheduleRule.defaults()
                    }
                    val relinkHideMode = if (hasRelinkTemplate) {
                        HideAppMode.fromRaw(snapshot.getString("relinkHideAppMode"), false)
                    } else {
                        HideAppMode.VISIBLE
                    }

                    val policy = ChildDevicePolicy(
                        childDeviceId = childDeviceId,
                        parentId = parentId,
                        deviceName = resolvedName,
                        deviceManufacturer = hw.manufacturer,
                        deviceModel = hw.model,
                        productName = hw.productName,
                        androidVersion = hw.androidVersion,
                        phoneFinish = if (hasRelinkTemplate) snapshot.getString("relinkPhoneFinish").orEmpty() else "",
                        devicePhotoBase64 = if (hasRelinkTemplate) snapshot.getString("relinkDevicePhotoBase64").orEmpty() else "",
                        parentNickname = parentNickname,
                        parentAvatarBase64 = parentAvatarBase64,
                        parentPinHash = parentPinHash,
                        reelsLimit = if (hasRelinkTemplate) (snapshot.getLong("relinkReelsLimit") ?: 0L).toInt().coerceIn(0, 500) else 0,
                        perAppReelsLimits = if (hasRelinkTemplate) parseIntMapField(snapshot, "relinkPerAppReelsLimits") else emptyMap(),
                        perAppTimeLimitsMinutes = if (hasRelinkTemplate) parseIntMapField(snapshot, "relinkPerAppTimeLimitsMinutes", 1440) else emptyMap(),
                        isDeviceLocked = false,
                        studyModeEnabled = false,
                        studyModeBlockedPackages = if (hasRelinkTemplate) {
                            parseCanonicalPackageSet(snapshot, "relinkStudyModeBlockedPackages")
                        } else {
                            emptySet()
                        },
                        cutAllSocialInternet = false,
                        cutSocialInternetPackages = if (hasRelinkTemplate) {
                            parseCanonicalPackageSet(snapshot, "relinkCutSocialInternetPackages")
                        } else {
                            emptySet()
                        },
                        blockedPackages = if (hasRelinkTemplate) {
                            (snapshot.get("relinkBlockedPackages") as? List<*>)
                                ?.mapNotNull { it as? String }?.toSet().orEmpty()
                        } else {
                            emptySet()
                        },
                        internetBlockedPackages = if (hasRelinkTemplate) {
                            (snapshot.get("relinkInternetBlockedPackages") as? List<*>)
                                ?.mapNotNull { it as? String }?.toSet().orEmpty()
                        } else {
                            emptySet()
                        },
                        emergencyUnlockedUntilMs = 0L,
                        dnsFilterEnabled = if (hasRelinkTemplate) (snapshot.getBoolean("relinkDnsFilterEnabled") ?: true) else true,
                        blockSocialWeb = if (hasRelinkTemplate) (snapshot.getBoolean("relinkBlockSocialWeb") ?: false) else false,
                        blockAdultDomains = if (hasRelinkTemplate) (snapshot.getBoolean("relinkBlockAdultDomains") ?: true) else true,
                        blockedDomains = if (hasRelinkTemplate) {
                            (snapshot.get("relinkBlockedDomains") as? List<*>)
                                ?.mapNotNull { it as? String }?.toSet().orEmpty()
                        } else {
                            emptySet()
                        },
                        doomscrollGuardEnabled = if (hasRelinkTemplate) (snapshot.getBoolean("relinkDoomscrollGuardEnabled") ?: true) else true,
                        doomscrollReelsThreshold = DoomscrollLimit.fromStored(
                            snapshot.getLong("relinkDoomscrollReelsThreshold").takeIf { hasRelinkTemplate }
                        ),
                        prayerReminders = PrayerReminderSettings.decode(
                            snapshot.getString("relinkPrayerRemindersConfig").takeIf { hasRelinkTemplate }.orEmpty()
                        ),
                        youtubeStudyModeEnabled = if (hasRelinkTemplate) (snapshot.getBoolean("relinkYoutubeStudyModeEnabled") ?: false) else false,
                        browserStudyModeEnabled = if (hasRelinkTemplate) (snapshot.getBoolean("relinkBrowserStudyModeEnabled") ?: false) else false,
                        examModeEnabled = if (hasRelinkTemplate) (snapshot.getBoolean("relinkExamModeEnabled") ?: false) else false,
                        examDateMs = if (hasRelinkTemplate) (snapshot.getLong("relinkExamDateMs") ?: 0L) else 0L,
                        hideAppIcon = relinkHideMode != HideAppMode.VISIBLE,
                        hideAppMode = relinkHideMode,
                        protectionEnabled = false,
                        childSetupComplete = false,
                        requirePinAfterBoot = if (hasRelinkTemplate) (snapshot.getBoolean("relinkRequirePinAfterBoot") ?: true) else true,
                        blockPowerMenu = if (hasRelinkTemplate) (snapshot.getBoolean("relinkBlockPowerMenu") ?: true) else true,
                        antiBypassGuardEnabled = if (hasRelinkTemplate) (snapshot.getBoolean("relinkAntiBypassGuardEnabled") ?: true) else true,
                        schedules = relinkSchedules,
                        pairedAt = now,
                        updatedAt = now
                    )

                    tx.set(deviceRef, buildInitialDeviceDocument(policy, now) + ("phoneId" to preferences.phoneId()))
                    val claimed = mapOf(
                        "used" to true,
                        "claimedByDeviceId" to childDeviceId,
                        "claimedAt" to now
                    )
                    tx.update(codeRef, claimed)
                    twinRef?.let { tx.update(it, claimed) }
                    policy
                }.await()
            }
        } catch (t: Throwable) {
            if (t is IllegalStateException) throw t
            val committed = withTimeoutOrNull(4_000L) {
                val codeClaimed = runCatching {
                    codeRef.get(Source.SERVER).await().getString("claimedByDeviceId") == childDeviceId
                }.getOrDefault(false)
                if (!codeClaimed) return@withTimeoutOrNull null
                runCatching { deviceRef.get(Source.SERVER).await() }
                    .getOrNull()
                    ?.let { doc -> if (doc.exists()) parsePolicy(doc) else null }
            }
            committed ?: throw t
        }

        if (consumedRelinkCatalogId.isNotBlank() && consumedRelinkCatalogId != childDeviceId) {
            runCatching {
                withTimeoutOrNull(FIRESTORE_WRITE_TIMEOUT_MS) {
                    db.collection(COLLECTION_DEVICES).document(consumedRelinkCatalogId).delete().await()
                }
            }
        }

        removeEarlierEntriesOfThisPhone(db, childDeviceId, initialPolicy.parentId)

        // Record link event in subcollection too so Parent feed shows it even if Parent app wasn't open
        runCatching {
            val linkTs = initialPolicy.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
            val profile = initialPolicy.resolvePhoneProfile()
            val hardwareInfo = listOf(profile.productName, profile.modelName)
                .filter { it.isNotBlank() }
                .joinToString(" • ")
                .ifBlank { initialPolicy.deviceName }
            db.collection(COLLECTION_DEVICES)
                .document(initialPolicy.childDeviceId)
                .collection(SUBCOLLECTION_SECURITY_ALERTS)
                .document("alert_link_${initialPolicy.childDeviceId}_$linkTs")
                .set(
                    mapOf(
                        "type" to SecurityAlertType.DEVICE_LINKED.name,
                        "title" to "Phone Linked: ${initialPolicy.deviceName}",
                        "detail" to "$hardwareInfo connected to ShieldGuard protection.",
                        "timestamp" to linkTs
                    )
                )
                .await()
        }

        dailyUsageDao.clearAll()
        networkUsageDao.clearAll()
        pendingSyncEventDao.clearAll()
        policyDao.upsertPolicy(PolicyEntity.fromDomain(initialPolicy))
        preferences.setChildParentId(initialPolicy.parentId)
        preferences.setChildParentPinHash(initialPolicy.parentPinHash)
        preferences.setChildParentProfile(initialPolicy.parentNickname, initialPolicy.parentAvatarBase64)
        preferences.setChildDeviceName(initialPolicy.deviceName)
        preferences.setProtectionEnabled(initialPolicy.protectionEnabled)
        preferences.setBootSecuritySettings(
            requirePinAfterBoot = initialPolicy.requirePinAfterBoot,
            blockPowerMenu = initialPolicy.blockPowerMenu
        )
        preferences.setAntiBypassGuardEnabled(initialPolicy.antiBypassGuardEnabled)
        preferences.setChildPaired(true)
        initialPolicy
    }

    /** The app may have been removed while the phone was offline. When it joins again, its old entry goes. */
    private suspend fun removeEarlierEntriesOfThisPhone(db: FirebaseFirestore, childDeviceId: String, parentId: String) {
        val phoneId = preferences.phoneId()
        if (phoneId.isBlank()) return
        runCatching {
            withTimeoutOrNull(FIRESTORE_WRITE_TIMEOUT_MS) {
                db.collection(COLLECTION_DEVICES).whereEqualTo("phoneId", phoneId).get(Source.SERVER).await().documents
                    .filter { it.id != childDeviceId }
                    .filter { it.getString("parentId") == parentId || it.getString("archivedParentId") == parentId }
                    .forEach { it.reference.delete().await() }
            }
        }
    }

    private fun buildInitialDeviceDocument(policy: ChildDevicePolicy, now: Long): Map<String, Any> {
        return mapOf(
            "childDeviceId" to policy.childDeviceId,
            "parentId" to policy.parentId,
            "archivedParentId" to "",
            "unlinkedAt" to 0L,
            "unlinkedReason" to "",
            "deviceName" to policy.deviceName,
            "deviceManufacturer" to policy.deviceManufacturer,
            "deviceModel" to policy.deviceModel,
            "productName" to policy.productName,
            "androidVersion" to policy.androidVersion,
            "phoneFinish" to policy.phoneFinish,
            "devicePhotoBase64" to policy.devicePhotoBase64,
            "parentNickname" to policy.parentNickname,
            "parentAvatarBase64" to policy.parentAvatarBase64,
            "parentPinHash" to policy.parentPinHash,
            "reelsLimit" to policy.reelsLimit,
            "perAppReelsLimits" to policy.perAppReelsLimits,
            "perAppTimeLimitsMinutes" to policy.perAppTimeLimitsMinutes,
            "perAppTempUnlockUntilMs" to policy.perAppTempUnlockUntilMs,
            "perAppReelsCount" to emptyMap<String, Int>(),
            "installedMonitoredApps" to emptyMap<String, String>(),
            "installedGamePackages" to emptyList<String>(),
            "installedSocialPackages" to emptyList<String>(),
            "installedAppIcons" to emptyMap<String, String>(),
            "isDeviceLocked" to false,
            "studyModeEnabled" to false,
            "youtubeStudyModeEnabled" to policy.youtubeStudyModeEnabled,
            "browserStudyModeEnabled" to policy.browserStudyModeEnabled,
            "examModeEnabled" to policy.examModeEnabled,
            "examDateMs" to policy.examDateMs,
            "studyModeBlockedPackages" to policy.studyModeBlockedPackages.toList(),
            "cutAllSocialInternet" to false,
            "cutSocialInternetPackages" to policy.cutSocialInternetPackages.toList(),
            "blockedPackages" to policy.blockedPackages.toList(),
            "internetBlockedPackages" to policy.internetBlockedPackages.toList(),
            "emergencyUnlockedUntilMs" to 0L,
            "dnsFilterEnabled" to policy.dnsFilterEnabled,
            "blockSocialWeb" to policy.blockSocialWeb,
            "blockSocialWebExplicit" to policy.blockSocialWeb,
            "blockAdultDomains" to policy.blockAdultDomains,
            "blockedDomains" to policy.blockedDomains.toList(),
            "doomscrollGuardEnabled" to policy.doomscrollGuardEnabled,
            "doomscrollReelsThreshold" to policy.doomscrollReelsThreshold,
            "prayerRemindersConfig" to policy.prayerReminders.encode(),
            "mindfulBreakUntilMs" to 0L,
            "hideAppIcon" to policy.hideAppIcon,
            "hideAppMode" to policy.hideAppMode.name,
            "protectionEnabled" to policy.protectionEnabled,
            "childSetupComplete" to policy.childSetupComplete,
            "requirePinAfterBoot" to policy.requirePinAfterBoot,
            "blockPowerMenu" to policy.blockPowerMenu,
            "antiBypassGuardEnabled" to policy.antiBypassGuardEnabled,
            "lockUpdatedAt" to 0L,
            "schedulesJson" to ScheduleCodec.encode(policy.schedules.ifEmpty { ScheduleRule.defaults() }),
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
        val cachedJob = launch(Dispatchers.IO) {
            val cached = preferences.getCachedPairedDevices(parentId)
            trySend(cached)
        }
        launch(Dispatchers.IO) {
            runCatching { flushPendingRemoteUnlinks() }
        }
        if (db == null || parentId.isBlank()) {
            awaitClose {}
            return@callbackFlow
        }

        var registration: ListenerRegistration? = null
        var parseJob: kotlinx.coroutines.Job? = null
        val regLock = Any()
        var retryDelayMs = 4_000L

        fun attachListener() {
            synchronized(regLock) {
                if (!isActive) return
                registration?.remove()
                registration = db.collection(COLLECTION_DEVICES)
                    .whereEqualTo("parentId", parentId)
                    .addSnapshotListener { snapshots, error ->
                        if (error != null) {
                            synchronized(regLock) {
                                registration?.remove()
                                registration = null
                            }
                            val waitMs = retryDelayMs
                            retryDelayMs = (retryDelayMs * 2).coerceAtMost(20_000L)
                            launch {
                                delay(waitMs)
                                if (isActive) attachListener()
                            }
                            return@addSnapshotListener
                        }
                        if (snapshots == null) return@addSnapshotListener
                        retryDelayMs = 4_000L
                        parseJob?.cancel()
                        parseJob = launch(Dispatchers.IO) {
                            val list = snapshots.documents.mapNotNull { doc ->
                                runCatching { parseDashboardState(doc) }.getOrNull()
                            }
                                .sortedBy { it.policy.deviceName }
                            if (list.isNotEmpty() || !snapshots.metadata.isFromCache) {
                                cachedJob.cancel()
                                trySend(list)
                                preferences.saveCachedPairedDevices(parentId, list)
                            }
                        }
                    }
            }
        }
        attachListener()
        awaitClose {
            cachedJob.cancel()
            parseJob?.cancel()
            synchronized(regLock) {
                registration?.remove()
                registration = null
            }
        }
    }

    fun observeChildPolicyEvents(childDeviceId: String): Flow<ChildPolicySyncEvent> = callbackFlow {
        val db = firestore()
        if (db == null || childDeviceId.isBlank()) {
            awaitClose {}
            return@callbackFlow
        }

        var registration: ListenerRegistration? = null
        var unlinkCheckJob: kotlinx.coroutines.Job? = null
        val regLock = Any()

        // Right after pairing the server can still answer with the state from before it. So "no parent" counts
        // only when the server says it again a moment later; a wrong unlink would undo the pairing.
        fun confirmUnlink() {
            if (unlinkCheckJob?.isActive == true) return
            unlinkCheckJob = launch {
                var confirmed = 0
                while (isActive && confirmed < UNLINK_CONFIRMATIONS) {
                    delay(UNLINK_CONFIRM_DELAY_MS)
                    val fresh = runCatching {
                        db.collection(COLLECTION_DEVICES).document(childDeviceId).get(Source.SERVER).await()
                    }.getOrNull() ?: continue
                    if (fresh.exists() && !fresh.getString("parentId").isNullOrBlank()) return@launch
                    confirmed++
                }
                trySend(ChildPolicySyncEvent.UnlinkedByParent)
            }
        }

        suspend fun ensureAnonAuth() {
            val firebaseAuth = auth() ?: return
            while (isActive && firebaseAuth.currentUser == null) {
                val signedIn = runCatching { firebaseAuth.signInAnonymously().await() }.isSuccess
                if (!signedIn) {
                    delay(5_000L)
                }
            }
        }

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
                                ensureAnonAuth()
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

                        if (event is ChildPolicySyncEvent.UnlinkedByParent) {
                            confirmUnlink()
                            return@addSnapshotListener
                        }
                        unlinkCheckJob?.cancel()
                        if (event is ChildPolicySyncEvent.Updated &&
                            preferences.isChildPaired() &&
                            preferences.getOrCreateChildDeviceId() == childDeviceId
                        ) {
                            if (event.policy.parentPinHash.isNotBlank()) {
                                preferences.setChildParentPinHash(event.policy.parentPinHash)
                            }
                            if (event.policy.deviceName.isNotBlank()) {
                                preferences.setChildDeviceName(event.policy.deviceName)
                            }
                            if (event.policy.parentNickname.isNotBlank() || event.policy.parentAvatarBase64.isNotBlank()) {
                                preferences.setChildParentProfile(
                                    event.policy.parentNickname,
                                    event.policy.parentAvatarBase64
                                )
                            }
                        }
                        trySend(event)
                    }
            }
        }

        val authJob = launch {
            ensureAnonAuth()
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
        val now = System.currentTimeMillis()
        val fields = mutableMapOf<String, Any>(
            "isDeviceLocked" to locked,
            "lockUpdatedAt" to now,
            // The server adds one, so there is no need to read the document first. A plain write
            // reaches the child sooner than a transaction and shows on this phone at once.
            "lockSequence" to FieldValue.increment(1L),
            "updatedAt" to now
        )
        if (locked) fields["emergencyUnlockedUntilMs"] = 0L
        return updateDeviceFields(childDeviceId, fields)
    }

    suspend fun setStudyMode(
        childDeviceId: String,
        enabled: Boolean,
        selectedPackages: Set<String>? = null
    ): Result<Unit> = updatePackageToggleMode(
        childDeviceId = childDeviceId,
        enabledField = "studyModeEnabled",
        packagesField = "studyModeBlockedPackages",
        enabled = enabled,
        selectedPackages = selectedPackages
    )

    suspend fun setCutAllSocialInternet(
        childDeviceId: String,
        enabled: Boolean,
        selectedPackages: Set<String>? = null,
        keepSafeBrowsingOff: Boolean = false
    ): Result<Unit> = updatePackageToggleMode(
        childDeviceId = childDeviceId,
        enabledField = "cutAllSocialInternet",
        packagesField = "cutSocialInternetPackages",
        enabled = enabled,
        selectedPackages = selectedPackages,
        ensureDnsOnEnable = true,
        keepSafeBrowsingOff = keepSafeBrowsingOff
    )

    private suspend fun updatePackageToggleMode(
        childDeviceId: String,
        enabledField: String,
        packagesField: String,
        enabled: Boolean,
        selectedPackages: Set<String>?,
        ensureDnsOnEnable: Boolean = false,
        keepSafeBrowsingOff: Boolean = false
    ): Result<Unit> {
        val fields = mutableMapOf<String, Any>(
            enabledField to enabled,
            "updatedAt" to System.currentTimeMillis()
        )
        if (ensureDnsOnEnable && enabled) {
            fields["dnsFilterEnabled"] = true
            // Safe Browsing shares this filter and would otherwise switch itself on with it.
            if (keepSafeBrowsingOff) fields["blockAdultDomains"] = false
        }
        if (selectedPackages != null) {
            fields[packagesField] = selectedPackages
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .map { SocialAppCatalog.canonicalPackageFor(it) }
                .distinct()
                .sorted()
        }
        return updateDeviceFields(childDeviceId, fields)
    }

    suspend fun setReelsLimit(childDeviceId: String, limit: Int): Result<Unit> {
        val clamped = limit.coerceIn(0, 500)
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "reelsLimit" to clamped,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setAppReelsLimit(
        childDeviceId: String,
        packageName: String,
        limit: Int?
    ): Result<Unit> = setAppLimit(childDeviceId, packageName, limit, "perAppReelsLimits", 500)

    suspend fun setAppTimeLimit(childDeviceId: String, packageName: String, minutes: Int?): Result<Unit> =
        setAppLimit(childDeviceId, packageName, minutes, "perAppTimeLimitsMinutes", 1440)

    private suspend fun setAppLimit(
        childDeviceId: String,
        packageName: String,
        limit: Int?,
        field: String,
        maximum: Int
    ): Result<Unit> = runCatching {
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName.trim())
        require(canonical.isNotBlank())
        if (limit != null && field == "perAppReelsLimits") {
            require(SocialAppCatalog.isShortFormCapablePackage(canonical))
        }
        val deviceRef = db.collection(COLLECTION_DEVICES).document(childDeviceId)
        withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
            db.runTransaction { tx ->
                val snap = tx.get(deviceRef)
                val rawMap = snap.get(field) as? Map<*, *>
                val updated = LinkedHashMap<String, Int>()
                if (rawMap != null) {
                    for ((k, v) in rawMap) {
                        val keyStr = (k as? String)?.trim().orEmpty()
                        val num = (v as? Number)?.toInt() ?: continue
                        if (keyStr.isNotBlank() && num > 0) {
                            val canonKey = SocialAppCatalog.canonicalPackageFor(keyStr)
                            updated[canonKey] = num.coerceIn(1, maximum)
                        }
                    }
                }
                if (limit == null) {
                    updated.remove(canonical)
                    updated.remove(packageName.trim())
                } else if (canonical.isNotBlank()) {
                    updated[canonical] = limit.coerceIn(1, maximum)
                }
                tx.update(
                    deviceRef,
                    mapOf(
                        field to updated,
                        "updatedAt" to System.currentTimeMillis()
                    )
                )
            }.await()
        }
    }

    suspend fun setPackageBlocked(
        childDeviceId: String,
        packageName: String,
        blocked: Boolean,
        @Suppress("UNUSED_PARAMETER") currentBlocked: Set<String> = emptySet()
    ): Result<Unit> {
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName.trim())
        val op = if (blocked) {
            FieldValue.arrayUnion(canonical)
        } else {
            val allAliases = (SocialAppCatalog.expandWithAliases(setOf(packageName, canonical)) + packageName.trim())
                .filter { it.isNotBlank() }
                .distinct()
            FieldValue.arrayRemove(*allAliases.toTypedArray())
        }
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "blockedPackages" to op,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setPackageInternetBlocked(
        childDeviceId: String,
        packageName: String,
        blocked: Boolean,
        @Suppress("UNUSED_PARAMETER") currentBlocked: Set<String> = emptySet()
    ): Result<Unit> {
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName.trim())
        val op = if (blocked) {
            FieldValue.arrayUnion(canonical)
        } else {
            val allAliases = (SocialAppCatalog.expandWithAliases(setOf(packageName, canonical)) + packageName.trim())
                .filter { it.isNotBlank() }
                .distinct()
            FieldValue.arrayRemove(*allAliases.toTypedArray())
        }
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "internetBlockedPackages" to op,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun updateBlockedDomain(
        childDeviceId: String,
        domain: String,
        add: Boolean
    ): Result<Unit> {
        val op = if (add) FieldValue.arrayUnion(domain) else FieldValue.arrayRemove(domain)
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "blockedDomains" to op,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun unlinkChildDevice(
        childDeviceId: String,
        reason: String = "parent_unlink",
        knownParentId: String = ""
    ): Result<Unit> = runCatching {
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        archiveOrDeleteDeviceDocument(
            db = db,
            childDeviceId = childDeviceId,
            knownParentId = knownParentId,
            reason = reason
        )
    }

    suspend fun removeCatalogDevice(childDeviceId: String): Result<Unit> = runCatching {
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
            db.collection(COLLECTION_DEVICES).document(childDeviceId).delete().await()
        }
    }

    fun observeDeviceCatalog(parentId: String): Flow<List<ChildDeviceCatalogEntry>> = callbackFlow {
        val db = firestore()
        if (db == null || parentId.isBlank()) {
            trySend(emptyList())
            awaitClose {}
            return@callbackFlow
        }
        var registration: ListenerRegistration? = null
        var retryDelayMs = 4_000L
        val regLock = Any()

        fun attachListener() {
            synchronized(regLock) {
                if (!isActive) return
                registration?.remove()
                registration = db.collection(COLLECTION_DEVICES)
                    .whereEqualTo("archivedParentId", parentId)
                    .addSnapshotListener { snapshots, error ->
                        if (error != null) {
                            synchronized(regLock) {
                                registration?.remove()
                                registration = null
                            }
                            val waitMs = retryDelayMs
                            retryDelayMs = (retryDelayMs * 2).coerceAtMost(20_000L)
                            launch {
                                delay(waitMs)
                                if (isActive) attachListener()
                            }
                            return@addSnapshotListener
                        }
                        if (snapshots == null) return@addSnapshotListener
                        retryDelayMs = 4_000L
                        val catalog = snapshots.documents
                            .mapNotNull { doc -> runCatching { parseCatalogEntry(doc) }.getOrNull() }
                            .sortedByDescending { it.unlinkedAt }
                        trySend(catalog)
                    }
            }
        }
        attachListener()
        awaitClose {
            synchronized(regLock) {
                registration?.remove()
                registration = null
            }
        }
    }

    suspend fun unlinkAllDevicesForParent(
        parentId: String,
        presenceManager: FirebasePresenceManager? = null,
        reason: String = "parent_uninstall"
    ): Result<Int> = runCatching {
        val targetParentId = parentId.ifBlank { currentParentId() }
        require(targetParentId.isNotBlank()) { "Parent account is not identified" }
        val cachedIds = preferences.getCachedPairedDevices(targetParentId)
            .map { it.policy.childDeviceId }
            .filter { it.isNotBlank() }
            .toSet()

        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val archivedIds = LinkedHashSet<String>()

        if (cachedIds.isNotEmpty()) {
            coroutineScope {
                cachedIds.map { childId ->
                    async {
                        presenceManager?.setExplicitOffline(childId)
                        val ok = runCatching {
                            archiveOrDeleteDeviceDocument(
                                db = db,
                                childDeviceId = childId,
                                knownParentId = targetParentId,
                                reason = reason
                            )
                            true
                        }.getOrDefault(false)
                        if (ok) childId else null
                    }
                }.mapNotNull { it.await() }.forEach { archivedIds.add(it) }
            }
        }

        val querySnapshot = withTimeoutOrNull(FIRESTORE_WRITE_TIMEOUT_MS) {
            runCatching {
                db.collection(COLLECTION_DEVICES)
                    .whereEqualTo("parentId", targetParentId)
                    .get(Source.DEFAULT)
                    .await()
            }.getOrNull()
        }
        val remainingIds = querySnapshot?.documents
            ?.mapNotNull { doc -> doc.id.takeIf { it.isNotBlank() && it !in archivedIds } }
            .orEmpty()

        if (remainingIds.isNotEmpty()) {
            coroutineScope {
                remainingIds.map { childId ->
                    async {
                        presenceManager?.setExplicitOffline(childId)
                        val ok = runCatching {
                            archiveOrDeleteDeviceDocument(
                                db = db,
                                childDeviceId = childId,
                                knownParentId = targetParentId,
                                reason = reason
                            )
                            true
                        }.getOrDefault(false)
                        if (ok) childId else null
                    }
                }.mapNotNull { it.await() }.forEach { archivedIds.add(it) }
            }
        }

        val allHandledIds = cachedIds + remainingIds + archivedIds
        if (allHandledIds.isNotEmpty()) {
            val remainingKnown = preferences.getKnownDeviceNames(targetParentId).toMutableMap()
            allHandledIds.forEach { childId ->
                preferences.removeCachedPairedDevice(targetParentId, childId)
                remainingKnown.remove(childId)
            }
            preferences.saveKnownDeviceNames(targetParentId, remainingKnown)
            if (preferences.getSelectedChildId() in allHandledIds) {
                preferences.setSelectedChildId("")
            }
        }
        archivedIds.size
    }

    private suspend fun archiveOrDeleteDeviceDocument(
        db: FirebaseFirestore,
        childDeviceId: String,
        knownParentId: String,
        reason: String
    ) {
        val docRef = db.collection(COLLECTION_DEVICES).document(childDeviceId)
        if (reason == REASON_CHILD_UNINSTALL) {
            // The app is gone from that phone, so there is nothing left to link again.
            withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) { docRef.delete().await() }
            return
        }
        val effectiveParentId = knownParentId.takeIf { it.isNotBlank() } ?: run {
            val snap = withTimeoutOrNull(FIRESTORE_WRITE_TIMEOUT_MS) {
                runCatching { docRef.get(Source.DEFAULT).await() }.getOrNull()
            }
            if (snap != null && !snap.exists()) return
            snap?.getString("parentId").orEmpty()
                .ifBlank { snap?.getString("archivedParentId").orEmpty() }
        }
        val now = System.currentTimeMillis()
        withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
            if (effectiveParentId.isNotBlank()) {
                val archiveUpdate = mapOf(
                    "parentId" to "",
                    "archivedParentId" to effectiveParentId,
                    "unlinkedAt" to now,
                    "unlinkedReason" to reason,
                    "protectionEnabled" to false,
                    "isDeviceLocked" to false,
                    "studyModeEnabled" to false,
                    "mindfulBreakUntilMs" to 0L,
                    "pendingBonusRequest" to false,
                    "activeAppPackage" to "",
                    "activeAppName" to "Unlinked",
                    "updatedAt" to now
                )
                docRef.update(archiveUpdate).await()
            } else {
                docRef.delete().await()
            }
        }
    }

    suspend fun flushPendingRemoteUnlinks() {
        val pending = preferences.getPendingRemoteUnlinks()
        if (pending.isEmpty() || !isOnline()) return
        for (childId in pending) {
            if (childId.isBlank()) {
                preferences.removePendingRemoteUnlink(childId)
                continue
            }
            val result = unlinkChildDevice(childId)
            val code = (result.exceptionOrNull() as? FirebaseFirestoreException)?.code
            if (result.isSuccess || code == FirebaseFirestoreException.Code.NOT_FOUND) {
                preferences.removePendingRemoteUnlink(childId)
            }
        }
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
        enabled: Boolean?,
        blockSocialWeb: Boolean?,
        blockAdultDomains: Boolean?
    ): Result<Unit> {
        val fields = buildMap<String, Any> {
            enabled?.let { put("dnsFilterEnabled", it) }
            if (blockSocialWeb != null) {
                put("blockSocialWeb", blockSocialWeb)
                put("blockSocialWebExplicit", true)
            }
            blockAdultDomains?.let { put("blockAdultDomains", it) }
            put("updatedAt", System.currentTimeMillis())
        }
        return updateDeviceFields(childDeviceId, fields)
    }

    suspend fun setDoomscrollGuard(childDeviceId: String, enabled: Boolean, threshold: Int?): Result<Unit> {
        val fields = mutableMapOf<String, Any>(
            "doomscrollGuardEnabled" to enabled,
            "updatedAt" to System.currentTimeMillis()
        )
        if (threshold != null) {
            fields["doomscrollReelsThreshold"] = DoomscrollLimit.fromStored(threshold.toLong())
        }
        if (!enabled) {
            fields["mindfulBreakUntilMs"] = 0L
        }
        return updateDeviceFields(childDeviceId, fields)
    }

    suspend fun setYoutubeStudyMode(childDeviceId: String, enabled: Boolean): Result<Unit> {
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "youtubeStudyModeEnabled" to enabled,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setBrowserStudyMode(childDeviceId: String, enabled: Boolean): Result<Unit> {
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "browserStudyModeEnabled" to enabled,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun saveSchedules(
        childDeviceId: String,
        schedules: List<ScheduleRule>,
        prayerReminders: PrayerReminderSettings
    ): Result<Unit> {
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "schedulesJson" to ScheduleCodec.encode(schedules),
                "prayerRemindersConfig" to prayerReminders.encode(),
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setHideAppIcon(
        childDeviceId: String,
        hidden: Boolean,
        mode: HideAppMode = if (hidden) HideAppMode.STEALTH_CALCULATOR else HideAppMode.VISIBLE
    ): Result<Unit> {
        val effectiveMode = if (hidden) {
            if (mode == HideAppMode.VISIBLE) HideAppMode.STEALTH_CALCULATOR else mode
        } else {
            HideAppMode.VISIBLE
        }
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "hideAppIcon" to hidden,
                "hideAppMode" to effectiveMode.name,
                "updatedAt" to System.currentTimeMillis()
            )
        )
    }

    suspend fun setProtectionEnabled(childDeviceId: String, enabled: Boolean): Result<Unit> {
        val now = System.currentTimeMillis()
        val fields = mutableMapOf<String, Any>(
            "protectionEnabled" to enabled,
            "updatedAt" to now
        )
        if (!enabled) {
            fields["isDeviceLocked"] = false
            fields["mindfulBreakUntilMs"] = 0L
            fields["lockUpdatedAt"] = now
            fields["batteryLevel"] = -1
            fields["isCharging"] = false
            fields["activeAppPackage"] = ""
            fields["activeAppName"] = "Protection Paused"
        }
        return updateDeviceFields(childDeviceId, fields)
    }

    suspend fun syncChildSetupActivated(
        childDeviceId: String,
        setupComplete: Boolean,
        protectionEnabled: Boolean,
        installedApps: InstalledAppInventory? = null
    ): Result<Unit> {
        val coreFields = mutableMapOf<String, Any>(
            "childSetupComplete" to setupComplete,
            "protectionEnabled" to protectionEnabled,
            "updatedAt" to System.currentTimeMillis()
        )
        if (setupComplete && protectionEnabled) {
            coreFields["activeAppName"] = "Protected Idle"
        }
        val coreResult = updateDeviceFieldsWithRetry(childDeviceId, coreFields, maxAttempts = 3)
        if (coreResult.isFailure) return coreResult

        if (installedApps != null) {
            // Sync installed app inventory non-fatally so core activation state is never blocked by large app maps.
            updateDeviceFields(
                childDeviceId,
                mapOf(
                    "installedMonitoredApps" to installedApps.apps,
                    "installedGamePackages" to installedApps.gamePackages.sorted(),
                    "installedSocialPackages" to installedApps.socialPackages.sorted(),
                    "installedAppIcons" to installedApps.icons,
                    "updatedAt" to System.currentTimeMillis()
                )
            )
        }
        return coreResult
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

    suspend fun setAntiBypassGuard(childDeviceId: String, enabled: Boolean): Result<Unit> {
        return updateDeviceFields(
            childDeviceId,
            mapOf(
                "antiBypassGuardEnabled" to enabled,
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
        var reg: ListenerRegistration? = null
        val regLock = Any()
        var retryDelayMs = 4_000L

        fun attach() {
            synchronized(regLock) {
                if (!isActive) return
                reg?.remove()
                reg = db.collection(COLLECTION_DEVICES)
                    .document(childDeviceId)
                    .collection(SUBCOLLECTION_SECURITY_ALERTS)
                    .orderBy("timestamp", Query.Direction.DESCENDING)
                    .limit(30)
                    .addSnapshotListener { snapshots, error ->
                        if (error != null) {
                            synchronized(regLock) {
                                reg?.remove()
                                reg = null
                            }
                            val waitMs = retryDelayMs
                            retryDelayMs = (retryDelayMs * 2).coerceAtMost(20_000L)
                            launch {
                                delay(waitMs)
                                if (isActive) attach()
                            }
                            return@addSnapshotListener
                        }
                        if (snapshots == null) return@addSnapshotListener
                        retryDelayMs = 4_000L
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
            }
        }
        attach()
        awaitClose {
            synchronized(regLock) {
                reg?.remove()
                reg = null
            }
        }
    }

    fun observeBonusRequests(childDeviceId: String): Flow<List<BonusRequest>> = callbackFlow {
        trySend(emptyList())
        val db = firestore()
        if (db == null || childDeviceId.isBlank()) {
            awaitClose {}
            return@callbackFlow
        }
        var reg: ListenerRegistration? = null
        val regLock = Any()
        var retryDelayMs = 4_000L

        fun attach() {
            synchronized(regLock) {
                if (!isActive) return
                reg?.remove()
                reg = db.collection(COLLECTION_DEVICES)
                    .document(childDeviceId)
                    .collection(SUBCOLLECTION_BONUS_REQUESTS)
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(15)
                    .addSnapshotListener { snapshots, error ->
                        if (error != null) {
                            synchronized(regLock) {
                                reg?.remove()
                                reg = null
                            }
                            if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                                return@addSnapshotListener
                            }
                            val waitMs = retryDelayMs
                            retryDelayMs = (retryDelayMs * 2).coerceAtMost(20_000L)
                            launch {
                                delay(waitMs)
                                if (isActive) attach()
                            }
                            return@addSnapshotListener
                        }
                        if (snapshots == null) return@addSnapshotListener
                        retryDelayMs = 4_000L
                        val list = snapshots.documents.mapNotNull { doc ->
                            parseBonusRequestDoc(doc, childDeviceId)
                        }
                        trySend(list)
                    }
            }
        }
        attach()
        awaitClose {
            synchronized(regLock) {
                reg?.remove()
                reg = null
            }
        }
    }

    fun observeChildLatestBonusRequest(
        childDeviceId: String,
        requestTypeFilter: BonusRequestType? = null
    ): Flow<BonusRequest?> = callbackFlow {
        trySend(null)
        val db = firestore()
        if (db == null || childDeviceId.isBlank()) {
            awaitClose {}
            return@callbackFlow
        }
        var docReg: ListenerRegistration? = null
        var subReg: ListenerRegistration? = null
        val regLock = Any()
        var subRetryDelayMs = 4_000L
        var docRetryDelayMs = 4_000L
        var docLatest: BonusRequest? = null
        var subLatest: BonusRequest? = null

        fun emitNewest() {
            val candidates = listOfNotNull(docLatest, subLatest)
                .filter { req -> requestTypeFilter == null || req.requestType == requestTypeFilter }
            val picked = candidates.maxWithOrNull(
                compareBy<BonusRequest> { maxOf(it.resolvedAt, it.createdAt) }
                    .thenBy { if (it.status != BonusRequestStatus.PENDING) 1 else 0 }
            )
            trySend(picked)
        }

        fun attachDocListener() {
            synchronized(regLock) {
                if (!isActive) return
                docReg?.remove()
                docReg = db.collection(COLLECTION_DEVICES)
                    .document(childDeviceId)
                    .addSnapshotListener { docSnap, error ->
                        if (error != null) {
                            // Firestore ends a listener after an error, so attach a new one.
                            synchronized(regLock) {
                                docReg?.remove()
                                docReg = null
                            }
                            val waitMs = docRetryDelayMs
                            docRetryDelayMs = (docRetryDelayMs * 2).coerceAtMost(20_000L)
                            launch {
                                delay(waitMs)
                                if (isActive) attachDocListener()
                            }
                            return@addSnapshotListener
                        }
                        if (docSnap == null || !docSnap.exists()) return@addSnapshotListener
                        docRetryDelayMs = 4_000L
                        val pendingMap = docSnap.get("pendingBonusRequest") as? Map<*, *>
                        val parsed = parseBonusRequestMap(pendingMap, fallbackId = "", fallbackChildId = childDeviceId)
                        synchronized(regLock) {
                            docLatest = parsed
                            emitNewest()
                        }
                    }
            }
        }

        fun attachSubListener() {
            synchronized(regLock) {
                if (!isActive) return
                subReg?.remove()
                val queryLimit = if (requestTypeFilter == null) 2L else 8L
                subReg = db.collection(COLLECTION_DEVICES)
                    .document(childDeviceId)
                    .collection(SUBCOLLECTION_BONUS_REQUESTS)
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(queryLimit)
                    .addSnapshotListener { snapshots, error ->
                        if (error != null) {
                            synchronized(regLock) {
                                subReg?.remove()
                                subReg = null
                            }
                            if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                                return@addSnapshotListener
                            }
                            val waitMs = subRetryDelayMs
                            subRetryDelayMs = (subRetryDelayMs * 2).coerceAtMost(20_000L)
                            launch {
                                delay(waitMs)
                                if (isActive) attachSubListener()
                            }
                            return@addSnapshotListener
                        }
                        if (snapshots == null) return@addSnapshotListener
                        subRetryDelayMs = 4_000L
                        val latest = snapshots.documents
                            .asSequence()
                            .mapNotNull { doc -> parseBonusRequestDoc(doc, childDeviceId) }
                            .firstOrNull { req -> requestTypeFilter == null || req.requestType == requestTypeFilter }
                        synchronized(regLock) {
                            subLatest = latest
                            emitNewest()
                        }
                    }
            }
        }
        attachDocListener()
        attachSubListener()
        awaitClose {
            synchronized(regLock) {
                docReg?.remove()
                docReg = null
                subReg?.remove()
                subReg = null
            }
        }
    }

    private fun parseBonusRequestDoc(doc: DocumentSnapshot, fallbackChildId: String): BonusRequest? {
        return parseBonusRequestMap(doc.data, fallbackId = doc.id, fallbackChildId = fallbackChildId)
    }

    private fun parseBonusRequestMap(
        raw: Map<*, *>?,
        fallbackId: String,
        fallbackChildId: String
    ): BonusRequest? {
        if (raw == null) return null
        return runCatching {
            val statusRaw = raw["status"] as? String ?: BonusRequestStatus.PENDING.name
            val status = runCatching { BonusRequestStatus.valueOf(statusRaw) }
                .getOrDefault(BonusRequestStatus.PENDING)
            val typeRaw = raw["requestType"] as? String ?: BonusRequestType.REELS_EXTENSION.name
            val requestType = runCatching { BonusRequestType.valueOf(typeRaw) }
                .getOrDefault(BonusRequestType.REELS_EXTENSION)
            val id = (raw["id"] as? String)?.trim().orEmpty().ifBlank { fallbackId }
            if (id.isBlank()) return@runCatching null
            BonusRequest(
                id = id,
                childDeviceId = (raw["childDeviceId"] as? String)?.takeIf { it.isNotBlank() } ?: fallbackChildId,
                requestedReels = ((raw["requestedReels"] as? Number)?.toInt() ?: 15).coerceAtLeast(0),
                requestedMinutes = ((raw["requestedMinutes"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
                requestType = requestType,
                reason = (raw["reason"] as? String).orEmpty(),
                targetPackage = (raw["targetPackage"] as? String).orEmpty(),
                deviceName = (raw["deviceName"] as? String).orEmpty(),
                targetAppName = (raw["targetAppName"] as? String).orEmpty(),
                usedTodayScreenTimeMs = ((raw["usedTodayScreenTimeMs"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L),
                targetAppUsageMs = ((raw["targetAppUsageMs"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L),
                watchedReelsCount = ((raw["watchedReelsCount"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
                currentLimitValue = ((raw["currentLimitValue"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
                status = status,
                createdAt = (raw["createdAt"] as? Number)?.toLong() ?: 0L,
                resolvedAt = (raw["resolvedAt"] as? Number)?.toLong() ?: 0L
            )
        }.getOrNull()
    }

    suspend fun submitBonusRequest(
        childDeviceId: String,
        requestedReels: Int = 15,
        requestedMinutes: Int = 0,
        requestType: BonusRequestType = BonusRequestType.REELS_EXTENSION,
        reason: String = "Extra Reels requested",
        targetPackage: String = "",
        deviceName: String = "",
        targetAppName: String = "",
        usedTodayScreenTimeMs: Long = 0L,
        targetAppUsageMs: Long = 0L,
        watchedReelsCount: Int = 0,
        currentLimitValue: Int = 0
    ): Result<Unit> = runCatching {
        if (!preferences.isChildPaired()) return@runCatching
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val now = System.currentTimeMillis()
        val canonicalTarget = if (targetPackage.isNotBlank()) {
            SocialAppCatalog.canonicalPackageFor(targetPackage.trim())
        } else {
            ""
        }
        val cleanReels = if (requestType == BonusRequestType.REELS_EXTENSION) requestedReels.coerceIn(1, 200) else 0
        val cleanMinutes = if (requestType == BonusRequestType.APP_ACCESS_MINUTES) requestedMinutes.coerceIn(1, 180) else 0
        if (!isOnline()) {
            error("Internet offline. Connect to internet to send request to Parent.")
        }
        val firebaseAuth = auth()
        if (firebaseAuth != null && firebaseAuth.currentUser == null) {
            runCatching {
                withTimeout(5_000L) {
                    firebaseAuth.signInAnonymously().await()
                }
            }
        }
        val requestId = "req_${now}_${childDeviceId.takeLast(6)}"
        val payload = mapOf(
            "id" to requestId,
            "childDeviceId" to childDeviceId,
            "requestedReels" to cleanReels,
            "requestedMinutes" to cleanMinutes,
            "requestType" to requestType.name,
            "reason" to reason,
            "targetPackage" to canonicalTarget,
            "deviceName" to deviceName,
            "targetAppName" to targetAppName,
            "usedTodayScreenTimeMs" to usedTodayScreenTimeMs.coerceAtLeast(0L),
            "targetAppUsageMs" to targetAppUsageMs.coerceAtLeast(0L),
            "watchedReelsCount" to watchedReelsCount.coerceAtLeast(0),
            "currentLimitValue" to currentLimitValue.coerceAtLeast(0),
            "status" to BonusRequestStatus.PENDING.name,
            "createdAt" to now,
            "resolvedAt" to 0L
        )
        val deviceRef = db.collection(COLLECTION_DEVICES).document(childDeviceId)
        withTimeout(FIRESTORE_TRANSACTION_TIMEOUT_MS) {
            deviceRef.update(
                mapOf(
                    "pendingBonusRequest" to payload,
                    "updatedAt" to now
                )
            ).await()
        }
        // Best-effort history copy in subcollection (if Firestore rules allow subcollection writes)
        runCatching {
            withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
                deviceRef.collection(SUBCOLLECTION_BONUS_REQUESTS)
                    .document(requestId)
                    .set(payload)
                    .await()
            }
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
        val deviceRef = db.collection(COLLECTION_DEVICES).document(childDeviceId)

        withTimeout(FIRESTORE_TRANSACTION_TIMEOUT_MS) {
            db.runTransaction { tx ->
                val deviceSnap = tx.get(deviceRef)
                if (!deviceSnap.exists()) return@runTransaction
                val rawPending = deviceSnap.get("pendingBonusRequest") as? Map<*, *>
                val pendingId = (rawPending?.get("id") as? String)?.trim().orEmpty()
                if (pendingId == request.id) {
                    val existingStatus = (rawPending?.get("status") as? String) ?: BonusRequestStatus.PENDING.name
                    if (existingStatus != BonusRequestStatus.PENDING.name) {
                        return@runTransaction
                    }
                }

                val updatedPendingMap = HashMap<String, Any>().apply {
                    if (pendingId == request.id && rawPending != null) {
                        for ((k, v) in rawPending) {
                            val key = k as? String ?: continue
                            if (v != null) put(key, v)
                        }
                    } else {
                        put("id", request.id)
                        put("childDeviceId", childDeviceId)
                        put("requestedReels", request.requestedReels)
                        put("requestedMinutes", request.requestedMinutes)
                        put("requestType", request.requestType.name)
                        put("reason", request.reason)
                        put("targetPackage", request.targetPackage)
                        put("deviceName", request.deviceName)
                        put("targetAppName", request.targetAppName)
                        put("usedTodayScreenTimeMs", request.usedTodayScreenTimeMs)
                        put("targetAppUsageMs", request.targetAppUsageMs)
                        put("watchedReelsCount", request.watchedReelsCount)
                        put("currentLimitValue", request.currentLimitValue)
                        put("createdAt", request.createdAt)
                    }
                    put("status", newStatus.name)
                    put("resolvedAt", now)
                }

                val canonicalTarget = request.targetPackage.trim()
                    .takeIf { it.isNotBlank() }
                    ?.let { SocialAppCatalog.canonicalPackageFor(it) }
                    .orEmpty()
                val reqReels = request.requestedReels.coerceAtLeast(1)
                val reqMins = request.requestedMinutes.coerceAtLeast(1)

                val updates = HashMap<String, Any>()
                updates["pendingBonusRequest"] = updatedPendingMap
                updates["updatedAt"] = now

                if (approved) {
                    if (request.requestType == BonusRequestType.APP_ACCESS_MINUTES && canonicalTarget.isNotBlank()) {
                        val rawUnlocks = deviceSnap.get("perAppTempUnlockUntilMs") as? Map<*, *>
                        val updatedUnlocks = LinkedHashMap<String, Long>()
                        if (rawUnlocks != null) {
                            for ((k, v) in rawUnlocks) {
                                val key = (k as? String)?.trim().orEmpty()
                                val until = (v as? Number)?.toLong() ?: continue
                                if (key.isNotBlank() && until > now) {
                                    updatedUnlocks[SocialAppCatalog.canonicalPackageFor(key)] = until
                                }
                            }
                        }
                        updatedUnlocks[canonicalTarget] = now + reqMins * 60_000L
                        val rawGrants = deviceSnap.get("perAppTempUnlockGrants") as? Map<*, *>
                        val updatedGrants = LinkedHashMap<String, String>()
                        if (rawGrants != null) {
                            for ((k, v) in rawGrants) {
                                val key = (k as? String)?.trim().orEmpty()
                                val token = (v as? String)?.trim().orEmpty()
                                if (key.isNotBlank() && token.isNotBlank() && updatedUnlocks.containsKey(SocialAppCatalog.canonicalPackageFor(key))) {
                                    updatedGrants[SocialAppCatalog.canonicalPackageFor(key)] = token
                                }
                            }
                        }
                        updatedGrants[canonicalTarget] = "${request.id}:${reqMins * 60_000L}"
                        updates["perAppTempUnlockUntilMs"] = updatedUnlocks
                        updates["perAppTempUnlockGrants"] = updatedGrants
                    } else {
                        val rawLimits = deviceSnap.get("perAppReelsLimits") as? Map<*, *>
                        val customLimits = LinkedHashMap<String, Int>()
                        if (rawLimits != null) {
                            for ((k, v) in rawLimits) {
                                val key = (k as? String)?.trim().orEmpty()
                                val num = (v as? Number)?.toInt() ?: continue
                                if (key.isNotBlank() && num > 0) {
                                    customLimits[SocialAppCatalog.canonicalPackageFor(key)] = num.coerceIn(1, 500)
                                }
                            }
                        }
                        val currentCustom = if (canonicalTarget.isNotBlank()) customLimits[canonicalTarget] else null
                        val serverTotalWatched = (deviceSnap.getLong("dailyReelsCount") ?: 0L).toInt().coerceAtLeast(0)
                        val rawPerAppCounts = deviceSnap.get("perAppReelsCount") as? Map<*, *>
                        val appWatchedCount = if (canonicalTarget.isNotBlank() && rawPerAppCounts != null) {
                            rawPerAppCounts.entries.maxOfOrNull { (k, v) ->
                                val key = (k as? String)?.trim().orEmpty()
                                if (key.isNotBlank() && SocialAppCatalog.canonicalPackageFor(key) == canonicalTarget) {
                                    (v as? Number)?.toInt() ?: 0
                                } else 0
                            } ?: 0
                        } else {
                            0
                        }
                        if (currentCustom != null) {
                            val customBase = maxOf(currentCustom, appWatchedCount)
                            customLimits[canonicalTarget] = (customBase + reqReels).coerceIn(1, 500)
                            updates["perAppReelsLimits"] = customLimits
                        }
                        val serverLimit = (deviceSnap.getLong("reelsLimit") ?: currentReelsLimit.toLong()).toInt()
                        if (serverLimit > 0 && (currentCustom == null || serverTotalWatched >= serverLimit)) {
                            val globalBase = maxOf(serverLimit, serverTotalWatched)
                            updates["reelsLimit"] = (globalBase + reqReels).coerceIn(1, 500)
                        }
                    }
                }
                tx.update(deviceRef, updates)
            }.await()
        }

        // Best-effort subcollection status sync if rules allow subcollection writes
        runCatching {
            withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
                deviceRef.collection(SUBCOLLECTION_BONUS_REQUESTS)
                    .document(request.id)
                    .set(
                        mapOf(
                            "status" to newStatus.name,
                            "resolvedAt" to now
                        ),
                        SetOptions.merge()
                    )
                    .await()
            }
        }
    }

    suspend fun deleteSecurityAlert(childDeviceId: String, alertId: String): Result<Unit> = runCatching {
        if (childDeviceId.isBlank() || alertId.isBlank()) return@runCatching
        val db = firestore() ?: return@runCatching
        withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
            db.collection(COLLECTION_DEVICES)
                .document(childDeviceId)
                .collection(SUBCOLLECTION_SECURITY_ALERTS)
                .document(alertId)
                .delete()
                .await()
        }
    }

    suspend fun clearSecurityAlerts(childDeviceId: String): Result<Unit> = runCatching {
        if (childDeviceId.isBlank()) return@runCatching
        val db = firestore() ?: return@runCatching
        withTimeout(FIRESTORE_TRANSACTION_TIMEOUT_MS) {
            while (true) {
                val snaps = db.collection(COLLECTION_DEVICES)
                    .document(childDeviceId)
                    .collection(SUBCOLLECTION_SECURITY_ALERTS)
                    .limit(200)
                    .get()
                    .await()
                if (snaps.isEmpty) break
                val batch = db.batch()
                snaps.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
                if (snaps.size() < 200) break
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
        var reg: ListenerRegistration? = null
        val regLock = Any()
        var retryDelayMs = 4_000L

        fun attach() {
            synchronized(regLock) {
                if (!isActive) return
                reg?.remove()
                reg = db.collection(COLLECTION_DEVICES)
                    .document(childDeviceId)
                    .collection(SUBCOLLECTION_DAILY_LOGS)
                    .orderBy("date", Query.Direction.DESCENDING)
                    .limit(7)
                    .addSnapshotListener { snapshots, error ->
                        if (error != null) {
                            synchronized(regLock) {
                                reg?.remove()
                                reg = null
                            }
                            val waitMs = retryDelayMs
                            retryDelayMs = (retryDelayMs * 2).coerceAtMost(20_000L)
                            launch {
                                delay(waitMs)
                                if (isActive) attach()
                            }
                            return@addSnapshotListener
                        }
                        if (snapshots == null) return@addSnapshotListener
                        retryDelayMs = 4_000L
                        trySend(snapshots.documents.mapNotNull(::readDailyLog).sortedBy { it.date })
                    }
            }
        }
        attach()
        awaitClose {
            synchronized(regLock) {
                reg?.remove()
                reg = null
            }
        }
    }

    /** Reads a longer history once; the live listener stays at seven days to keep it light. */
    suspend fun loadDailyLogs(childDeviceId: String, days: Int): List<DailyLogPoint>? {
        val db = firestore()?.takeIf { childDeviceId.isNotBlank() } ?: return null
        return runCatching {
            withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
                db.collection(COLLECTION_DEVICES)
                    .document(childDeviceId)
                    .collection(SUBCOLLECTION_DAILY_LOGS)
                    .orderBy("date", Query.Direction.DESCENDING)
                    .limit(days.toLong())
                    .get()
                    .await()
            }.documents.mapNotNull(::readDailyLog)
        }.getOrNull()
    }

    private fun readDailyLog(doc: DocumentSnapshot): DailyLogPoint? = runCatching {
        DailyLogPoint(
            date = doc.getString("date") ?: doc.id,
            dailyReelsCount = (doc.getLong("dailyReelsCount") ?: 0L).toInt(),
            totalScreenTimeMs = doc.getLong("totalScreenTimeMs") ?: 0L,
            wellbeingScore = (doc.getLong("wellbeingScore") ?: 100L).toInt(),
            appUsageMs = (doc.get("socialAppUsageMs") as? Map<*, *>).orEmpty().entries.mapNotNull { (pkg, ms) ->
                val used = (ms as? Number)?.toLong() ?: 0L
                if (pkg is String && used > 0L) pkg to used else null
            }.toMap()
        )
    }.getOrNull()

    suspend fun pushSecurityAlert(childDeviceId: String, alert: SecurityAlert) {
        if (preferences.isPersonalUse()) {
            preferences.appendParentActivityAlert("personal", alert)
            return
        }
        if (!preferences.isChildPaired() || childDeviceId.isBlank()) return
        val db = firestore() ?: return
        val ts = if (alert.timestamp > 0L) alert.timestamp else System.currentTimeMillis()
        val docId = deterministicAlertId(alert.type.name, ts, alert.title, alert.detail)
        val sent = if (isOnline()) {
            runCatching {
                withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
                    db.collection(COLLECTION_DEVICES)
                        .document(childDeviceId)
                        .collection(SUBCOLLECTION_SECURITY_ALERTS)
                        .document(docId)
                        .set(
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
        } else {
            false
        }
        if (!sent) {
            val payload = JSONObject().apply {
                put("docId", docId)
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
        reelsLimit: Int = 0,
        networkStats: List<AppNetworkStats> = emptyList(),
        batteryLevel: Int,
        isCharging: Boolean,
        activeAppPackage: String,
        activeAppName: String,
        extraAppUsageMs: Map<String, Long> = emptyMap(),
        installedApps: InstalledAppInventory? = null,
        includeAppUsageMaps: Boolean = true,
        vpnReady: Boolean? = null
    ): Result<Boolean> = runCatching {
        if (!ChildTelemetryGate.shouldStreamTelemetry(
                role = preferences.getRole(),
                isChildPaired = preferences.isChildPaired(),
                isChildSetupComplete = preferences.isChildSetupComplete(),
                isProtectionEnabled = preferences.isProtectionEnabled()
            ) || preferences.isPendingActivationSync() || !isOnline()
        ) {
            return@runCatching false
        }
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        val now = System.currentTimeMillis()
        val baseSocialMap = dailyUsage.socialUsageMap()
        val fullSocialMap = baseSocialMap.toMutableMap().apply {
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
        val serializedNetwork = if (includeAppUsageMaps) {
            networkStats.take(80).map { item ->
                mapOf(
                    "packageName" to item.packageName,
                    "appName" to item.appName,
                    "wifiBytes" to item.wifiBytes,
                    "mobileBytes" to item.mobileBytes,
                    "isSocialApp" to item.isSocialApp
                )
            }
        } else {
            emptyList()
        }

        val perAppReelsMap = dailyUsage.perAppReelsMap()
        val hw = preferences.readDeviceHardwareSnapshot()
        val summaryUpdate = mutableMapOf<String, Any>(
            "childSetupComplete" to true,
            "currentDateKey" to dateKey,
            "dailyReelsCount" to dailyUsage.dailyReelsCount,
            "perAppReelsCount" to perAppReelsMap,
            "totalScreenTimeMs" to dailyUsage.totalScreenTimeMs,
            "doomscrollBursts" to dailyUsage.doomscrollBursts,
            "wellbeingScore" to wellbeingScore,
            "activeAppPackage" to activeAppPackage,
            "activeAppName" to activeAppName,
            "lastTelemetryAt" to now
        )
        if (includeAppUsageMaps) {
            summaryUpdate["networkStats"] = serializedNetwork
            summaryUpdate["socialAppUsageMs"] = if (extraAppUsageMs.isNotEmpty()) fullSocialMap else baseSocialMap
        }
        if (installedApps != null) {
            summaryUpdate["installedMonitoredApps"] = installedApps.apps
            summaryUpdate["installedGamePackages"] = installedApps.gamePackages.sorted()
            summaryUpdate["installedSocialPackages"] = installedApps.socialPackages.sorted()
            summaryUpdate["installedAppIcons"] = installedApps.icons
        }
        if (batteryLevel in 0..100) {
            summaryUpdate["batteryLevel"] = batteryLevel
            summaryUpdate["isCharging"] = isCharging
        }
        if (vpnReady != null) {
            summaryUpdate["vpnReady"] = vpnReady
        }
        if (hw.manufacturer.isNotBlank()) summaryUpdate["deviceManufacturer"] = hw.manufacturer
        if (hw.model.isNotBlank()) summaryUpdate["deviceModel"] = hw.model
        if (hw.androidVersion.isNotBlank()) summaryUpdate["androidVersion"] = hw.androidVersion

        withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
            db.collection(COLLECTION_DEVICES)
                .document(childDeviceId)
                .update(summaryUpdate)
                .await()
            preferences.setPendingActivationSync(false)
            val logPayload = mutableMapOf<String, Any>(
                "date" to dateKey,
                "dailyReelsCount" to dailyUsage.dailyReelsCount,
                "perAppReelsCount" to perAppReelsMap,
                "totalScreenTimeMs" to dailyUsage.totalScreenTimeMs,
                "doomscrollBursts" to dailyUsage.doomscrollBursts,
                "wellbeingScore" to wellbeingScore,
                "updatedAt" to now
            )
            if (includeAppUsageMaps) {
                logPayload["networkStats"] = serializedNetwork
                logPayload["socialAppUsageMs"] = if (extraAppUsageMs.isNotEmpty()) fullSocialMap else baseSocialMap
            }
            db.collection(COLLECTION_DEVICES)
                .document(childDeviceId)
                .collection(SUBCOLLECTION_DAILY_LOGS)
                .document(dateKey)
                .set(logPayload, SetOptions.merge())
                .await()
        }

        dailyUsageDao.markSyncedIfUnchanged(
            date = dateKey,
            expectedReelsCount = dailyUsage.dailyReelsCount,
            expectedBursts = dailyUsage.doomscrollBursts,
            expectedUpdatedAt = dailyUsage.lastUpdatedAt
        )
        if (includeAppUsageMaps) {
            networkUsageDao.markDateSynced(dateKey)
        }
        true
    }

    suspend fun pushEmergencyUnlock(childDeviceId: String, unlockedUntilMs: Long) {
        val now = System.currentTimeMillis()
        val currentSeq = policyDao.getPolicy()?.lockSequence ?: 0L
        val result = if (isOnline()) {
            runCatching {
                val db = firestore() ?: error("Cloud Firestore is not initialized")
                val deviceRef = db.collection(COLLECTION_DEVICES).document(childDeviceId)
                withTimeout(FIRESTORE_TRANSACTION_TIMEOUT_MS) {
                    db.runTransaction { tx ->
                        val snap = tx.get(deviceRef)
                        if (!snap.exists()) return@runTransaction
                        val serverSeq = snap.getLong("lockSequence") ?: 0L
                        val nextSeq = maxOf(serverSeq, currentSeq) + 1L
                        tx.update(
                            deviceRef,
                            mapOf(
                                "isDeviceLocked" to false,
                                "emergencyUnlockedUntilMs" to unlockedUntilMs,
                                "lockUpdatedAt" to now,
                                "lockSequence" to nextSeq,
                                "updatedAt" to now
                            )
                        )
                    }.await()
                }
            }
        } else {
            Result.failure(IllegalStateException("Offline"))
        }
        if (result.isFailure) {
            val payload = JSONObject().apply {
                put("unlockedUntilMs", unlockedUntilMs)
                put("lockUpdatedAt", now)
                put("lockSequence", currentSeq)
            }.toString()
            pendingSyncEventDao.insert(
                PendingSyncEventEntity(
                    eventType = EVENT_EMERGENCY_UNLOCK,
                    payloadJson = payload,
                    createdAt = now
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

    suspend fun flushPendingEvents(childDeviceId: String) = flushMutex.withLock {
        val db = firestore() ?: return
        if (childDeviceId.isBlank() || !preferences.isChildPaired() || !isOnline()) return
        val deviceExists = withTimeoutOrNull(FIRESTORE_WRITE_TIMEOUT_MS) {
            runCatching { db.collection(COLLECTION_DEVICES).document(childDeviceId).get(Source.SERVER).await().exists() }.getOrNull()
        } ?: return
        if (!deviceExists) return

        val policyReelsLimit = policyDao.getPolicy()?.reelsLimit ?: 0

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
                "perAppReelsCount" to entry.perAppReelsMap(),
                "totalScreenTimeMs" to entry.totalScreenTimeMs,
                "doomscrollBursts" to entry.doomscrollBursts,
                "wellbeingScore" to score,
                "socialAppUsageMs" to entry.socialUsageMap() + entry.appUsageMap(),
                "networkStats" to networkList.take(80).map { item ->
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
                    db.collection(COLLECTION_DEVICES)
                        .document(childDeviceId)
                        .collection(SUBCOLLECTION_DAILY_LOGS)
                        .document(entry.date)
                        .set(payload, SetOptions.merge())
                        .await()
                }
            }
            if (result.isSuccess) {
                dailyUsageDao.markSyncedIfUnchanged(
                    date = entry.date,
                    expectedReelsCount = entry.dailyReelsCount,
                    expectedBursts = entry.doomscrollBursts,
                    expectedUpdatedAt = entry.lastUpdatedAt
                )
                networkUsageDao.markDateSynced(entry.date)
            }
        }

        // Flush queued command/alert events
        val events = pendingSyncEventDao.getAll()
        val nowMs = System.currentTimeMillis()
        val staleCutoffMs = nowMs - 7L * 24L * 3_600_000L
        for (event in events) {
            if (!preferences.isChildPaired()) break
            if (event.createdAt < staleCutoffMs) {
                pendingSyncEventDao.deleteById(event.id)
                continue
            }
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
                            val lockTs = json.optLong("lockUpdatedAt", System.currentTimeMillis())
                            val queuedSeq = json.optLong("lockSequence", 0L)
                            if (until > nowMs) {
                                val devRef = db.collection(COLLECTION_DEVICES).document(childDeviceId)
                                db.runTransaction { tx ->
                                    val snap = tx.get(devRef)
                                    if (!snap.exists()) return@runTransaction
                                    val serverSeq = snap.getLong("lockSequence") ?: 0L
                                    if (queuedSeq > 0L && serverSeq > queuedSeq) return@runTransaction
                                    val nextSeq = maxOf(serverSeq, queuedSeq) + 1L
                                    tx.update(
                                        devRef,
                                        mapOf(
                                            "isDeviceLocked" to false,
                                            "emergencyUnlockedUntilMs" to until,
                                            "lockUpdatedAt" to lockTs,
                                            "lockSequence" to nextSeq,
                                            "updatedAt" to System.currentTimeMillis()
                                        )
                                    )
                                }.await()
                            }
                        }
                        EVENT_TAMPER_ALERT -> {
                            val ts = json.optLong("timestamp", event.createdAt)
                            val detail = json.optString("detail")
                            val docId = json.optString("docId").ifBlank {
                                deterministicAlertId(SecurityAlertType.TAMPER_ATTEMPT.name, ts, "Settings Tamper Blocked", detail)
                            }
                            db.collection(COLLECTION_DEVICES)
                                .document(childDeviceId)
                                .collection(SUBCOLLECTION_SECURITY_ALERTS)
                                .document(docId)
                                .set(
                                    mapOf(
                                        "type" to SecurityAlertType.TAMPER_ATTEMPT.name,
                                        "title" to "Settings Tamper Blocked",
                                        "detail" to detail,
                                        "timestamp" to ts
                                    )
                                )
                                .await()
                        }
                        EVENT_SECURITY_ALERT -> {
                            val type = json.optString("type", SecurityAlertType.TAMPER_ATTEMPT.name)
                            val title = json.optString("title", "Security Event")
                            val detail = json.optString("detail")
                            val ts = json.optLong("timestamp", event.createdAt)
                            val docId = json.optString("docId").ifBlank {
                                deterministicAlertId(type, ts, title, detail)
                            }
                            db.collection(COLLECTION_DEVICES)
                                .document(childDeviceId)
                                .collection(SUBCOLLECTION_SECURITY_ALERTS)
                                .document(docId)
                                .set(
                                    mapOf(
                                        "type" to type,
                                        "title" to title,
                                        "detail" to detail,
                                        "timestamp" to ts
                                    )
                                )
                                .await()
                        }
                        else -> Unit
                    }
                }
            }
            val code = (result.exceptionOrNull() as? FirebaseFirestoreException)?.code
            val shouldDrop = result.isSuccess ||
                code == FirebaseFirestoreException.Code.NOT_FOUND ||
                code == FirebaseFirestoreException.Code.PERMISSION_DENIED
            if (shouldDrop) {
                pendingSyncEventDao.deleteById(event.id)
            }
        }
    }

    private fun deterministicAlertId(type: String, ts: Long, title: String, detail: String): String {
        val hash = "$type|$title|$detail".hashCode().toUInt().toString(16)
        return "alert_${type}_${ts}_$hash"
    }

    private suspend fun ensureAnonymousUserSignedIn() {
        val firebaseAuth = auth() ?: return
        if (firebaseAuth.currentUser == null) {
            runCatching {
                withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
                    firebaseAuth.signInAnonymously().await()
                }
            }
        }
    }

    private suspend fun updateDeviceFieldsWithRetry(
        childDeviceId: String,
        fields: Map<String, Any>,
        maxAttempts: Int = 3
    ): Result<Unit> {
        var lastResult: Result<Unit> = Result.failure(IllegalStateException("Update not attempted"))
        val attempts = maxAttempts.coerceAtLeast(1)
        for (attempt in 0 until attempts) {
            lastResult = updateDeviceFields(childDeviceId, fields)
            if (lastResult.isSuccess) return lastResult
            if (attempt + 1 < attempts) {
                delay(450L * (attempt + 1))
            }
        }
        return lastResult
    }

    private suspend fun updateDeviceFields(childDeviceId: String, fields: Map<String, Any>): Result<Unit> = runCatching {
        val db = firestore() ?: error("Cloud Firestore is not initialized")
        ensureAnonymousUserSignedIn()
        try {
            withTimeout(FIRESTORE_WRITE_TIMEOUT_MS) {
                db.collection(COLLECTION_DEVICES)
                    .document(childDeviceId)
                    .update(fields)
                    .await()
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            // Firestore keeps the write and sends it once the connection is back.
            throw java.io.IOException("Slow connection. The change will be sent as soon as you are online.", e)
        }
    }

    private fun parseCatalogEntry(doc: DocumentSnapshot): ChildDeviceCatalogEntry? {
        val archivedParentId = doc.getString("archivedParentId")?.takeIf { it.isNotBlank() } ?: return null
        val activeParentId = doc.getString("parentId")?.takeIf { it.isNotBlank() }
        if (activeParentId != null) return null
        // Older versions kept phones whose app is gone.
        if (doc.getString("unlinkedReason") == REASON_CHILD_UNINSTALL) return null
        val childId = doc.getString("childDeviceId") ?: doc.id
        val blockedList = (doc.get("blockedPackages") as? List<*>)
            ?.mapNotNull { it as? String }?.toSet() ?: emptySet()
        val internetBlockedList = (doc.get("internetBlockedPackages") as? List<*>)
            ?.mapNotNull { it as? String }?.toSet() ?: emptySet()
        val blockedDomainsList = (doc.get("blockedDomains") as? List<*>)
            ?.mapNotNull { it as? String }?.toSet() ?: emptySet()
        val studyBlockedList = parseCanonicalPackageSet(doc, "studyModeBlockedPackages")
        val cutSocialList = parseCanonicalPackageSet(doc, "cutSocialInternetPackages")
        val explicitSocialWeb = doc.getBoolean("blockSocialWebExplicit") ?: false
        val schedulesJson = doc.getString("schedulesJson").orEmpty()

        return ChildDeviceCatalogEntry(
            childDeviceId = childId,
            parentId = archivedParentId,
            deviceName = doc.getString("deviceName") ?: "Child Device",
            deviceManufacturer = doc.getString("deviceManufacturer").orEmpty(),
            deviceModel = doc.getString("deviceModel").orEmpty(),
            productName = doc.getString("productName").orEmpty(),
            androidVersion = doc.getString("androidVersion").orEmpty(),
            phoneFinish = doc.getString("phoneFinish").orEmpty(),
            devicePhotoBase64 = doc.getString("devicePhotoBase64").orEmpty(),
            pairedAt = doc.getLong("pairedAt") ?: 0L,
            unlinkedAt = doc.getLong("unlinkedAt") ?: (doc.getLong("updatedAt") ?: 0L),
            unlinkedReason = doc.getString("unlinkedReason").orEmpty(),
            reelsLimit = (doc.getLong("reelsLimit") ?: 0L).toInt().coerceIn(0, 500),
            perAppReelsLimits = parseIntMapField(doc, "perAppReelsLimits"),
            perAppTimeLimitsMinutes = parseIntMapField(doc, "perAppTimeLimitsMinutes", 1440),
            blockedPackages = blockedList,
            blockedDomains = blockedDomainsList,
            internetBlockedPackages = internetBlockedList,
            dnsFilterEnabled = doc.getBoolean("dnsFilterEnabled") ?: true,
            blockSocialWeb = explicitSocialWeb && (doc.getBoolean("blockSocialWeb") ?: false),
            blockAdultDomains = doc.getBoolean("blockAdultDomains") ?: true,
            studyModeBlockedPackages = studyBlockedList,
            cutSocialInternetPackages = cutSocialList,
            hideAppMode = HideAppMode.fromRaw(
                raw = doc.getString("hideAppMode"),
                fallbackHidden = doc.getBoolean("hideAppIcon") ?: false
            ),
            doomscrollGuardEnabled = doc.getBoolean("doomscrollGuardEnabled") ?: true,
            doomscrollReelsThreshold = DoomscrollLimit.fromStored(doc.getLong("doomscrollReelsThreshold")),
            prayerReminders = PrayerReminderSettings.decode(doc.getString("prayerRemindersConfig").orEmpty()),
            youtubeStudyModeEnabled = doc.getBoolean("youtubeStudyModeEnabled") ?: false,
            browserStudyModeEnabled = doc.getBoolean("browserStudyModeEnabled") ?: false,
            examModeEnabled = doc.getBoolean("examModeEnabled") ?: false,
            examDateMs = doc.getLong("examDateMs") ?: 0L,
            requirePinAfterBoot = doc.getBoolean("requirePinAfterBoot") ?: true,
            blockPowerMenu = doc.getBoolean("blockPowerMenu") ?: true,
            antiBypassGuardEnabled = doc.getBoolean("antiBypassGuardEnabled") ?: true,
            schedules = ScheduleCodec.decode(schedulesJson)
        )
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
        val studyBlockedList = parseCanonicalPackageSet(doc, "studyModeBlockedPackages")
        val cutSocialList = parseCanonicalPackageSet(doc, "cutSocialInternetPackages")
        val perAppReelsLimits = parseIntMapField(doc, "perAppReelsLimits")
        val rawTempUnlockUntilMs = parseLongMapField(doc, "perAppTempUnlockUntilMs")
        val tempUnlockGrants = parseStringMapField(doc, "perAppTempUnlockGrants")
        val isLocalChild = preferences.isChildPaired() &&
            childId == preferences.getOrCreateChildDeviceId()
        val perAppTempUnlockUntilMs = if (isLocalChild && tempUnlockGrants.isNotEmpty()) {
            val anchored = LinkedHashMap<String, Long>(rawTempUnlockUntilMs)
            for ((pkg, grantToken) in tempUnlockGrants) {
                val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
                val rawUntil = rawTempUnlockUntilMs[canonical] ?: continue
                anchored[canonical] = preferences.resolveAnchoredTempUnlockUntilMs(
                    childId = childId,
                    canonicalPkg = canonical,
                    grantToken = grantToken,
                    fallbackUntilMs = rawUntil
                )
            }
            anchored
        } else {
            rawTempUnlockUntilMs
        }
        val schedulesJson = doc.getString("schedulesJson").orEmpty()

        val explicitSocialWeb = doc.getBoolean("blockSocialWebExplicit") ?: false
        val blockSocialWeb = explicitSocialWeb && (doc.getBoolean("blockSocialWeb") ?: false)
        val childSetupComplete = doc.getBoolean("childSetupComplete") ?: true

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
            parentNickname = doc.getString("parentNickname").orEmpty(),
            parentAvatarBase64 = doc.getString("parentAvatarBase64").orEmpty(),
            parentPinHash = doc.getString("parentPinHash").orEmpty(),
            reelsLimit = (doc.getLong("reelsLimit") ?: 0L).toInt().coerceIn(0, 500),
            perAppReelsLimits = perAppReelsLimits,
            perAppTimeLimitsMinutes = parseIntMapField(doc, "perAppTimeLimitsMinutes", 1440),
            perAppTempUnlockUntilMs = perAppTempUnlockUntilMs,
            isDeviceLocked = doc.getBoolean("isDeviceLocked") ?: false,
            studyModeEnabled = doc.getBoolean("studyModeEnabled") ?: false,
            youtubeStudyModeEnabled = doc.getBoolean("youtubeStudyModeEnabled") ?: false,
            browserStudyModeEnabled = doc.getBoolean("browserStudyModeEnabled") ?: false,
            examModeEnabled = doc.getBoolean("examModeEnabled") ?: false,
            examDateMs = doc.getLong("examDateMs") ?: 0L,
            studyModeBlockedPackages = studyBlockedList,
            cutAllSocialInternet = doc.getBoolean("cutAllSocialInternet") ?: false,
            cutSocialInternetPackages = cutSocialList,
            blockedPackages = blockedList,
            internetBlockedPackages = internetBlockedList,
            emergencyUnlockedUntilMs = doc.getLong("emergencyUnlockedUntilMs") ?: 0L,
            dnsFilterEnabled = doc.getBoolean("dnsFilterEnabled") ?: true,
            blockSocialWeb = blockSocialWeb,
            blockAdultDomains = doc.getBoolean("blockAdultDomains") ?: true,
            blockedDomains = blockedDomainsList,
            doomscrollGuardEnabled = doc.getBoolean("doomscrollGuardEnabled") ?: true,
            doomscrollReelsThreshold = DoomscrollLimit.fromStored(doc.getLong("doomscrollReelsThreshold")),
            prayerReminders = PrayerReminderSettings.decode(doc.getString("prayerRemindersConfig").orEmpty()),
            mindfulBreakUntilMs = doc.getLong("mindfulBreakUntilMs") ?: 0L,
            hideAppIcon = doc.getBoolean("hideAppIcon") ?: false,
            hideAppMode = HideAppMode.fromRaw(
                raw = doc.getString("hideAppMode"),
                fallbackHidden = doc.getBoolean("hideAppIcon") ?: false
            ),
            protectionEnabled = doc.getBoolean("protectionEnabled") ?: true,
            childSetupComplete = childSetupComplete,
            requirePinAfterBoot = doc.getBoolean("requirePinAfterBoot") ?: true,
            blockPowerMenu = doc.getBoolean("blockPowerMenu") ?: true,
            antiBypassGuardEnabled = doc.getBoolean("antiBypassGuardEnabled") ?: true,
            lockUpdatedAt = doc.getLong("lockUpdatedAt") ?: 0L,
            lockSequence = doc.getLong("lockSequence") ?: 0L,
            schedules = ScheduleCodec.decode(schedulesJson),
            pairedAt = doc.getLong("pairedAt") ?: 0L,
            updatedAt = doc.getLong("updatedAt") ?: 0L
        )
    }

    private fun parseDashboardState(doc: DocumentSnapshot): ChildDeviceDashboardState? {
        val policy = parsePolicy(doc) ?: return null
        val todayKey = AppPreferences.todayDateKey()
        val remoteDateKey = doc.getString("currentDateKey") ?: todayKey
        val lastTelemetryAt = doc.getLong("lastTelemetryAt") ?: 0L
        val isToday = remoteDateKey == todayKey ||
            (lastTelemetryAt > 0L && AppPreferences.todayDateKey(lastTelemetryAt) == todayKey)

        val reelsCount = if (isToday) (doc.getLong("dailyReelsCount") ?: 0L).toInt() else 0
        val perAppReelsCount = if (isToday) parseIntMapField(doc, "perAppReelsCount") else emptyMap()
        val installedApps = parseStringMapField(doc, "installedMonitoredApps")
        fun installedPackages(field: String): Set<String>? =
            (doc.get(field) as? List<*>)?.filterIsInstance<String>()
                ?.map(SocialAppCatalog::canonicalPackageFor)?.filterTo(linkedSetOf()) { it in installedApps }
        val games = installedPackages("installedGamePackages").orEmpty()
        val social = installedPackages("installedSocialPackages")
            ?: SocialAppCatalog.socialPackagesFor(installedApps, games)
        val totalScreenTime = if (isToday) (doc.getLong("totalScreenTimeMs") ?: 0L) else 0L

        val rawSocialMap = doc.get("socialAppUsageMs") as? Map<*, *>
        val socialUsage = buildMap {
            if (isToday && rawSocialMap != null) {
                for ((k, v) in rawSocialMap) {
                    val pkg = k as? String ?: continue
                    val value = (v as? Number)?.toLong() ?: continue
                    val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
                    put(canonical, maxOf(this[canonical] ?: 0L, value))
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
            activeAppName = doc.getString("activeAppName") ?: "Idle",
            vpnReady = if (doc.contains("vpnReady")) doc.getBoolean("vpnReady") else null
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

        val latestBonusRequest = parseBonusRequestMap(
            raw = doc.get("pendingBonusRequest") as? Map<*, *>,
            fallbackId = "",
            fallbackChildId = doc.id
        )

        return ChildDeviceDashboardState(
            policy = policy,
            presence = presence,
            dailyReelsCount = reelsCount,
            perAppReelsCount = perAppReelsCount,
            installedApps = installedApps,
            installedAppIcons = parseStringMapField(doc, "installedAppIcons").filterKeys { it in installedApps },
            installedGamePackages = games,
            installedSocialPackages = social,
            totalScreenTimeMs = totalScreenTime,
            socialAppUsageMs = socialUsage,
            appNetworkStats = networkStats,
            wellbeingScore = wellbeingScore,
            lastTelemetryAt = doc.getLong("lastTelemetryAt") ?: 0L,
            latestBonusRequest = latestBonusRequest
        )
    }

    private fun parseCanonicalPackageSet(doc: DocumentSnapshot, field: String): Set<String> {
        return (doc.get(field) as? List<*>)
            ?.mapNotNull { it as? String }
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.map { SocialAppCatalog.canonicalPackageFor(it) }
            ?.toSet() ?: emptySet()
    }

    private fun parseIntMapField(doc: DocumentSnapshot, field: String, maximum: Int = Int.MAX_VALUE): Map<String, Int> {
        val raw = doc.get(field) as? Map<*, *> ?: return emptyMap()
        val out = LinkedHashMap<String, Int>()
        for ((k, v) in raw) {
            val key = (k as? String)?.trim().orEmpty()
            val value = (v as? Number)?.toInt() ?: continue
            if (key.isNotBlank() && value in 1..maximum) {
                val canonical = SocialAppCatalog.canonicalPackageFor(key)
                out[canonical] = maxOf(out[canonical] ?: 0, value)
            }
        }
        return out
    }

    private fun parseLongMapField(doc: DocumentSnapshot, field: String): Map<String, Long> {
        val raw = doc.get(field) as? Map<*, *> ?: return emptyMap()
        val out = LinkedHashMap<String, Long>()
        for ((k, v) in raw) {
            val key = (k as? String)?.trim().orEmpty()
            val value = (v as? Number)?.toLong() ?: continue
            if (key.isNotBlank() && value > 0L) {
                val canonical = SocialAppCatalog.canonicalPackageFor(key)
                out[canonical] = maxOf(out[canonical] ?: 0L, value)
            }
        }
        return out
    }

    private fun parseStringMapField(doc: DocumentSnapshot, field: String): Map<String, String> {
        val raw = doc.get(field) as? Map<*, *> ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for ((k, v) in raw) {
            val key = (k as? String)?.trim().orEmpty()
            val value = (v as? String)?.trim().orEmpty()
            if (key.isNotBlank() && value.isNotBlank()) {
                val canonical = SocialAppCatalog.canonicalPackageFor(key)
                out[canonical] = value
            }
        }
        return out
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
        private const val PAIRING_CODE_TTL_MS = 2 * 60 * 60_000L
        const val REASON_CHILD_UNINSTALL = "child_uninstall"
        private const val INVITE_LINK_TTL_MS = 24 * 60 * 60_000L
        private const val PAIRING_CLOCK_SKEW_TOLERANCE_MS = 5 * 60_000L
        private const val FIRESTORE_WRITE_TIMEOUT_MS = 6_500L
        private const val UNLINK_CONFIRMATIONS = 2
        private const val UNLINK_CONFIRM_DELAY_MS = 1_200L
        private const val FIRESTORE_TRANSACTION_TIMEOUT_MS = 10_000L
    }
}

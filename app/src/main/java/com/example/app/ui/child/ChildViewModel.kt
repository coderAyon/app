package com.example.app.ui.child

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.DailyUsageDao
import com.example.app.data.local.PolicyDao
import com.example.app.data.local.PolicyEntity
import com.example.app.data.remote.FirebaseRepository
import com.example.app.data.remote.UsageStatsCollector
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.BonusRequestStatus
import com.example.app.domain.model.BonusRequestType
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ChildPermissionType
import com.example.app.domain.model.ChildPolicySyncEvent
import com.example.app.domain.model.HideAppMode
import com.example.app.domain.model.PermissionCheckItem
import com.example.app.domain.model.PermissionRetentionPolicy
import com.example.app.domain.model.PinHasher
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.domain.model.WellbeingScorer
import com.example.app.service.accessibility.GuardianAccessibilityService
import com.example.app.service.admin.DeviceAdminHelper
import com.example.app.service.monitor.AppIconManager
import com.example.app.service.monitor.BootPinGuard
import com.example.app.service.monitor.ChildUnlinkManager
import com.example.app.service.monitor.GuardianForegroundService
import com.example.app.service.monitor.ShieldNotificationHiderService
import com.example.app.service.vpn.SmartControlVpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ChildScreenStage {
    PAIRING,
    SETUP_WIZARD,
    PROTECTED_IDLE
}

data class ChildUiState(
    val stage: ChildScreenStage = ChildScreenStage.PAIRING,
    val deviceName: String = "",
    val childDeviceId: String = "",
    val parentNickname: String = "",
    val parentAvatarBase64: String = "",
    val hardwareManufacturer: String = "",
    val hardwareModel: String = "",
    val hardwareAndroidVersion: String = "",
    val isPairingLoading: Boolean = false,
    val pairingError: String? = null,
    val pairingAttemptSeq: Long = 0L,
    val isRequestingBonus: Boolean = false,
    val permissions: List<PermissionCheckItem> = emptyList(),
    val policy: ChildDevicePolicy? = null,
    val dailyReelsCount: Int = 0,
    val perAppReelsCount: Map<String, Int> = emptyMap(),
    val totalScreenTimeMs: Long = 0L,
    val wellbeingScore: Int = 100,
    val isVpnActive: Boolean = false,
    val bonusRequestMessage: String? = null,
    val latestBonusStatus: BonusRequestStatus? = null,
    val pinDialogError: String? = null,
    val justPairedRevealPending: Boolean = false
) {
    val allMandatoryGranted: Boolean
        get() = permissions.filter { it.isMandatory }.all { it.isGranted }

    val grantedCount: Int
        get() = permissions.count { it.isGranted }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChildViewModel(
    application: Application,
    private val preferences: AppPreferences,
    private val policyDao: PolicyDao,
    private val dailyUsageDao: DailyUsageDao,
    private val firebaseRepository: FirebaseRepository,
    private val usageStatsCollector: UsageStatsCollector,
    private val childUnlinkManager: ChildUnlinkManager
) : AndroidViewModel(application) {

    private val appContext: Application get() = getApplication()
    private val hardwareSnapshot = preferences.readDeviceHardwareSnapshot()
    private val _permissionsFlow = MutableStateFlow(buildPermissionList())
    private val _transientState = MutableStateFlow(
        TransientChildState(
            deviceName = preferences.getChildDeviceName(),
            childDeviceId = preferences.getOrCreateChildDeviceId(),
            inSetupReview = false
        )
    )

    private val todayKeyFlow = MutableStateFlow(AppPreferences.todayDateKey())
    private var pairingJob: Job? = null
    private val activationSyncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastActivationSelfHealElapsedMs: Long = 0L

    init {
        if (preferences.isChildPaired() && preferences.isChildSetupComplete()) {
            runCatching { GuardianForegroundService.start(appContext) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { firebaseRepository.flushPendingRemoteUnlinks() }
        }
        viewModelScope.launch {
            while (true) {
                delay(60_000L)
                todayKeyFlow.value = AppPreferences.todayDateKey()
            }
        }
        viewModelScope.launch {
            preferences.childPairedFlow
                .flatMapLatest { paired ->
                    if (!paired) {
                        _transientState.update {
                            it.copy(
                                deviceName = preferences.getChildDeviceName(),
                                childDeviceId = preferences.getOrCreateChildDeviceId(),
                                isPairingLoading = false,
                                pairingError = null,
                                inSetupReview = false,
                                isRequestingBonus = false,
                                latestBonusStatus = null,
                                bonusRequestMessage = null,
                                pinDialogError = null,
                                justPairedRevealPending = false
                            )
                        }
                        flowOf(null)
                    } else {
                        firebaseRepository.observeChildPolicyEvents(
                            preferences.getOrCreateChildDeviceId()
                        )
                    }
                }
                .collect { event ->
                    when (event) {
                        is ChildPolicySyncEvent.Updated -> {
                            if (!preferences.isChildPaired()) return@collect
                            val remotePolicy = event.policy
                            policyDao.upsertRemotePolicyPreservingLocalWindows(
                                PolicyEntity.fromDomain(remotePolicy)
                            )
                            val rawLocal = policyDao.getPolicy()?.toDomain() ?: remotePolicy
                            val localSetupCompleted = preferences.isChildSetupComplete()
                            val needsRemoteHeal = localSetupCompleted &&
                                (!remotePolicy.childSetupComplete ||
                                    (preferences.isPendingActivationSync() && !remotePolicy.protectionEnabled))
                            val updatedLocal = if (needsRemoteHeal) {
                                // Remote still holds pre-activation (setup=false, protection=false) state;
                                // keep protection ON until remote acknowledges setup completion.
                                if (!preferences.isProtectionEnabled()) {
                                    preferences.setProtectionEnabled(true)
                                }
                                val healed = rawLocal.copy(
                                    childSetupComplete = true,
                                    protectionEnabled = true
                                )
                                policyDao.upsertPolicy(PolicyEntity.fromDomain(healed))
                                healed
                            } else {
                                preferences.setProtectionEnabled(rawLocal.protectionEnabled)
                                rawLocal
                            }
                            if (needsRemoteHeal) {
                                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                                if (nowElapsed - lastActivationSelfHealElapsedMs >= 8_000L) {
                                    lastActivationSelfHealElapsedMs = nowElapsed
                                    triggerRemoteActivationSync(
                                        childId = preferences.getOrCreateChildDeviceId(),
                                        includeInstalledApps = false
                                    )
                                }
                            }
                            val effectiveHideMode = updatedLocal.effectiveHideAppMode()
                            preferences.setChildHideAppMode(effectiveHideMode)
                            if (!updatedLocal.protectionEnabled) {
                                SmartControlVpnService.stop(appContext)
                            }
                            if (localSetupCompleted) {
                                runCatching { GuardianForegroundService.syncProtectionState(appContext) }
                            }
                            withContext(Dispatchers.IO) {
                                AppIconManager.syncLauncherVisibility(
                                    context = appContext,
                                    hideAppMode = effectiveHideMode,
                                    hideAppIcon = updatedLocal.hideAppIcon,
                                    role = preferences.getRole(),
                                    isChildPaired = preferences.isChildPaired()
                                )
                            }
                        }

                        ChildPolicySyncEvent.UnlinkedByParent -> {
                            childUnlinkManager.unlinkLocally(deleteRemoteDocument = false)
                        }

                        null -> Unit
                    }
                }
        }
        viewModelScope.launch {
            preferences.childPairedFlow
                .flatMapLatest { paired ->
                    if (!paired) {
                        lastReelsBonusSubmittedAtMs = System.currentTimeMillis()
                        flowOf(null)
                    } else {
                        firebaseRepository.observeChildLatestBonusRequest(
                            childDeviceId = preferences.getOrCreateChildDeviceId(),
                            requestTypeFilter = BonusRequestType.REELS_EXTENSION
                        )
                    }
                }
                .collect { req ->
                    if (req == null) return@collect
                    if (req.requestType != BonusRequestType.REELS_EXTENSION) return@collect
                    if (req.status == BonusRequestStatus.PENDING) {
                        lastReelsBonusSubmittedAtMs = minOf(
                            lastReelsBonusSubmittedAtMs.takeIf { it > 0L } ?: req.createdAt,
                            req.createdAt
                        )
                        _transientState.update {
                            it.copy(
                                latestBonusStatus = BonusRequestStatus.PENDING,
                                bonusRequestMessage = "Request sent to Parent!"
                            )
                        }
                    } else if (req.createdAt >= lastReelsBonusSubmittedAtMs - 5_000L ||
                        req.resolvedAt >= lastReelsBonusSubmittedAtMs
                    ) {
                        val statusMsg = if (req.status == BonusRequestStatus.APPROVED) {
                            "Approved! +${req.requestedReels} extra Reels granted."
                        } else {
                            "Parent rejected your request."
                        }
                        _transientState.update {
                            it.copy(
                                isRequestingBonus = false,
                                latestBonusStatus = req.status,
                                bonusRequestMessage = statusMsg
                            )
                        }
                    }
                }
        }
    }

    private val bindingAndPolicyFlow = combine(
        preferences.childPairedFlow,
        preferences.setupCompleteFlow,
        policyDao.observePolicy()
    ) { paired, setupComplete, policyEntity ->
        Triple(paired, setupComplete, policyEntity)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ChildUiState> = combine(
        _transientState,
        _permissionsFlow,
        bindingAndPolicyFlow,
        todayKeyFlow.flatMapLatest { key -> dailyUsageDao.observeByDate(key) },
        SmartControlVpnService.isVpnRunning
    ) { transient, perms, (paired, setupComplete, policyEntity), dailyEntity, vpnActive ->
        val stage = when {
            !paired -> ChildScreenStage.PAIRING
            !setupComplete || transient.inSetupReview -> ChildScreenStage.SETUP_WIZARD
            else -> ChildScreenStage.PROTECTED_IDLE
        }

        val policy = policyEntity?.toDomain()
        val effectiveDeviceName = policy?.deviceName?.takeIf { it.isNotBlank() } ?: transient.deviceName
        val effectiveParentName = policy?.parentNickname?.takeIf { it.isNotBlank() }
            ?: preferences.getChildDisplayParentNickname().ifBlank { "Parent" }
        val effectiveParentAvatar = policy?.parentAvatarBase64?.takeIf { it.isNotBlank() }
            ?: preferences.getChildDisplayParentAvatar()
        val reelsCount = dailyEntity?.dailyReelsCount ?: 0
        val perAppReels = dailyEntity?.perAppReelsMap().orEmpty()
        val screenTimeMs = dailyEntity?.totalScreenTimeMs ?: 0L
        val bursts = dailyEntity?.doomscrollBursts ?: 0
        val wellbeing = WellbeingScorer.computeScore(
            dailyReelsCount = reelsCount,
            reelsLimit = policy?.reelsLimit ?: 0,
            totalScreenTimeMs = screenTimeMs,
            doomscrollBurstsToday = bursts
        )

        ChildUiState(
            stage = stage,
            deviceName = effectiveDeviceName,
            childDeviceId = transient.childDeviceId,
            parentNickname = effectiveParentName,
            parentAvatarBase64 = effectiveParentAvatar,
            hardwareManufacturer = hardwareSnapshot.manufacturer,
            hardwareModel = hardwareSnapshot.model,
            hardwareAndroidVersion = hardwareSnapshot.androidVersion,
            isPairingLoading = transient.isPairingLoading,
            pairingError = transient.pairingError,
            pairingAttemptSeq = transient.pairingAttemptSeq,
            isRequestingBonus = transient.isRequestingBonus,
            permissions = perms,
            policy = policy,
            dailyReelsCount = reelsCount,
            perAppReelsCount = perAppReels,
            totalScreenTimeMs = screenTimeMs,
            wellbeingScore = wellbeing,
            isVpnActive = vpnActive,
            bonusRequestMessage = transient.bonusRequestMessage,
            latestBonusStatus = transient.latestBonusStatus,
            pinDialogError = transient.pinDialogError,
            justPairedRevealPending = transient.justPairedRevealPending
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ChildUiState(
            stage = when {
                !preferences.isChildPaired() -> ChildScreenStage.PAIRING
                !preferences.isChildSetupComplete() -> ChildScreenStage.SETUP_WIZARD
                else -> ChildScreenStage.PROTECTED_IDLE
            },
            deviceName = preferences.getChildDeviceName(),
            childDeviceId = preferences.getOrCreateChildDeviceId(),
            parentNickname = preferences.getChildDisplayParentNickname().ifBlank { "Parent" },
            parentAvatarBase64 = preferences.getChildDisplayParentAvatar(),
            hardwareManufacturer = hardwareSnapshot.manufacturer,
            hardwareModel = hardwareSnapshot.model,
            hardwareAndroidVersion = hardwareSnapshot.androidVersion,
            permissions = _permissionsFlow.value
        )
    )

    fun refreshPermissions() {
        todayKeyFlow.value = AppPreferences.todayDateKey()
        _permissionsFlow.value = buildPermissionList()
    }

    fun updateDeviceName(name: String) {
        _transientState.update { it.copy(deviceName = name) }
    }

    fun pairWithCodeOrQr(rawInput: String) {
        if (_transientState.value.isPairingLoading) return
        val deviceName = _transientState.value.deviceName.trim()
            .ifBlank { preferences.getDefaultDeviceName() }
        val childId = preferences.getOrCreateChildDeviceId()
        _transientState.update { it.copy(childDeviceId = childId, isPairingLoading = true, pairingError = null) }

        pairingJob?.cancel()
        pairingJob = viewModelScope.launch {
            firebaseRepository.pairChildDevice(rawInput, childId, deviceName)
                .onSuccess {
                    val pairedNowMs = System.currentTimeMillis()
                    preferences.setChildUsageSessionStartMs(pairedNowMs)
                    BootPinGuard.markBootUnlocked(appContext, preferences)
                    com.example.app.service.accessibility.GuardianAccessibilityService.resetSessionState()
                    refreshPermissions()
                    val allMandatoryAlreadyGranted = _permissionsFlow.value
                        .filter { it.isMandatory }
                        .all { it.isGranted }
                    val skipSetupWizard = PermissionRetentionPolicy.shouldAutoCompleteChildSetup(
                        allMandatoryPermissionsGranted = allMandatoryAlreadyGranted
                    )
                    if (skipSetupWizard) {
                        preferences.clearTamperBypass()
                        preferences.markChildSetupCompletedOnce()
                        preferences.setChildSetupComplete(true)
                        preferences.setProtectionEnabled(true)
                        preferences.setPendingActivationSync(true)
                        activationSyncScope.launch {
                            val currentLocal = policyDao.getPolicy()?.toDomain()
                            val updatedPolicy = (currentLocal ?: ChildDevicePolicy(
                                childDeviceId = childId,
                                parentId = preferences.getChildParentId(),
                                deviceName = deviceName
                            )).copy(
                                childSetupComplete = true,
                                protectionEnabled = true,
                                updatedAt = System.currentTimeMillis()
                            )
                            policyDao.upsertPolicy(PolicyEntity.fromDomain(updatedPolicy))
                            runCatching { GuardianForegroundService.start(appContext) }
                            triggerRemoteActivationSyncInternal(
                                childId = childId,
                                protectionEnabled = true,
                                includeInstalledApps = true
                            )
                            captureNetworkBaselineSafely(pairedNowMs)
                        }
                        _transientState.update {
                            it.copy(
                                isPairingLoading = false,
                                pairingError = null,
                                pairingAttemptSeq = it.pairingAttemptSeq + 1L,
                                deviceName = deviceName,
                                childDeviceId = childId,
                                inSetupReview = false,
                                justPairedRevealPending = false
                            )
                        }
                    } else {
                        preferences.setProtectionEnabled(false)
                        viewModelScope.launch {
                            captureNetworkBaselineSafely(pairedNowMs)
                            val installed = withContext(Dispatchers.IO) {
                                runCatching { usageStatsCollector.readInstalledAppInventory() }.getOrNull()
                            }
                            if (installed != null) {
                                firebaseRepository.syncChildSetupActivated(
                                    childDeviceId = childId,
                                    setupComplete = false,
                                    protectionEnabled = false,
                                    installedApps = installed
                                )
                            }
                        }
                        _transientState.update {
                            it.copy(
                                isPairingLoading = false,
                                pairingError = null,
                                pairingAttemptSeq = it.pairingAttemptSeq + 1L,
                                deviceName = deviceName,
                                childDeviceId = childId,
                                inSetupReview = true,
                                justPairedRevealPending = true
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _transientState.update {
                        it.copy(
                            isPairingLoading = false,
                            pairingError = err.localizedMessage ?: "Failed to pair child device",
                            pairingAttemptSeq = it.pairingAttemptSeq + 1L
                        )
                    }
                }
        }
    }

    private suspend fun captureNetworkBaselineSafely(pairedNowMs: Long) {
        withContext(Dispatchers.IO) {
            runCatching {
                val baseline = com.example.app.data.remote.NetworkUsageCollector(
                    context = appContext,
                    usageStatsCollector = usageStatsCollector
                ).captureBaselineNow(pairedNowMs)
                if (baseline.isNotEmpty()) {
                    preferences.setChildNetworkBaseline(
                        AppPreferences.todayDateKey(pairedNowMs),
                        baseline
                    )
                }
            }
        }
    }

    fun markPairedRevealComplete() {
        val allMandatoryGranted = _permissionsFlow.value.filter { it.isMandatory }.all { it.isGranted }
        if (PermissionRetentionPolicy.shouldAutoCompleteChildSetup(allMandatoryGranted) &&
            preferences.hasCompletedChildSetupOnce()
        ) {
            completeSetupWizard()
        } else {
            _transientState.update { it.copy(justPairedRevealPending = false) }
        }
    }

    fun completeSetupWizard() {
        preferences.clearTamperBypass()
        BootPinGuard.markBootUnlocked(appContext, preferences)
        preferences.markChildSetupCompletedOnce()
        preferences.setChildSetupComplete(true)
        preferences.setProtectionEnabled(true)
        preferences.setPendingActivationSync(true)
        _transientState.update { it.copy(inSetupReview = false, justPairedRevealPending = false) }
        val childId = preferences.getOrCreateChildDeviceId()
        activationSyncScope.launch {
            val currentLocal = policyDao.getPolicy()?.toDomain()
            val updatedPolicy = (currentLocal ?: ChildDevicePolicy(
                childDeviceId = childId,
                parentId = preferences.getChildParentId(),
                deviceName = preferences.getChildDeviceName()
            )).copy(
                childSetupComplete = true,
                protectionEnabled = true,
                updatedAt = System.currentTimeMillis()
            )
            policyDao.upsertPolicy(PolicyEntity.fromDomain(updatedPolicy))
            runCatching { GuardianForegroundService.start(appContext) }
            triggerRemoteActivationSyncInternal(childId, protectionEnabled = true, includeInstalledApps = true)
        }
    }

    private fun triggerRemoteActivationSync(
        childId: String,
        includeInstalledApps: Boolean
    ) {
        if (childId.isBlank() || !preferences.isChildPaired() || !preferences.isChildSetupComplete()) return
        val enabled = preferences.isProtectionEnabled()
        activationSyncScope.launch {
            triggerRemoteActivationSyncInternal(childId, protectionEnabled = enabled, includeInstalledApps = includeInstalledApps)
        }
    }

    private suspend fun triggerRemoteActivationSyncInternal(
        childId: String,
        protectionEnabled: Boolean,
        includeInstalledApps: Boolean
    ) {
        if (childId.isBlank() || !preferences.isChildPaired() || !preferences.isChildSetupComplete()) return
        val primary = firebaseRepository.syncChildSetupActivated(
            childDeviceId = childId,
            setupComplete = true,
            protectionEnabled = protectionEnabled
        )
        if (primary.isFailure) {
            delay(2_500L)
            val retryResult = firebaseRepository.syncChildSetupActivated(
                childDeviceId = childId,
                setupComplete = true,
                protectionEnabled = preferences.isProtectionEnabled()
            )
            if (retryResult.isSuccess) {
                preferences.setPendingActivationSync(false)
            }
        } else {
            preferences.setPendingActivationSync(false)
        }
        if (includeInstalledApps) {
            val installed = runCatching { usageStatsCollector.readInstalledAppInventory() }.getOrNull()
            if (installed != null) {
                firebaseRepository.syncChildSetupActivated(
                    childDeviceId = childId,
                    setupComplete = true,
                    protectionEnabled = preferences.isProtectionEnabled(),
                    installedApps = installed
                )
            }
        }
    }

    @Volatile
    private var lastReelsBonusSubmittedAtMs: Long = System.currentTimeMillis()
    @Volatile
    private var failedPinAttempts: Int = 0
    @Volatile
    private var pinLockedUntilElapsedMs: Long = 0L

    fun verifyParentPin(enteredPin: String): Boolean {
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        if (nowElapsed < pinLockedUntilElapsedMs) {
            val secs = ((pinLockedUntilElapsedMs - nowElapsed + 999L) / 1000L).coerceAtLeast(1L)
            _transientState.update {
                it.copy(pinDialogError = "Too many attempts. Try again in ${secs}s")
            }
            return false
        }
        val parentId = preferences.getChildParentId()
        val expectedHash = preferences.getChildParentPinHash()
        val ok = PinHasher.verifyPin(enteredPin, parentId, expectedHash)
        if (ok) {
            failedPinAttempts = 0
            pinLockedUntilElapsedMs = 0L
        } else {
            failedPinAttempts++
            if (failedPinAttempts >= 5) {
                pinLockedUntilElapsedMs = nowElapsed + 30_000L
                failedPinAttempts = 0
            }
        }
        _transientState.update {
            it.copy(
                pinDialogError = when {
                    ok -> null
                    pinLockedUntilElapsedMs > nowElapsed -> "Too many wrong PINs. Wait 30s"
                    else -> "Incorrect 4-digit Parent PIN"
                }
            )
        }
        return ok
    }

    fun clearPinError() {
        _transientState.update { it.copy(pinDialogError = null) }
    }

    fun openSetupReviewWithPin(pin: String): Boolean {
        if (!verifyParentPin(pin)) return false
        preferences.grantTamperBypass(180_000L)
        _transientState.update { it.copy(inSetupReview = true) }
        return true
    }

    fun closeSetupReviewIfAlreadyComplete(): Boolean {
        return if (preferences.isChildSetupComplete() && uiState.value.allMandatoryGranted) {
            preferences.clearTamperBypass()
            _transientState.update { it.copy(inSetupReview = false) }
            triggerRemoteActivationSync(
                childId = preferences.getOrCreateChildDeviceId(),
                includeInstalledApps = false
            )
            true
        } else {
            false
        }
    }

    fun unlinkDeviceWithPin(pin: String): Boolean {
        if (!verifyParentPin(pin)) return false
        viewModelScope.launch {
            childUnlinkManager.unlinkLocally(deleteRemoteDocument = true)
        }
        return true
    }

    fun switchRoleBeforePairing() {
        pairingJob?.cancel()
        pairingJob = null
        _transientState.update {
            it.copy(
                isPairingLoading = false,
                pairingError = null,
                pairingAttemptSeq = it.pairingAttemptSeq + 1L
            )
        }
        preferences.setRole(AppRole.UNASSIGNED)
    }

    fun requestBonusReelsFromParent(requestedReels: Int = 15, customReason: String = "") {
        if (_transientState.value.isRequestingBonus) return
        val childId = preferences.getOrCreateChildDeviceId()
        if (!preferences.isChildPaired() || childId.isBlank()) return
        val boundedReels = requestedReels.coerceIn(1, 200)
        val snapshotState = uiState.value
        val policy = snapshotState.policy
        val globalExceeded = policy?.isGlobalReelsLimitExceeded(snapshotState.dailyReelsCount) == true
        val targetPackage = if (globalExceeded) {
            ""
        } else {
            policy?.firstExceededCustomPackage(snapshotState.perAppReelsCount).orEmpty()
        }
        val canonicalPkg = if (targetPackage.isNotBlank()) {
            SocialAppCatalog.canonicalPackageFor(targetPackage)
        } else {
            ""
        }
        val watchedCount = if (canonicalPkg.isNotBlank()) {
            policy?.currentReelsCountForApp(canonicalPkg, snapshotState.dailyReelsCount, snapshotState.perAppReelsCount)
                ?: snapshotState.dailyReelsCount
        } else {
            snapshotState.dailyReelsCount
        }
        val limitValue = if (canonicalPkg.isNotBlank()) {
            policy?.effectiveReelsLimitForPackage(canonicalPkg) ?: 0
        } else {
            policy?.reelsLimit ?: 0
        }
        val targetLabel = if (canonicalPkg.isNotBlank()) {
            usageStatsCollector.resolveAppLabel(canonicalPkg)
        } else {
            "Daily Reels"
        }
        val cleanReason = customReason.trim().ifBlank {
            "Requested +$boundedReels extra Reels for $targetLabel ($watchedCount/$limitValue used)"
        }

        viewModelScope.launch {
            val submitTs = System.currentTimeMillis()
            lastReelsBonusSubmittedAtMs = submitTs
            _transientState.update {
                it.copy(
                    isRequestingBonus = true,
                    bonusRequestMessage = null
                )
            }
            val screenSnapshot = runCatching {
                withContext(Dispatchers.IO) { usageStatsCollector.collectTodayScreenTime() }
            }.getOrNull()
            val totalScreenMs = maxOf(snapshotState.totalScreenTimeMs, screenSnapshot?.totalScreenTimeMs ?: 0L)
            val appUsageMs = if (canonicalPkg.isNotBlank()) {
                screenSnapshot?.packageUsageMs?.get(canonicalPkg) ?: 0L
            } else {
                0L
            }

            firebaseRepository.submitBonusRequest(
                childDeviceId = childId,
                requestedReels = boundedReels,
                requestedMinutes = 0,
                requestType = BonusRequestType.REELS_EXTENSION,
                reason = cleanReason,
                targetPackage = canonicalPkg,
                deviceName = snapshotState.deviceName.ifBlank { preferences.getChildDeviceName() },
                targetAppName = targetLabel,
                usedTodayScreenTimeMs = totalScreenMs,
                targetAppUsageMs = appUsageMs,
                watchedReelsCount = watchedCount,
                currentLimitValue = limitValue
            ).onSuccess {
                _transientState.update {
                    it.copy(
                        isRequestingBonus = false,
                        latestBonusStatus = BonusRequestStatus.PENDING,
                        bonusRequestMessage = "Request sent to Parent!"
                    )
                }
            }.onFailure { err ->
                _transientState.update {
                    it.copy(
                        isRequestingBonus = false,
                        latestBonusStatus = null,
                        bonusRequestMessage = err.localizedMessage ?: "Failed to send request"
                    )
                }
            }
        }
    }

    fun clearBonusRequestMessage() {
        _transientState.update { it.copy(bonusRequestMessage = null, latestBonusStatus = null) }
    }

    private fun buildPermissionList(): List<PermissionCheckItem> {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryGranted = pm?.isIgnoringBatteryOptimizations(appContext.packageName) ?: false
        val vpnGranted = VpnService.prepare(appContext) == null

        val list = mutableListOf(
            PermissionCheckItem(
                type = ChildPermissionType.DEVICE_ADMIN,
                stepNumber = 1,
                title = "Device Admin Protection",
                subtitle = "Enables instant remote screen locking and uninstall defense.",
                isGranted = DeviceAdminHelper.isAdminActive(appContext),
                isMandatory = true
            ),
            PermissionCheckItem(
                type = ChildPermissionType.ACCESSIBILITY,
                stepNumber = 2,
                title = "Accessibility Service",
                subtitle = "Detects social apps, counts Reels/Shorts, and blocks settings tampering.",
                isGranted = GuardianAccessibilityService.isServiceEnabled(appContext),
                isMandatory = true
            ),
            PermissionCheckItem(
                type = ChildPermissionType.USAGE_ACCESS,
                stepNumber = 3,
                title = "Usage & Network Stats Access",
                subtitle = "Measures daily screen time and per-app Wi-Fi / Mobile data usage.",
                isGranted = usageStatsCollector.hasUsageAccessPermission(),
                isMandatory = true
            ),
            PermissionCheckItem(
                type = ChildPermissionType.OVERLAY,
                stepNumber = 4,
                title = "Display Over Other Apps",
                subtitle = "Shows full-screen lock & daily limit overlays that cannot be swiped away.",
                isGranted = Settings.canDrawOverlays(appContext),
                isMandatory = true
            ),
            PermissionCheckItem(
                type = ChildPermissionType.VPN,
                stepNumber = 5,
                title = "Local VPN Internet Shield",
                subtitle = "Drops traffic selectively for parent-blocked social apps without root.",
                isGranted = vpnGranted,
                isMandatory = true
            ),
            PermissionCheckItem(
                type = ChildPermissionType.BATTERY_OPTIMIZATION,
                stepNumber = 6,
                title = "Unrestricted Background Battery",
                subtitle = "Prevents Android from putting ShieldGuard services to sleep.",
                isGranted = batteryGranted,
                isMandatory = true
            ),
            PermissionCheckItem(
                type = ChildPermissionType.NOTIFICATIONS,
                stepNumber = 7,
                title = "Notification Access (Recommended)",
                subtitle = "Lets Study Mode read the playing video's title, even behind an ad, and hides system alert banners.",
                isGranted = ShieldNotificationHiderService.isNotificationAccessEnabled(appContext),
                isMandatory = false
            )
        )

        return list
    }

    private data class TransientChildState(
        val deviceName: String = "",
        val childDeviceId: String = "",
        val isPairingLoading: Boolean = false,
        val pairingError: String? = null,
        val pairingAttemptSeq: Long = 0L,
        val inSetupReview: Boolean = false,
        val isRequestingBonus: Boolean = false,
        val bonusRequestMessage: String? = null,
        val latestBonusStatus: BonusRequestStatus? = null,
        val pinDialogError: String? = null,
        val justPairedRevealPending: Boolean = false
    )

    class Factory(
        private val application: Application,
        private val preferences: AppPreferences,
        private val policyDao: PolicyDao,
        private val dailyUsageDao: DailyUsageDao,
        private val firebaseRepository: FirebaseRepository,
        private val usageStatsCollector: UsageStatsCollector,
        private val childUnlinkManager: ChildUnlinkManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ChildViewModel(
                application = application,
                preferences = preferences,
                policyDao = policyDao,
                dailyUsageDao = dailyUsageDao,
                firebaseRepository = firebaseRepository,
                usageStatsCollector = usageStatsCollector,
                childUnlinkManager = childUnlinkManager
            ) as T
        }
    }
}

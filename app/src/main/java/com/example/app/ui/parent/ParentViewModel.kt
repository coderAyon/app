package com.example.app.ui.parent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.app.data.local.AppPreferences
import com.example.app.data.remote.FirebasePresenceManager
import com.example.app.data.remote.FirebaseRepository
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.SavedParentAccount
import com.example.app.domain.model.BlockedDomainsCatalog
import com.example.app.domain.model.BonusRequest
import com.example.app.domain.model.BonusRequestStatus
import com.example.app.domain.model.ChildDeviceCatalogEntry
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.ChildPresence
import com.example.app.domain.model.DailyLogPoint
import com.example.app.domain.model.HideAppMode
import com.example.app.domain.model.PairingCodeSession
import com.example.app.domain.model.PinHasher
import com.example.app.domain.model.PinLockoutPolicy
import com.example.app.domain.model.PinPreCheck
import com.example.app.domain.model.ScheduleRule
import com.example.app.domain.model.PrayerReminderSettings
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.domain.model.SocialAppCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ParentAuthStage {
    LOGIN_OR_REGISTER,
    CREATE_PIN,
    PIN_GATE,
    AUTHENTICATED
}

sealed class ParentLiveNotification {
    data class ExtendRequest(val request: BonusRequest, val deviceName: String) : ParentLiveNotification()
    data class AlertNotice(val alert: SecurityAlert, val deviceName: String) : ParentLiveNotification()
}

data class ParentUiState(
    val authStage: ParentAuthStage = ParentAuthStage.LOGIN_OR_REGISTER,
    val parentId: String = "",
    val parentEmail: String = "",
    val parentNickname: String = "",
    val parentAvatarBase64: String = "",
    val isAuthLoading: Boolean = false,
    val authError: String? = null,
    val pinError: String? = null,
    val pinLockoutRemainingSeconds: Int = 0,
    val pinLockoutStage: Int = 0,
    val requiresBiometricUnlock: Boolean = false,
    val isPinUnlockAnimating: Boolean = false,
    val isResettingPin: Boolean = false,
    val isSendingResetEmail: Boolean = false,
    val pinResetError: String? = null,
    val resetEmailMessage: String? = null,
    val pairedDevices: List<ChildDeviceDashboardState> = emptyList(),
    val deviceCatalog: List<ChildDeviceCatalogEntry> = emptyList(),
    val selectedChildId: String = "",
    val pairingSession: PairingCodeSession? = null,
    val relinkTargetDevice: ChildDeviceCatalogEntry? = null,
    val isGeneratingPairCode: Boolean = false,
    val pairingError: String? = null,
    val showPairSheet: Boolean = false,
    val justPairedChildId: String? = null,
    val showProfileSheet: Boolean = false,
    val showAlertsSheet: Boolean = false,
    val showSchedulesSheet: Boolean = false,
    val showAllDevicesSheet: Boolean = false,
    val editingChildDeviceId: String? = null,
    val isSavingProfile: Boolean = false,
    val isSavingDeviceProfile: Boolean = false,
    val deviceProfileError: String? = null,
    val processingBonusRequestIds: Set<String> = emptySet(),
    val securityAlerts: List<SecurityAlert> = emptyList(),
    val hasUnreadAlerts: Boolean = false,
    val bonusRequests: List<BonusRequest> = emptyList(),
    val sevenDayLogs: List<DailyLogPoint> = emptyList(),
    val activeLiveNotification: ParentLiveNotification? = null,
    val selectedExtendRequestForPopup: BonusRequest? = null,
    val savedParentAccounts: List<SavedParentAccount> = emptyList(),
    val continuingAccountUid: String? = null,
    val prefillSignInEmail: String? = null,
    val prefillSignInSeq: Long = 0L,
    val statusBanner: String? = null
) {
    val selectedChild: ChildDeviceDashboardState?
        get() = pairedDevices.firstOrNull { it.policy.childDeviceId == selectedChildId }
            ?: pairedDevices.firstOrNull()

    val pendingBonusRequests: List<BonusRequest>
        get() = bonusRequests.filter { it.status == BonusRequestStatus.PENDING }

    val editingDevice: ChildDeviceDashboardState?
        get() = editingChildDeviceId?.let { id ->
            pairedDevices.firstOrNull { it.policy.childDeviceId == id }
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ParentViewModel(
    private val preferences: AppPreferences,
    private val firebaseRepository: FirebaseRepository,
    private val presenceManager: FirebasePresenceManager
) : ViewModel() {

    private val _localState = MutableStateFlow(initialState())
    private val parentIdFlow = MutableStateFlow(_localState.value.parentId)
    private val cloudProfileLoadedForPidFlow = MutableStateFlow("")

    private var authJob: Job? = null
    private var pinVerifyJob: Job? = null
    private var pinUnlockJob: Job? = null
    private var pinLockoutTickerJob: Job? = null

    @Volatile
    private var deviceIdsSnapshotBeforePair: Set<String> = emptySet()

    @Volatile
    private var latestKnownRemoteDeviceIds: Set<String> = emptySet()

    @Volatile
    private var pairSheetOpenedAtMs: Long = 0L

    private val activeParentIdFlow: Flow<String> = combine(preferences.roleFlow, parentIdFlow) { role, pid ->
        if (role == AppRole.PARENT) pid else ""
    }.distinctUntilChanged()

    private val remoteDevicesBaseFlow: Flow<List<ChildDeviceDashboardState>> =
        activeParentIdFlow.flatMapLatest { pid ->
            if (pid.isBlank()) {
                flowOf(emptyList())
            } else {
                firebaseRepository.observePairedDevices(pid)
                    .flowOn(Dispatchers.IO)
            }
        }.shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), replay = 1)

    private val deviceCatalogFlow: Flow<List<ChildDeviceCatalogEntry>> =
        activeParentIdFlow.flatMapLatest { pid ->
            if (pid.isBlank()) {
                flowOf(emptyList())
            } else {
                firebaseRepository.observeDeviceCatalog(pid)
                    .flowOn(Dispatchers.IO)
            }
        }.onStart { emit(emptyList()) }
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), replay = 1)

    private val childPresenceMapFlow: Flow<Map<String, ChildPresence>> =
        remoteDevicesBaseFlow
            .map { devices -> devices.map { it.policy.childDeviceId }.distinct().sorted() }
            .distinctUntilChanged()
            .flatMapLatest { ids ->
                if (ids.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    combine(
                        ids.map { id ->
                            presenceManager.observeChildPresence(id).map { p -> id to p }
                        }
                    ) { pairs -> pairs.toMap() }
                }
            }
            .onStart { emit(emptyMap()) }
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), replay = 1)

    private val remoteDevicesWithPresence: Flow<List<ChildDeviceDashboardState>> =
        combine(remoteDevicesBaseFlow, childPresenceMapFlow) { devices, presenceById ->
            devices.map { item ->
                val rtdb = presenceById[item.policy.childDeviceId]
                val mergedPresence = if (rtdb != null) {
                    item.presence.copy(
                        online = rtdb.online,
                        lastSeen = if (rtdb.lastSeen > 0L) rtdb.lastSeen else item.presence.lastSeen,
                        batteryLevel = if (rtdb.batteryLevel >= 0) rtdb.batteryLevel else item.presence.batteryLevel,
                        isCharging = rtdb.isCharging,
                        activeAppPackage = rtdb.activeAppPackage.ifBlank { item.presence.activeAppPackage },
                        activeAppName = rtdb.activeAppName.ifBlank { item.presence.activeAppName }
                    )
                } else {
                    item.presence
                }
                item.copy(presence = mergedPresence.sanitizeForPolicy(item.policy))
            }
        }.shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), replay = 1)

    private val activeSelectedChildIdFlow: Flow<String> = combine(
        _localState.map { it.selectedChildId }.distinctUntilChanged(),
        remoteDevicesBaseFlow
    ) { picked, devices ->
        val fallback = picked.ifBlank { preferences.getSelectedChildId() }
        devices.firstOrNull { it.policy.childDeviceId == fallback }?.policy?.childDeviceId
            ?: devices.firstOrNull()?.policy?.childDeviceId.orEmpty()
    }
        .distinctUntilChanged()
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), replay = 1)

    private val allPairedChildIdsFlow: Flow<List<String>> = remoteDevicesBaseFlow
        .map { devices -> devices.map { it.policy.childDeviceId }.filter { it.isNotBlank() }.distinct().sorted() }
        .distinctUntilChanged()
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), replay = 1)

    private val deviceAlertsFlow: Flow<List<SecurityAlert>> = allPairedChildIdsFlow.flatMapLatest { ids ->
        if (ids.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(ids.map { cid -> firebaseRepository.observeSecurityAlerts(cid) }) { lists ->
                lists.flatMap { it }
            }
        }
    }.onStart { emit(emptyList()) }

    private val parentActivityAlertsFlow: Flow<List<SecurityAlert>> = activeParentIdFlow.flatMapLatest { pid ->
        if (pid.isBlank()) flowOf(emptyList()) else preferences.observeParentActivityAlerts(pid)
    }.onStart { emit(emptyList()) }

    private val dismissedAlertKeysFlow: Flow<Set<String>> = activeParentIdFlow.flatMapLatest { pid ->
        if (pid.isBlank()) flowOf(emptySet()) else preferences.observeDismissedAlertKeys(pid)
    }.onStart { emit(emptySet()) }

    private val alertsClearedAtFlow: Flow<Long> = activeParentIdFlow.flatMapLatest { pid ->
        if (pid.isBlank()) flowOf(0L) else preferences.observeAlertsClearedAtMs(pid)
    }.onStart { emit(0L) }

    private val alertsSeenAtFlow: Flow<Long> = activeParentIdFlow.flatMapLatest { pid ->
        if (pid.isBlank()) flowOf(0L) else preferences.observeAlertsSeenAtMs(pid)
    }.onStart { emit(0L) }

    private fun alertDedupeKey(alert: SecurityAlert): String =
        "${alert.type.name}|${alert.title}|${alert.detail}|${alert.timestamp / 60_000L}"

    private val alertsFlow: Flow<List<SecurityAlert>> = combine(
        deviceAlertsFlow,
        parentActivityAlertsFlow,
        dismissedAlertKeysFlow,
        alertsClearedAtFlow
    ) { deviceAlerts, activityAlerts, dismissedKeys, clearedAt ->
        val filteredLocal = activityAlerts.filter { clearedAt <= 0L || it.timestamp > clearedAt }
        (filteredLocal + deviceAlerts)
            .filter { alert ->
                val stableKey = alertDedupeKey(alert)
                alert.id !in dismissedKeys && stableKey !in dismissedKeys
            }
            .sortedByDescending { it.timestamp }
            .distinctBy { alertDedupeKey(it) }
            .take(40)
    }.onStart { emit(emptyList()) }

    private val alertsWithReadStateFlow: Flow<Pair<List<SecurityAlert>, Long>> =
        combine(alertsFlow, alertsSeenAtFlow) { alerts, seenAt -> alerts to seenAt }
            .onStart { emit(emptyList<SecurityAlert>() to 0L) }

    private val subcollectionBonusRequestsFlow: Flow<List<BonusRequest>> = allPairedChildIdsFlow.flatMapLatest { ids ->
        if (ids.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(ids.map { cid -> firebaseRepository.observeBonusRequests(cid) }) { lists ->
                lists.flatMap { it }
            }
        }
    }.onStart { emit(emptyList()) }

    private val bonusRequestsFlow: Flow<List<BonusRequest>> = combine(
        remoteDevicesBaseFlow,
        subcollectionBonusRequestsFlow
    ) { devices, subRequests ->
        val deviceDocRequests = devices.mapNotNull { it.latestBonusRequest }
        val mergedById = LinkedHashMap<String, BonusRequest>()
        for (req in (subRequests + deviceDocRequests)) {
            val prev = mergedById[req.id]
            if (prev == null) {
                mergedById[req.id] = req
            } else {
                val pickNew = (req.status != BonusRequestStatus.PENDING && prev.status == BonusRequestStatus.PENDING) ||
                    (req.resolvedAt > prev.resolvedAt) ||
                    (req.createdAt > prev.createdAt)
                if (pickNew) mergedById[req.id] = req
            }
        }
        mergedById.values.sortedByDescending { it.createdAt }
    }.onStart { emit(emptyList()) }

    private val sevenDayLogsFlow: Flow<List<DailyLogPoint>> = activeSelectedChildIdFlow.flatMapLatest { cid ->
        if (cid.isBlank()) flowOf(emptyList()) else firebaseRepository.observeSevenDayLogs(cid)
    }.onStart { emit(emptyList()) }

    suspend fun loadHistory(childDeviceId: String, days: Int): List<DailyLogPoint>? =
        firebaseRepository.loadDailyLogs(childDeviceId, days)

    private val pairAutoCloseFlow: Flow<List<ChildDeviceDashboardState>> = _localState
        .map { it.showPairSheet }
        .distinctUntilChanged()
        .flatMapLatest { showing ->
            if (!showing) {
                flowOf(emptyList())
            } else {
                remoteDevicesBaseFlow
            }
        }

    private val baseUiStateFlow: Flow<ParentUiState> = combine(
        _localState,
        remoteDevicesWithPresence,
        alertsWithReadStateFlow,
        bonusRequestsFlow,
        sevenDayLogsFlow
    ) { state, devices, alertsPair, requests, logs ->
        val (alerts, seenAtMs) = alertsPair
        val savedSelection = state.selectedChildId.ifBlank { preferences.getSelectedChildId() }
        val effectiveSelection = devices.firstOrNull { it.policy.childDeviceId == savedSelection }
            ?.policy?.childDeviceId
            ?: devices.firstOrNull()?.policy?.childDeviceId.orEmpty()

        val hasDevices = effectiveSelection.isNotBlank()
        val unreadAlerts = !state.showAlertsSheet && alerts.any { it.timestamp > seenAtMs }
        state.copy(
            pairedDevices = devices,
            selectedChildId = effectiveSelection,
            showAlertsSheet = state.showAlertsSheet,
            showSchedulesSheet = if (hasDevices) state.showSchedulesSheet else false,
            showAllDevicesSheet = state.showAllDevicesSheet,
            editingChildDeviceId = if (hasDevices) state.editingChildDeviceId else null,
            securityAlerts = alerts,
            hasUnreadAlerts = unreadAlerts,
            bonusRequests = requests,
            sevenDayLogs = logs
        )
    }

    val uiState: StateFlow<ParentUiState> = combine(
        baseUiStateFlow,
        deviceCatalogFlow,
        preferences.savedParentAccountsFlow
    ) { base, catalog, savedAccounts ->
        base.copy(
            deviceCatalog = catalog,
            savedParentAccounts = savedAccounts,
            showAllDevicesSheet = base.showAllDevicesSheet
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = _localState.value
    )

    init {
        val initSnap = _localState.value
        if (initSnap.authStage == ParentAuthStage.PIN_GATE && initSnap.pinLockoutRemainingSeconds > 0) {
            startPinLockoutTicker(initSnap.parentId)
        }
        // Trigger live Android-style heads-up notification banner inside Parent Console when new requests arrive.
        viewModelScope.launch {
            var seededForPid = ""
            val seenPendingRequestIds = LinkedHashSet<String>()
            val seenAlertKeys = LinkedHashSet<String>()
            combine(
                activeParentIdFlow,
                _localState.map { it.authStage }.distinctUntilChanged(),
                bonusRequestsFlow,
                alertsFlow
            ) { pid, authStage, requests, alerts ->
                listOf(pid, authStage, requests, alerts)
            }.collect { tuple ->
                val pid = tuple[0] as String
                val authStage = tuple[1] as ParentAuthStage
                @Suppress("UNCHECKED_CAST")
                val requests = tuple[2] as List<BonusRequest>
                @Suppress("UNCHECKED_CAST")
                val alerts = tuple[3] as List<SecurityAlert>
                if (pid.isBlank() || authStage != ParentAuthStage.AUTHENTICATED) {
                    if (pid.isBlank()) {
                        seededForPid = ""
                        seenPendingRequestIds.clear()
                        seenAlertKeys.clear()
                    }
                    return@collect
                }
                val currentPending = requests.filter { it.status == BonusRequestStatus.PENDING }
                val currentAlertKeys = alerts.map { alertDedupeKey(it) }

                if (pid != seededForPid) {
                    seededForPid = pid
                    currentPending.forEach { seenPendingRequestIds.add(it.id) }
                    currentAlertKeys.forEach { seenAlertKeys.add(it) }
                    return@collect
                }

                if (_localState.value.showAlertsSheet && alerts.isNotEmpty()) {
                    val latestTs = alerts.maxOfOrNull { it.timestamp } ?: System.currentTimeMillis()
                    preferences.setAlertsSeenAtMs(pid, maxOf(System.currentTimeMillis(), latestTs))
                }

                val newPending = currentPending.firstOrNull { it.id !in seenPendingRequestIds }

                val now = System.currentTimeMillis()
                val newAlert = alerts.firstOrNull { alert ->
                    val k = alertDedupeKey(alert)
                    k !in seenAlertKeys && kotlin.math.abs(now - alert.timestamp) < 5 * 60_000L
                }
                currentAlertKeys.forEach { seenAlertKeys.add(it) }

                if (newPending != null) {
                    seenPendingRequestIds.add(newPending.id)
                    val deviceLabel = newPending.deviceName.ifBlank {
                        uiState.value.pairedDevices
                            .firstOrNull { it.policy.childDeviceId == newPending.childDeviceId }
                            ?.policy?.deviceName
                            ?: "Child Device"
                    }
                    _localState.update {
                        it.copy(activeLiveNotification = ParentLiveNotification.ExtendRequest(newPending, deviceLabel))
                    }
                } else if (newAlert != null && _localState.value.activeLiveNotification !is ParentLiveNotification.ExtendRequest) {
                    val matchingDevice = uiState.value.pairedDevices.firstOrNull { dev ->
                        newAlert.title.contains(dev.policy.deviceName, ignoreCase = true) ||
                            newAlert.detail.contains(dev.policy.deviceName, ignoreCase = true)
                    } ?: uiState.value.pairedDevices.singleOrNull() ?: uiState.value.selectedChild
                    val deviceLabel = matchingDevice?.policy?.deviceName ?: "Child Device"
                    _localState.update {
                        it.copy(activeLiveNotification = ParentLiveNotification.AlertNotice(newAlert, deviceLabel))
                    }
                }
            }
        }

        viewModelScope.launch {
            pairAutoCloseFlow.collect { devices ->
                if (devices.isNotEmpty()) {
                    latestKnownRemoteDeviceIds = devices.map { it.policy.childDeviceId }.toSet()
                }
                if (!_localState.value.showPairSheet || devices.isEmpty()) return@collect
                val newlyPaired = devices.firstOrNull { dev ->
                    dev.policy.childDeviceId !in deviceIdsSnapshotBeforePair &&
                        (dev.policy.pairedAt >= pairSheetOpenedAtMs - 300_000L ||
                            deviceIdsSnapshotBeforePair.isNotEmpty())
                } ?: return@collect

                deviceIdsSnapshotBeforePair = devices.map { it.policy.childDeviceId }.toSet()
                preferences.setSelectedChildId(newlyPaired.policy.childDeviceId)
                _localState.update {
                    it.copy(
                        selectedChildId = newlyPaired.policy.childDeviceId,
                        showPairSheet = false,
                        pairingSession = null,
                        relinkTargetDevice = null,
                        justPairedChildId = newlyPaired.policy.childDeviceId
                    )
                }
            }
        }

        // A child phone whose app was uninstalled leaves the list quickly without waiting for a slow 2-min poll.
        viewModelScope.launch {
            val heartbeatTracker = HashMap<String, Pair<Long, Long>>()
            val inFlightRemovals = java.util.Collections.synchronizedSet(HashSet<String>())
            childPresenceMapFlow.collectLatest { presenceById ->
                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                heartbeatTracker.keys.retainAll(presenceById.keys)
                val leaving = presenceById.filterValues {
                    it.hasConfirmedRemoval() || (!it.online && it.removalStartedAt > 0L) ||
                        (it.removalStartedAt > 0L && it.removalHeartbeatAt > 0L)
                }
                for ((id, presence) in presenceById) {
                    if (presence.removalStartedAt > 0L && presence.removalHeartbeatAt > 0L) {
                        val prev = heartbeatTracker[id]
                        if (prev == null || prev.first != presence.removalHeartbeatAt) {
                            heartbeatTracker[id] = presence.removalHeartbeatAt to nowElapsed
                        }
                    } else {
                        heartbeatTracker.remove(id)
                    }
                }
                if (leaving.isEmpty()) return@collectLatest
                while (true) {
                    val nowServerMs = presenceManager.currentServerTimeMs()
                    val elapsedMs = android.os.SystemClock.elapsedRealtime()
                    var nextDelayMs = com.example.app.domain.model.ChildPresence.REMOVAL_POLL_MAX_MS
                    for ((id, presence) in leaving) {
                        val offlineWaitMs = presence.msUntilOfflineUninstallConfirmed(nowServerMs)
                        val heartbeatElapsed = heartbeatTracker[id]?.second
                        val heartbeatWaitMs = if (presence.removalStartedAt > 0L && heartbeatElapsed != null) {
                            (com.example.app.domain.model.ChildPresence.REMOVAL_HEARTBEAT_TIMEOUT_MS - (elapsedMs - heartbeatElapsed))
                                .coerceAtLeast(0L)
                        } else {
                            null
                        }
                        val shouldRemove = presence.hasConfirmedRemoval() ||
                            presence.wasUninstalled(nowServerMs) ||
                            (heartbeatWaitMs != null && heartbeatWaitMs == 0L)
                        if (shouldRemove) {
                            if (inFlightRemovals.add(id)) {
                                viewModelScope.launch {
                                    try {
                                        removeUninstalledChild(id)
                                    } finally {
                                        inFlightRemovals.remove(id)
                                    }
                                }
                            }
                        } else {
                            if (offlineWaitMs != null && offlineWaitMs < nextDelayMs) nextDelayMs = offlineWaitMs
                            if (heartbeatWaitMs != null && heartbeatWaitMs < nextDelayMs) nextDelayMs = heartbeatWaitMs
                        }
                    }
                    delay(
                        nextDelayMs.coerceIn(
                            com.example.app.domain.model.ChildPresence.REMOVAL_POLL_MIN_MS,
                            com.example.app.domain.model.ChildPresence.REMOVAL_POLL_MAX_MS
                        )
                    )
                }
            }
        }

        // Keep Parent profile photo & nickname in sync from cloud and onto all paired child devices
        viewModelScope.launch {
            var lastCloudPulledPid = ""
            activeParentIdFlow.collect { pid ->
                if (pid.isBlank()) {
                    presenceManager.stopParentPresence()
                    lastCloudPulledPid = ""
                    cloudProfileLoadedForPidFlow.value = ""
                    return@collect
                }
                if (preferences.getRole() == AppRole.PARENT) {
                    presenceManager.startParentPresence(pid)
                }
                if (pid != lastCloudPulledPid) {
                    lastCloudPulledPid = pid
                    val (nick, avatar) = firebaseRepository.pullParentProfileFromCloudIfAvailable(pid)
                    _localState.update { state ->
                        state.copy(
                            parentNickname = nick.ifBlank { state.parentNickname },
                            parentAvatarBase64 = avatar
                        )
                    }
                    cloudProfileLoadedForPidFlow.value = pid
                }
            }
        }

        // Observe device additions & removals to surface Phone Linked / Phone Unlinked notifications inside Bell sheet
        viewModelScope.launch {
            activeParentIdFlow.collectLatest { pid ->
                if (pid.isBlank()) return@collectLatest
                var settledAfterEmpty = false
                var lastProfileSyncSignature = ""
                remoteDevicesBaseFlow.collectLatest { devices ->
                    if (preferences.getRole() != AppRole.PARENT || pid != parentIdFlow.value) {
                        return@collectLatest
                    }

                    val savedMap = preferences.getKnownDeviceNames(pid)
                    if (devices.isEmpty() && savedMap.isNotEmpty()) {
                        // Debounce empty snapshots so transient offline/auth reconnects or role switches
                        // never erase known devices or emit false DEVICE_UNLINKED alerts.
                        delay(2_500L)
                        if (preferences.getRole() != AppRole.PARENT || !firebaseRepository.isOnline()) {
                            return@collectLatest
                        }
                    }

                    val now = System.currentTimeMillis()
                    val currentMap = linkedMapOf<String, String>()
                    devices.forEach { currentMap[it.policy.childDeviceId] = it.policy.deviceName }

                    val initialized = preferences.isKnownDevicesInitialized(pid)
                    if (!initialized) {
                        if (devices.isEmpty()) {
                            settledAfterEmpty = true
                            return@collectLatest
                        }
                        // Seed baseline devices; raise Link alert only for freshly paired devices or active Pair sheet flow
                        devices.filter { dev ->
                            _localState.value.showPairSheet ||
                                (dev.policy.pairedAt > 0L && (now - dev.policy.pairedAt) < 180_000L)
                        }.forEach { recent ->
                            val profile = recent.policy.resolvePhoneProfile()
                            val hwInfo = listOf(profile.productName, profile.modelName)
                                .filter { it.isNotBlank() }
                                .joinToString(" • ")
                                .ifBlank { recent.policy.deviceName }
                            preferences.appendParentActivityAlert(
                                pid,
                                SecurityAlert(
                                    id = "link_${recent.policy.childDeviceId}_${now / 15_000L}",
                                    type = SecurityAlertType.DEVICE_LINKED,
                                    title = "Phone Linked: ${recent.policy.deviceName}",
                                    detail = "$hwInfo connected to ShieldGuard protection.",
                                    timestamp = recent.policy.pairedAt.takeIf { it > 0L } ?: now
                                )
                            )
                        }
                        preferences.saveKnownDeviceNames(pid, currentMap)
                        settledAfterEmpty = false
                        return@collectLatest
                    }

                    // Detect newly linked phones
                    devices.filter { it.policy.childDeviceId !in savedMap.keys }.forEach { added ->
                        val isFreshlyPaired = added.policy.pairedAt == 0L ||
                            (now - added.policy.pairedAt) < 300_000L ||
                            _localState.value.showPairSheet ||
                            settledAfterEmpty
                        if (isFreshlyPaired) {
                            val profile = added.policy.resolvePhoneProfile()
                            val hwInfo = listOf(profile.productName, profile.modelName)
                                .filter { it.isNotBlank() }
                                .joinToString(" • ")
                                .ifBlank { added.policy.deviceName }
                            preferences.appendParentActivityAlert(
                                pid,
                                SecurityAlert(
                                    id = "link_${added.policy.childDeviceId}_${now / 15_000L}",
                                    type = SecurityAlertType.DEVICE_LINKED,
                                    title = "Phone Linked: ${added.policy.deviceName}",
                                    detail = "$hwInfo connected to ShieldGuard protection.",
                                    timestamp = now
                                )
                            )
                        }
                    }

                    // Detect unlinked phones (including Child PIN unlink)
                    savedMap.filterKeys { it !in currentMap.keys }.forEach { (removedId, removedName) ->
                        preferences.appendParentActivityAlert(
                            pid,
                            SecurityAlert(
                                id = "unlink_${removedId}_${now / 15_000L}",
                                type = SecurityAlertType.DEVICE_UNLINKED,
                                title = "Phone Unlinked: $removedName",
                                detail = "Protection link removed. Use 3-dot menu -> Devices -> Add More Device to re-pair.",
                                timestamp = now
                            )
                        )
                    }

                    if (currentMap != savedMap) {
                        preferences.saveKnownDeviceNames(pid, currentMap)
                    }

                    if (devices.isNotEmpty() && cloudProfileLoadedForPidFlow.value == pid) {
                        val myNick = preferences.getEffectiveParentDisplayName()
                        val myAvatar = preferences.getParentAvatarBase64()
                        val needsProfilePush = devices.any { dev ->
                            (myNick.isNotBlank() && dev.policy.parentNickname != myNick) ||
                                dev.policy.parentAvatarBase64 != myAvatar
                        }
                        val profileSig = "$pid|$myNick|${myAvatar.hashCode()}|" +
                            devices.joinToString(",") {
                                "${it.policy.childDeviceId}:${it.policy.parentNickname}:${it.policy.parentAvatarBase64.hashCode()}"
                            }
                        if (needsProfilePush && profileSig != lastProfileSyncSignature) {
                            lastProfileSyncSignature = profileSig
                            launch {
                                firebaseRepository.syncParentProfileToPairedDevices(pid, myNick, myAvatar)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun initialState(): ParentUiState {
        val uid = firebaseRepository.currentAuthUid().orEmpty()
        val email = preferences.getParentEmail()
        val pinHash = preferences.getParentPinHash()
        val stage = when {
            uid.isBlank() -> ParentAuthStage.LOGIN_OR_REGISTER
            pinHash.isBlank() -> ParentAuthStage.CREATE_PIN
            else -> ParentAuthStage.PIN_GATE
        }
        val lockout = if (stage == ParentAuthStage.PIN_GATE && uid.isNotBlank()) {
            preferences.getParentPinLockoutState(uid)
        } else {
            PinLockoutPolicy.reset()
        }
        val preCheck = if (stage == ParentAuthStage.PIN_GATE && uid.isNotBlank()) {
            PinLockoutPolicy.checkPreAttempt(lockout, System.currentTimeMillis())
        } else {
            PinPreCheck.Allowed
        }
        return ParentUiState(
            authStage = stage,
            parentId = uid,
            parentEmail = email,
            parentNickname = preferences.getEffectiveParentDisplayName(),
            parentAvatarBase64 = preferences.getParentAvatarBase64(),
            selectedChildId = preferences.getSelectedChildId(),
            savedParentAccounts = preferences.getSavedParentAccounts(),
            pinLockoutStage = lockout.lockoutStage,
            pinLockoutRemainingSeconds = (preCheck as? PinPreCheck.Locked)?.remainingSeconds ?: 0,
            requiresBiometricUnlock = preCheck is PinPreCheck.BiometricRequired,
            pinError = when (preCheck) {
                is PinPreCheck.Locked -> preCheck.message
                is PinPreCheck.BiometricRequired -> preCheck.message
                PinPreCheck.Allowed -> null
            }
        )
    }

    fun signIn(email: String, password: String) {
        if (email.isBlank() || password.length < 6) {
            _localState.update { it.copy(authError = "Enter a valid email and at least 6-character password.") }
            return
        }
        authJob?.cancel()
        authJob = viewModelScope.launch {
            _localState.update { it.copy(isAuthLoading = true, authError = null) }
            firebaseRepository.signInParent(email, password)
                .onSuccess { (uid, pinHash) ->
                    preferences.clearParentPinLockoutState(uid)
                    pinLockoutTickerJob?.cancel()
                    parentIdFlow.value = uid
                    _localState.update {
                        it.copy(
                            isAuthLoading = false,
                            parentId = uid,
                            parentEmail = email.trim(),
                            parentNickname = preferences.getEffectiveParentDisplayName(),
                            parentAvatarBase64 = preferences.getParentAvatarBase64(),
                            authStage = if (pinHash.isBlank()) ParentAuthStage.CREATE_PIN else ParentAuthStage.AUTHENTICATED,
                            authError = null,
                            pinError = null,
                            pinLockoutRemainingSeconds = 0,
                            pinLockoutStage = 0,
                            requiresBiometricUnlock = false
                        )
                    }
                }
                .onFailure { err ->
                    _localState.update {
                        it.copy(
                            isAuthLoading = false,
                            authError = err.localizedMessage ?: "Sign-in failed. Check Firebase configuration."
                        )
                    }
                }
        }
    }

    fun register(
        email: String,
        password: String,
        pin: String,
        nickname: String = "",
        avatarBase64: String = ""
    ) {
        if (email.isBlank() || password.length < 6) {
            _localState.update { it.copy(authError = "Enter a valid email and at least 6-character password.") }
            return
        }
        if (!PinHasher.isValidPinFormat(pin)) {
            _localState.update { it.copy(authError = "Enter a 4-digit numeric Parent PIN.") }
            return
        }
        authJob?.cancel()
        authJob = viewModelScope.launch {
            _localState.update { it.copy(isAuthLoading = true, authError = null) }
            firebaseRepository.registerParent(email, password, pin, nickname, avatarBase64)
                .onSuccess { uid ->
                    preferences.clearParentPinLockoutState(uid)
                    pinLockoutTickerJob?.cancel()
                    parentIdFlow.value = uid
                    _localState.update {
                        it.copy(
                            isAuthLoading = false,
                            parentId = uid,
                            parentEmail = email.trim(),
                            parentNickname = preferences.getEffectiveParentDisplayName(),
                            parentAvatarBase64 = preferences.getParentAvatarBase64(),
                            authStage = ParentAuthStage.AUTHENTICATED,
                            authError = null,
                            pinError = null,
                            pinLockoutRemainingSeconds = 0,
                            pinLockoutStage = 0,
                            requiresBiometricUnlock = false
                        )
                    }
                }
                .onFailure { err ->
                    _localState.update {
                        it.copy(
                            isAuthLoading = false,
                            authError = err.localizedMessage ?: "Registration failed. Check Firebase Auth setup."
                        )
                    }
                }
        }
    }

    fun openProfileSheet() {
        _localState.update { it.copy(showProfileSheet = true) }
    }

    fun closeProfileSheet() {
        _localState.update { it.copy(showProfileSheet = false) }
    }

    fun openEditDeviceSheet(childDeviceId: String) {
        _localState.update { it.copy(editingChildDeviceId = childDeviceId, deviceProfileError = null) }
    }

    fun closeEditDeviceSheet() {
        _localState.update { it.copy(editingChildDeviceId = null, deviceProfileError = null) }
    }

    fun saveChildDeviceProfile(
        childDeviceId: String,
        deviceName: String,
        productName: String,
        phoneFinish: String,
        devicePhotoBase64: String
    ) {
        viewModelScope.launch {
            _localState.update { it.copy(isSavingDeviceProfile = true, deviceProfileError = null) }
            firebaseRepository.updateChildDeviceProfile(
                childDeviceId = childDeviceId,
                deviceName = deviceName,
                productName = productName,
                phoneFinish = phoneFinish,
                devicePhotoBase64 = devicePhotoBase64
            ).onSuccess {
                _localState.update {
                    it.copy(
                        isSavingDeviceProfile = false,
                        editingChildDeviceId = null,
                        deviceProfileError = null,
                        statusBanner = "Device preview updated"
                    )
                }
            }.onFailure { err ->
                _localState.update {
                    it.copy(
                        isSavingDeviceProfile = false,
                        deviceProfileError = err.localizedMessage ?: "Failed to update device preview",
                        statusBanner = err.localizedMessage ?: "Failed to update device preview"
                    )
                }
            }
        }
    }

    fun saveParentProfile(nickname: String, avatarBase64: String) {
        val pid = _localState.value.parentId
        viewModelScope.launch {
            _localState.update { it.copy(isSavingProfile = true) }
            firebaseRepository.updateParentProfile(pid, nickname, avatarBase64)
                .onSuccess {
                    _localState.update {
                        it.copy(
                            isSavingProfile = false,
                            showProfileSheet = false,
                            parentNickname = preferences.getEffectiveParentDisplayName(),
                            parentAvatarBase64 = preferences.getParentAvatarBase64(),
                            statusBanner = "Profile updated"
                        )
                    }
                }
                .onFailure { err ->
                    _localState.update {
                        it.copy(
                            isSavingProfile = false,
                            showProfileSheet = false,
                            parentNickname = preferences.getEffectiveParentDisplayName(),
                            parentAvatarBase64 = preferences.getParentAvatarBase64(),
                            statusBanner = "Saved locally (${err.localizedMessage ?: "offline"})"
                        )
                    }
                }
        }
    }

    fun createParentPin(pin: String) {
        if (!PinHasher.isValidPinFormat(pin)) {
            _localState.update { it.copy(pinError = "PIN must be 4 digits") }
            return
        }
        val pid = _localState.value.parentId
        viewModelScope.launch {
            _localState.update { it.copy(isAuthLoading = true, pinError = null) }
            firebaseRepository.saveParentPin(pid, pin)
                .onSuccess {
                    preferences.clearParentPinLockoutState(pid)
                    pinLockoutTickerJob?.cancel()
                    _localState.update {
                        it.copy(
                            isAuthLoading = false,
                            authStage = ParentAuthStage.AUTHENTICATED,
                            pinError = null,
                            pinLockoutRemainingSeconds = 0,
                            pinLockoutStage = 0,
                            requiresBiometricUnlock = false
                        )
                    }
                }
                .onFailure { err ->
                    _localState.update {
                        it.copy(
                            isAuthLoading = false,
                            pinError = err.localizedMessage ?: "Failed to save Parent PIN"
                        )
                    }
                }
        }
    }

    private fun startPinLockoutTicker(pid: String) {
        pinLockoutTickerJob?.cancel()
        if (pid.isBlank()) return
        pinLockoutTickerJob = viewModelScope.launch {
            while (true) {
                val state = preferences.getParentPinLockoutState(pid)
                val check = PinLockoutPolicy.checkPreAttempt(state, System.currentTimeMillis())
                when (check) {
                    is PinPreCheck.Locked -> {
                        _localState.update {
                            it.copy(
                                pinLockoutRemainingSeconds = check.remainingSeconds,
                                pinLockoutStage = check.stage,
                                requiresBiometricUnlock = false,
                                pinError = check.message
                            )
                        }
                        delay(450L)
                    }
                    is PinPreCheck.BiometricRequired -> {
                        _localState.update {
                            it.copy(
                                pinLockoutRemainingSeconds = 0,
                                pinLockoutStage = state.lockoutStage,
                                requiresBiometricUnlock = true,
                                pinError = check.message
                            )
                        }
                        break
                    }
                    PinPreCheck.Allowed -> {
                        _localState.update {
                            it.copy(
                                pinLockoutRemainingSeconds = 0,
                                pinLockoutStage = state.lockoutStage,
                                requiresBiometricUnlock = false,
                                pinError = null
                            )
                        }
                        break
                    }
                }
            }
        }
    }

    fun verifyParentPin(pin: String) {
        if (_localState.value.isAuthLoading || _localState.value.isPinUnlockAnimating) return
        val pid = _localState.value.parentId.ifBlank { preferences.getParentId() }
        val currentLockState = preferences.getParentPinLockoutState(pid)
        val preCheck = PinLockoutPolicy.checkPreAttempt(currentLockState, System.currentTimeMillis())
        when (preCheck) {
            is PinPreCheck.Locked -> {
                _localState.update {
                    it.copy(
                        pinLockoutRemainingSeconds = preCheck.remainingSeconds,
                        pinLockoutStage = preCheck.stage,
                        requiresBiometricUnlock = false,
                        pinError = preCheck.message
                    )
                }
                startPinLockoutTicker(pid)
                return
            }
            is PinPreCheck.BiometricRequired -> {
                _localState.update {
                    it.copy(
                        pinLockoutRemainingSeconds = 0,
                        pinLockoutStage = currentLockState.lockoutStage,
                        requiresBiometricUnlock = true,
                        pinError = preCheck.message
                    )
                }
                return
            }
            PinPreCheck.Allowed -> Unit
        }

        val expected = preferences.getParentPinHash()
        if (PinHasher.verifyPin(pin, pid, expected)) {
            clearLockoutAndUnlock(pid)
            return
        }

        // Fall back cleanly to Firestore parentPinHash in case local PIN hash was stale/cleared
        pinVerifyJob?.cancel()
        pinVerifyJob = viewModelScope.launch {
            if (expected.isNotBlank() && !firebaseRepository.isOnline()) {
                val latestState = preferences.getParentPinLockoutState(pid)
                val failure = PinLockoutPolicy.recordWrongPin(latestState, System.currentTimeMillis())
                preferences.setParentPinLockoutState(pid, failure.nextState)
                _localState.update {
                    it.copy(
                        isAuthLoading = false,
                        pinError = failure.message,
                        pinLockoutRemainingSeconds = failure.lockedSeconds,
                        pinLockoutStage = failure.nextState.lockoutStage,
                        requiresBiometricUnlock = failure.requiresBiometric
                    )
                }
                if (failure.lockedSeconds > 0) {
                    startPinLockoutTicker(pid)
                }
                return@launch
            }
            _localState.update { it.copy(isAuthLoading = true, pinError = null) }
            val remoteResult = if (firebaseRepository.isOnline()) {
                firebaseRepository.fetchParentPinHashResult(pid)
            } else {
                Result.failure(IllegalStateException("Offline"))
            }
            val remoteHash = remoteResult.getOrNull().orEmpty()
            if (remoteHash.isNotBlank() && PinHasher.verifyPin(pin, pid, remoteHash)) {
                preferences.setParentPinHash(remoteHash)
                clearLockoutAndUnlock(pid)
            } else if (expected.isBlank() && remoteResult.isSuccess && remoteHash.isBlank() && pid.isNotBlank()) {
                preferences.clearParentPinLockoutState(pid)
                pinLockoutTickerJob?.cancel()
                _localState.update {
                    it.copy(
                        isAuthLoading = false,
                        authStage = ParentAuthStage.CREATE_PIN,
                        pinError = null,
                        pinLockoutRemainingSeconds = 0,
                        pinLockoutStage = 0,
                        requiresBiometricUnlock = false
                    )
                }
            } else if (expected.isBlank() && remoteResult.isFailure) {
                _localState.update {
                    it.copy(
                        isAuthLoading = false,
                        pinError = "Unable to verify Parent PIN offline. Connect to internet and try again."
                    )
                }
            } else {
                val latestState = preferences.getParentPinLockoutState(pid)
                val failure = PinLockoutPolicy.recordWrongPin(latestState, System.currentTimeMillis())
                preferences.setParentPinLockoutState(pid, failure.nextState)
                _localState.update {
                    it.copy(
                        isAuthLoading = false,
                        pinError = failure.message,
                        pinLockoutRemainingSeconds = failure.lockedSeconds,
                        pinLockoutStage = failure.nextState.lockoutStage,
                        requiresBiometricUnlock = failure.requiresBiometric
                    )
                }
                if (failure.lockedSeconds > 0) {
                    startPinLockoutTicker(pid)
                }
            }
        }
    }

    private fun clearLockoutAndUnlock(pid: String) {
        if (pid.isNotBlank()) {
            preferences.clearParentPinLockoutState(pid)
        }
        pinLockoutTickerJob?.cancel()
        _localState.update {
            it.copy(
                pinLockoutRemainingSeconds = 0,
                pinLockoutStage = 0,
                requiresBiometricUnlock = false,
                pinError = null
            )
        }
        triggerPinUnlockTransition()
    }

    fun onBiometricUnlockSucceeded() {
        val pid = _localState.value.parentId.ifBlank { preferences.getParentId() }
        clearLockoutAndUnlock(pid)
    }

    fun onBiometricUnlockFailed(errorMessage: String) {
        _localState.update { it.copy(pinError = errorMessage) }
    }

    private fun triggerPinUnlockTransition() {
        pinUnlockJob?.cancel()
        _localState.update {
            it.copy(
                isAuthLoading = false,
                isPinUnlockAnimating = true,
                pinError = null
            )
        }
        pinUnlockJob = viewModelScope.launch {
            delay(280L)
            _localState.update {
                it.copy(
                    isPinUnlockAnimating = false,
                    authStage = ParentAuthStage.AUTHENTICATED,
                    pinError = null
                )
            }
        }
    }

    fun clearPinError() {
        if (_localState.value.pinLockoutRemainingSeconds > 0 || _localState.value.requiresBiometricUnlock) {
            return
        }
        _localState.update { it.copy(pinError = null) }
    }

    fun clearPinResetError() {
        _localState.update { it.copy(pinResetError = null) }
    }

    fun changePinWithCurrentPin(
        currentPin: String,
        newPin: String,
        onCompleted: () -> Unit = {}
    ) {
        if (_localState.value.isResettingPin) return
        if (!PinHasher.isValidPinFormat(currentPin)) {
            _localState.update { it.copy(pinResetError = "Enter your current 4-digit PIN.") }
            return
        }
        if (!PinHasher.isValidPinFormat(newPin)) {
            _localState.update { it.copy(pinResetError = "New PIN must be 4 numeric digits.") }
            return
        }
        val pid = _localState.value.parentId.ifBlank { preferences.getParentId() }
        if (pid.isBlank()) {
            _localState.update { it.copy(pinResetError = "Parent account is not signed in.") }
            return
        }
        viewModelScope.launch {
            _localState.update { it.copy(isResettingPin = true, pinResetError = null) }
            val localHash = preferences.getParentPinHash()
            val expectedHash = localHash.ifBlank { firebaseRepository.fetchParentPinHash(pid).orEmpty() }
            if (expectedHash.isBlank() || !PinHasher.verifyPin(currentPin, pid, expectedHash)) {
                _localState.update {
                    it.copy(
                        isResettingPin = false,
                        pinResetError = "Current 4-digit PIN is incorrect."
                    )
                }
                return@launch
            }
            firebaseRepository.saveParentPin(pid, newPin)
                .onSuccess {
                    _localState.update {
                        it.copy(
                            isResettingPin = false,
                            pinResetError = null,
                            pinError = null
                        )
                    }
                    showBanner("Parent PIN updated & synced to child devices")
                    onCompleted()
                }
                .onFailure { err ->
                    _localState.update {
                        it.copy(
                            isResettingPin = false,
                            pinResetError = err.localizedMessage ?: "Failed to update Parent PIN"
                        )
                    }
                }
        }
    }

    fun resetPinWithAccountPassword(
        email: String,
        password: String,
        newPin: String,
        onCompleted: () -> Unit = {}
    ) {
        if (_localState.value.isResettingPin) return
        if (password.length < 6) {
            _localState.update { it.copy(pinResetError = "Enter your account password (min 6 characters).") }
            return
        }
        if (!PinHasher.isValidPinFormat(newPin)) {
            _localState.update { it.copy(pinResetError = "New PIN must be 4 numeric digits.") }
            return
        }
        viewModelScope.launch {
            _localState.update { it.copy(isResettingPin = true, pinResetError = null) }
            firebaseRepository.verifyPasswordAndResetParentPin(email, password, newPin)
                .onSuccess { (uid, _) ->
                    preferences.clearParentPinLockoutState(uid)
                    pinLockoutTickerJob?.cancel()
                    parentIdFlow.value = uid
                    _localState.update {
                        it.copy(
                            isResettingPin = false,
                            pinResetError = null,
                            resetEmailMessage = null,
                            pinError = null,
                            pinLockoutRemainingSeconds = 0,
                            pinLockoutStage = 0,
                            requiresBiometricUnlock = false,
                            parentId = uid,
                            parentEmail = preferences.getParentEmail(),
                            parentNickname = preferences.getEffectiveParentDisplayName(),
                            parentAvatarBase64 = preferences.getParentAvatarBase64(),
                            authStage = ParentAuthStage.AUTHENTICATED
                        )
                    }
                    showBanner("Parent PIN reset & synced to child devices!")
                    onCompleted()
                }
                .onFailure { err ->
                    _localState.update {
                        it.copy(
                            isResettingPin = false,
                            pinResetError = err.localizedMessage ?: "Password verification failed"
                        )
                    }
                }
        }
    }

    fun resetPinWithFingerprintVerified(
        newPin: String,
        onCompleted: () -> Unit = {}
    ) {
        if (_localState.value.isResettingPin) return
        if (!PinHasher.isValidPinFormat(newPin)) {
            _localState.update { it.copy(pinResetError = "New PIN must be 4 numeric digits.") }
            return
        }
        viewModelScope.launch {
            _localState.update { it.copy(isResettingPin = true, pinResetError = null) }
            firebaseRepository.resetParentPinAfterDeviceVerification(newPin)
                .onSuccess { (uid, _) ->
                    preferences.clearParentPinLockoutState(uid)
                    pinLockoutTickerJob?.cancel()
                    parentIdFlow.value = uid
                    _localState.update {
                        it.copy(
                            isResettingPin = false,
                            pinResetError = null,
                            resetEmailMessage = null,
                            pinError = null,
                            pinLockoutRemainingSeconds = 0,
                            pinLockoutStage = 0,
                            requiresBiometricUnlock = false,
                            parentId = uid,
                            parentEmail = preferences.getParentEmail(),
                            parentNickname = preferences.getEffectiveParentDisplayName(),
                            parentAvatarBase64 = preferences.getParentAvatarBase64(),
                            authStage = ParentAuthStage.AUTHENTICATED
                        )
                    }
                    showBanner("Parent PIN reset via Fingerprint & synced to child devices!")
                    onCompleted()
                }
                .onFailure { err ->
                    _localState.update {
                        it.copy(
                            isResettingPin = false,
                            pinResetError = err.localizedMessage ?: "Failed to reset PIN"
                        )
                    }
                }
        }
    }

    fun sendPasswordResetEmail(emailInput: String) {
        if (_localState.value.isSendingResetEmail) return
        val target = emailInput.trim().ifBlank {
            _localState.value.parentEmail.ifBlank { preferences.getParentEmail() }
        }
        viewModelScope.launch {
            _localState.update {
                it.copy(
                    isSendingResetEmail = true,
                    pinResetError = null,
                    authError = null,
                    resetEmailMessage = null
                )
            }
            firebaseRepository.sendPasswordResetEmail(target)
                .onSuccess { sentEmail ->
                    _localState.update {
                        it.copy(
                            isSendingResetEmail = false,
                            resetEmailMessage = "Password reset link sent to $sentEmail. Check Inbox/Spam to set a new password.",
                            statusBanner = "Reset link sent to $sentEmail"
                        )
                    }
                }
                .onFailure { err ->
                    val errText = err.localizedMessage ?: "Failed to send password reset email"
                    _localState.update {
                        it.copy(
                            isSendingResetEmail = false,
                            pinResetError = errText,
                            authError = errText
                        )
                    }
                }
        }
    }

    fun selectChild(childDeviceId: String) {
        preferences.setSelectedChildId(childDeviceId)
        _localState.update { it.copy(selectedChildId = childDeviceId) }
    }

    fun openPairSheet() {
        val currentIds = uiState.value.pairedDevices.map { it.policy.childDeviceId }.toSet()
        deviceIdsSnapshotBeforePair = if (currentIds.isNotEmpty()) currentIds else latestKnownRemoteDeviceIds
        pairSheetOpenedAtMs = System.currentTimeMillis()
        _localState.update { it.copy(showPairSheet = true, relinkTargetDevice = null, pairingError = null) }
        regeneratePairingCode()
    }

    fun openRelinkFromCatalog(entry: ChildDeviceCatalogEntry) {
        val currentIds = uiState.value.pairedDevices.map { it.policy.childDeviceId }.toSet()
        deviceIdsSnapshotBeforePair = if (currentIds.isNotEmpty()) currentIds else latestKnownRemoteDeviceIds
        pairSheetOpenedAtMs = System.currentTimeMillis()
        _localState.update {
            it.copy(
                showAllDevicesSheet = false,
                showPairSheet = true,
                relinkTargetDevice = entry,
                pairingError = null
            )
        }
        regeneratePairingCode()
    }

    fun removeCatalogDevice(childDeviceId: String) {
        if (childDeviceId.isBlank()) return
        viewModelScope.launch {
            firebaseRepository.removeCatalogDevice(childDeviceId)
                .onSuccess { showBanner("Removed device from saved catalog") }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to remove catalog device") }
        }
    }

    fun closePairSheet() {
        _localState.update { it.copy(showPairSheet = false, relinkTargetDevice = null) }
    }

    fun regeneratePairingCode() {
        val pid = _localState.value.parentId
        if (pid.isBlank()) return
        viewModelScope.launch {
            _localState.update { it.copy(isGeneratingPairCode = true, pairingError = null) }
            val resolvedPinHash = preferences.getParentPinHash().ifBlank {
                firebaseRepository.fetchParentPinHash(pid).orEmpty().also { fetched ->
                    if (fetched.isNotBlank()) preferences.setParentPinHash(fetched)
                }
            }
            firebaseRepository.generatePairingSession(
                parentId = pid,
                pinHash = resolvedPinHash,
                relinkTarget = _localState.value.relinkTargetDevice
            )
                .onSuccess { session ->
                    _localState.update {
                        it.copy(
                            pairingSession = session,
                            isGeneratingPairCode = false,
                            pairingError = null
                        )
                    }
                }
                .onFailure { err ->
                    _localState.update {
                        it.copy(
                            isGeneratingPairCode = false,
                            pairingError = err.localizedMessage ?: "Unable to create pairing code"
                        )
                    }
                }
        }
    }

    fun setDeviceLocked(locked: Boolean) {
        val child = uiState.value.selectedChild ?: return
        viewModelScope.launch {
            firebaseRepository.setDeviceLocked(child.policy.childDeviceId, locked)
                .onSuccess {
                    showBanner(if (locked) "Lock command sent to ${child.policy.deviceName}" else "Device unlocked")
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update lock state") }
        }
    }

    fun setStudyMode(enabled: Boolean, selectedPackages: Set<String>? = null) {
        val child = uiState.value.selectedChild ?: return
        viewModelScope.launch {
            firebaseRepository.setStudyMode(child.policy.childDeviceId, enabled, selectedPackages)
                .onSuccess {
                    val count = selectedPackages?.size ?: child.policy.studyModeBlockedPackages.size
                    showBanner(
                        when {
                            !enabled -> "Study Mode turned off"
                            count > 0 -> "Study Mode activated ($count app rule(s))"
                            else -> "Study Mode activated"
                        }
                    )
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update Study Mode") }
        }
    }

    fun setCutAllSocialInternet(enabled: Boolean, selectedPackages: Set<String>? = null) {
        val child = uiState.value.selectedChild ?: return
        val policy = child.policy
        viewModelScope.launch {
            firebaseRepository.setCutAllSocialInternet(
                child.policy.childDeviceId, enabled, selectedPackages,
                keepSafeBrowsingOff = !policy.dnsFilterEnabled
            )
                .onSuccess {
                    if (!enabled &&
                        !policy.blockAdultDomains &&
                        !policy.blockSocialWeb &&
                        policy.internetBlockedPackages.isEmpty() &&
                        policy.blockedDomains.isEmpty()
                    ) {
                        firebaseRepository.setDnsFilterConfig(policy.childDeviceId, enabled = false, blockSocialWeb = null, blockAdultDomains = null)
                    }
                    val count = selectedPackages?.size ?: child.policy.cutSocialInternetPackages.size
                    showBanner(
                        when {
                            !enabled -> "Social internet restored"
                            count > 0 -> "Social internet cut ($count app rule(s))"
                            else -> "All social media internet cut"
                        }
                    )
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update social internet") }
        }
    }

    fun setProtectionEnabled(enabled: Boolean) {
        val child = uiState.value.selectedChild ?: return
        if (!child.policy.childSetupComplete) {
            showBanner("Allow all required permissions on ${child.policy.deviceName} first.")
            return
        }
        viewModelScope.launch {
            firebaseRepository.setProtectionEnabled(child.policy.childDeviceId, enabled)
                .onSuccess {
                    showBanner(
                        if (enabled) {
                            "Protection turned ON for ${child.policy.deviceName}"
                        } else {
                            "Protection turned OFF for ${child.policy.deviceName} (device stays linked)"
                        }
                    )
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update protection state") }
        }
    }

    fun setHideAppIcon(
        hidden: Boolean,
        mode: HideAppMode = if (hidden) HideAppMode.STEALTH_CALCULATOR else HideAppMode.VISIBLE
    ) {
        val child = uiState.value.selectedChild ?: return
        val effectiveMode = if (hidden) {
            if (mode == HideAppMode.VISIBLE) HideAppMode.STEALTH_CALCULATOR else mode
        } else {
            HideAppMode.VISIBLE
        }
        viewModelScope.launch {
            firebaseRepository.setHideAppIcon(child.policy.childDeviceId, hidden, effectiveMode)
                .onSuccess {
                    showBanner(
                        when (effectiveMode) {
                            HideAppMode.STEALTH_CALCULATOR ->
                                "Stealth Calculator active — ShieldGuard hidden on ${child.policy.deviceName}"
                            HideAppMode.HIDDEN_NO_ICON ->
                                "Zero-icon hide sent to ${child.policy.deviceName}"
                            HideAppMode.VISIBLE ->
                                "ShieldGuard icon restored on ${child.policy.deviceName}"
                        }
                    )
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update app visibility") }
        }
    }

    fun setRequirePinAfterBoot(enabled: Boolean) {
        val child = uiState.value.selectedChild ?: return
        viewModelScope.launch {
            firebaseRepository.setRequirePinAfterBoot(child.policy.childDeviceId, enabled)
                .onSuccess {
                    showBanner(
                        if (enabled) "Shield PIN required after restart for ${child.policy.deviceName}"
                        else "Post-restart Shield PIN disabled for ${child.policy.deviceName}"
                    )
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update restart PIN rule") }
        }
    }

    fun setBlockPowerMenu(enabled: Boolean) {
        val child = uiState.value.selectedChild ?: return
        viewModelScope.launch {
            firebaseRepository.setBlockPowerMenu(child.policy.childDeviceId, enabled)
                .onSuccess {
                    showBanner(
                        if (enabled) "Power & Restart menu PIN guard active on ${child.policy.deviceName}"
                        else "Power & Restart menu guard turned off"
                    )
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update power menu guard") }
        }
    }

    fun setAntiBypassGuard(enabled: Boolean) {
        val child = uiState.value.selectedChild ?: return
        viewModelScope.launch {
            firebaseRepository.setAntiBypassGuard(child.policy.childDeviceId, enabled)
                .onSuccess {
                    showBanner(
                        if (enabled) "Anti-Bypass Guard active on ${child.policy.deviceName}"
                        else "Anti-Bypass Guard turned off"
                    )
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update Anti-Bypass Guard") }
        }
    }

    fun applyReelsLimit(limit: Int) {
        val child = uiState.value.selectedChild ?: return
        val clamped = limit.coerceIn(0, 500)
        viewModelScope.launch {
            firebaseRepository.setReelsLimit(child.policy.childDeviceId, clamped)
                .onSuccess {
                    showBanner(
                        if (clamped == 0) {
                            "Overall Reels limit cleared (Unlimited) for ${child.policy.deviceName}"
                        } else {
                            "Daily Reels limit set to $clamped for ${child.policy.deviceName}"
                        }
                    )
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update Reels limit") }
        }
    }

    fun setAppReelsLimit(packageName: String, limit: Int?) {
        val child = uiState.value.selectedChild ?: return
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        val appName = SocialAppCatalog.findByPackage(canonical)?.displayName
            ?: child.installedApps[canonical]
            ?: canonical.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        val target = limit?.coerceIn(1, 500)
        viewModelScope.launch {
            firebaseRepository.setAppReelsLimit(
                childDeviceId = child.policy.childDeviceId,
                packageName = canonical,
                limit = target
            ).onSuccess {
                showBanner(
                    when {
                        target != null ->
                            "$appName Reels limit set to $target for ${child.policy.deviceName}"
                        child.policy.hasGlobalReelsLimit() ->
                            "$appName custom limit cleared (global ${child.policy.reelsLimit})"
                        else ->
                            "$appName custom Reels limit removed"
                    }
                )
            }.onFailure { showBanner(it.localizedMessage ?: "Failed to update app Reels limit") }
        }
    }

    fun setAppTimeLimit(packageName: String, minutes: Int?) {
        val child = uiState.value.selectedChild ?: return
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        val appName = child.installedApps[canonical] ?: canonical
        viewModelScope.launch {
            firebaseRepository.setAppTimeLimit(child.policy.childDeviceId, canonical, minutes)
                .onSuccess {
                    showBanner(if (minutes != null) "$appName time limit set to $minutes min" else "$appName time limit removed")
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update app time limit") }
        }
    }

    fun toggleAppLock(packageName: String, lock: Boolean) {
        val child = uiState.value.selectedChild ?: return
        viewModelScope.launch {
            firebaseRepository.setPackageBlocked(
                childDeviceId = child.policy.childDeviceId,
                packageName = packageName,
                blocked = lock,
                currentBlocked = child.policy.blockedPackages
            ).onFailure { showBanner(it.localizedMessage ?: "Failed to update app lock") }
        }
    }

    fun toggleInternetKillSwitch(packageName: String, cutInternet: Boolean) {
        val child = uiState.value.selectedChild ?: return
        val policy = child.policy
        viewModelScope.launch {
            firebaseRepository.setPackageInternetBlocked(
                childDeviceId = child.policy.childDeviceId,
                packageName = packageName,
                blocked = cutInternet,
                currentBlocked = child.policy.internetBlockedPackages
            ).onSuccess {
                val remaining = policy.internetBlockedPackages
                    .map(SocialAppCatalog::canonicalPackageFor)
                    .toSet() - SocialAppCatalog.canonicalPackageFor(packageName)
                if (!cutInternet &&
                    remaining.isEmpty() &&
                    !policy.cutAllSocialInternet &&
                    !policy.blockAdultDomains &&
                    !policy.blockSocialWeb &&
                    policy.blockedDomains.isEmpty()
                ) {
                    firebaseRepository.setDnsFilterConfig(policy.childDeviceId, enabled = false, blockSocialWeb = null, blockAdultDomains = null)
                }
            }.onFailure { showBanner(it.localizedMessage ?: "Failed to update internet rule") }
        }
    }

    private suspend fun removeUninstalledChild(childId: String) {
        val parentId = _localState.value.parentId
        firebaseRepository.unlinkChildDevice(childId, FirebaseRepository.REASON_CHILD_UNINSTALL, parentId).onSuccess {
            presenceManager.removeStatus(childId)
            preferences.removeCachedPairedDevice(parentId, childId)
            preferences.saveKnownDeviceNames(parentId, preferences.getKnownDeviceNames(parentId) - childId)
            if (preferences.getSelectedChildId() == childId) preferences.setSelectedChildId("")
        }
    }

    fun unlinkSelectedChild() {
        val child = uiState.value.selectedChild ?: return
        val parentId = _localState.value.parentId
        val childId = child.policy.childDeviceId
        val childName = child.policy.deviceName
        viewModelScope.launch {
            firebaseRepository.unlinkChildDevice(
                childDeviceId = childId,
                reason = "parent_unlink",
                knownParentId = parentId
            )
                .onSuccess {
                    val now = System.currentTimeMillis()
                    preferences.removeCachedPairedDevice(parentId, childId)
                    val remainingKnown = preferences.getKnownDeviceNames(parentId).toMutableMap()
                    remainingKnown.remove(childId)
                    preferences.saveKnownDeviceNames(parentId, remainingKnown)
                    preferences.appendParentActivityAlert(
                        parentId,
                        SecurityAlert(
                            id = "unlink_${childId}_${now / 15_000L}",
                            type = SecurityAlertType.DEVICE_UNLINKED,
                            title = "Phone Unlinked: $childName",
                            detail = "Unlinked from Parent console. Use 3-dot menu -> Devices -> Add More Device to re-pair.",
                            timestamp = now
                        )
                    )
                    if (preferences.getSelectedChildId() == childId) {
                        preferences.setSelectedChildId("")
                    }
                    _localState.update { state ->
                        state.copy(
                            selectedChildId = if (state.selectedChildId == childId) "" else state.selectedChildId,
                            showSchedulesSheet = false,
                            editingChildDeviceId = if (state.editingChildDeviceId == childId) null else state.editingChildDeviceId
                        )
                    }
                    showBanner("$childName unlinked")
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to unlink device") }
        }
    }

    fun unlinkAllChildrenBeforeUninstall() {
        val parentId = _localState.value.parentId.ifBlank { preferences.getParentId() }
        if (parentId.isBlank()) {
            showBanner("Sign in as Parent first to disconnect devices.")
            return
        }
        viewModelScope.launch {
            firebaseRepository.unlinkAllDevicesForParent(parentId, presenceManager)
                .onSuccess { count ->
                    val now = System.currentTimeMillis()
                    if (count > 0) {
                        preferences.appendParentActivityAlert(
                            parentId,
                            SecurityAlert(
                                id = "unlink_all_${now / 10_000L}",
                                type = SecurityAlertType.DEVICE_UNLINKED,
                                title = "Disconnected $count Child Device(s)",
                                detail = "All child phones were unlinked and VPN shield was stopped.",
                                timestamp = now
                            )
                        )
                    }
                    _localState.update { state ->
                        state.copy(
                            selectedChildId = "",
                            showSchedulesSheet = false,
                            showAllDevicesSheet = false,
                            editingChildDeviceId = null
                        )
                    }
                    showBanner(
                        if (count > 0) {
                            "Disconnected $count child device(s). Safe to uninstall now."
                        } else {
                            "No connected child devices remaining."
                        }
                    )
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to disconnect child devices") }
        }
    }

    fun openAlertsSheet() {
        val pid = _localState.value.parentId
        if (pid.isNotBlank()) {
            val maxAlertTs = uiState.value.securityAlerts.maxOfOrNull { it.timestamp } ?: 0L
            preferences.setAlertsSeenAtMs(pid, maxOf(System.currentTimeMillis(), maxAlertTs))
        }
        _localState.update { it.copy(showAlertsSheet = true, activeLiveNotification = null) }
    }

    fun closeAlertsSheet() {
        _localState.update { it.copy(showAlertsSheet = false) }
    }

    fun openExtendRequestPopup(request: BonusRequest) {
        _localState.update {
            it.copy(
                selectedExtendRequestForPopup = request,
                activeLiveNotification = null
            )
        }
    }

    fun closeExtendRequestPopup() {
        _localState.update { it.copy(selectedExtendRequestForPopup = null) }
    }

    fun dismissLiveNotification() {
        _localState.update { it.copy(activeLiveNotification = null) }
    }

    fun dismissAlert(alert: SecurityAlert) {
        val pid = _localState.value.parentId
        if (pid.isBlank()) return
        val stableKey = alertDedupeKey(alert)
        preferences.addDismissedAlertKey(pid, stableKey)
        if (alert.id.isNotBlank()) {
            preferences.addDismissedAlertKey(pid, alert.id)
            preferences.removeParentActivityAlert(pid, alert.id)
        } else {
            preferences.removeParentActivityAlert(pid, stableKey)
        }
        _localState.update { state ->
            val clearBanner = (state.activeLiveNotification as? ParentLiveNotification.AlertNotice)
                ?.alert?.let { alertDedupeKey(it) == stableKey } == true
            if (clearBanner) state.copy(activeLiveNotification = null) else state
        }
        if (alert.id.isNotBlank() && !alert.id.startsWith("link_") && !alert.id.startsWith("unlink_")) {
            val childIds = uiState.value.pairedDevices.map { it.policy.childDeviceId }.filter { it.isNotBlank() }
            viewModelScope.launch {
                childIds.forEach { cid ->
                    firebaseRepository.deleteSecurityAlert(cid, alert.id)
                }
            }
        }
    }

    fun clearAllAlerts() {
        val pid = _localState.value.parentId
        if (pid.isBlank()) return
        val currentAlerts = uiState.value.securityAlerts
        currentAlerts.forEach { alert ->
            if (alert.id.isNotBlank()) {
                preferences.addDismissedAlertKey(pid, alert.id)
            }
            preferences.addDismissedAlertKey(pid, alertDedupeKey(alert))
        }
        val now = System.currentTimeMillis()
        preferences.setAlertsClearedAtMs(pid, now)
        preferences.setAlertsSeenAtMs(pid, maxOf(now, currentAlerts.maxOfOrNull { it.timestamp } ?: 0L))
        preferences.clearParentActivityAlerts(pid)
        _localState.update {
            it.copy(
                activeLiveNotification = if (it.activeLiveNotification is ParentLiveNotification.AlertNotice) null else it.activeLiveNotification
            )
        }
        val childIds = uiState.value.pairedDevices.map { it.policy.childDeviceId }.filter { it.isNotBlank() }
        viewModelScope.launch {
            childIds.forEach { cid ->
                firebaseRepository.clearSecurityAlerts(cid)
            }
        }
    }

    fun openSchedulesSheet() {
        _localState.update { it.copy(showSchedulesSheet = true) }
    }

    fun closeSchedulesSheet() {
        _localState.update { it.copy(showSchedulesSheet = false) }
    }

    fun openAllDevicesSheet() {
        _localState.update { it.copy(showAllDevicesSheet = true) }
    }

    fun closeAllDevicesSheet() {
        _localState.update { it.copy(showAllDevicesSheet = false) }
    }

    fun setDoomscrollGuard(enabled: Boolean, threshold: Int?) {
        val child = uiState.value.selectedChild ?: return
        viewModelScope.launch {
            firebaseRepository.setDoomscrollGuard(child.policy.childDeviceId, enabled, threshold)
                .onSuccess {
                    showBanner(
                        if (enabled) "Smart Doomscroll Guard enabled"
                        else "Smart Doomscroll Guard paused"
                    )
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update Doomscroll Guard") }
        }
    }

    fun setYoutubeStudyMode(enabled: Boolean) {
        val child = uiState.value.selectedChild ?: return
        viewModelScope.launch {
            firebaseRepository.setYoutubeStudyMode(child.policy.childDeviceId, enabled)
                .onSuccess {
                    showBanner(
                        if (enabled) "YouTube Study Mode enabled"
                        else "YouTube Study Mode turned off"
                    )
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update YouTube Study Mode") }
        }
    }

    fun setBrowserStudyMode(enabled: Boolean) {
        val child = uiState.value.selectedChild ?: return
        viewModelScope.launch {
            firebaseRepository.setBrowserStudyMode(child.policy.childDeviceId, enabled)
                .onSuccess {
                    showBanner(
                        if (enabled) "Browser Study Mode enabled"
                        else "Browser Study Mode turned off"
                    )
                }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to update Browser Study Mode") }
        }
    }

    fun saveSchedules(schedules: List<ScheduleRule>, prayerReminders: PrayerReminderSettings) {
        val child = uiState.value.selectedChild ?: return
        viewModelScope.launch {
            firebaseRepository.saveSchedules(child.policy.childDeviceId, schedules, prayerReminders)
                .onSuccess { showBanner("Offline schedules updated") }
                .onFailure { showBanner(it.localizedMessage ?: "Failed to save schedules") }
        }
    }

    fun respondToBonusRequest(request: BonusRequest, approved: Boolean) {
        if (request.id in _localState.value.processingBonusRequestIds) return
        val selectedChild = uiState.value.selectedChild
        val targetChildId = request.childDeviceId.ifBlank {
            selectedChild?.policy?.childDeviceId.orEmpty()
        }
        if (targetChildId.isBlank()) return
        val targetDevice = uiState.value.pairedDevices
            .firstOrNull { it.policy.childDeviceId == targetChildId }
        val currentLimit = targetDevice?.policy?.reelsLimit ?: selectedChild?.policy?.reelsLimit ?: 0
        val deviceLabel = request.deviceName.ifBlank { targetDevice?.policy?.deviceName ?: "Child Device" }

        viewModelScope.launch {
            _localState.update { state ->
                state.copy(processingBonusRequestIds = state.processingBonusRequestIds + request.id)
            }
            firebaseRepository.respondToBonusRequest(
                childDeviceId = targetChildId,
                request = request,
                approved = approved,
                currentReelsLimit = currentLimit
            ).onSuccess {
                val msg = if (approved) {
                    if (request.requestType == com.example.app.domain.model.BonusRequestType.APP_ACCESS_MINUTES) {
                        "Accepted +${request.requestedMinutes} min access for $deviceLabel"
                    } else {
                        "Accepted +${request.requestedReels} bonus Reels for $deviceLabel"
                    }
                } else {
                    "Rejected extend request from $deviceLabel"
                }
                _localState.update { state ->
                    val clearLive = (state.activeLiveNotification as? ParentLiveNotification.ExtendRequest)?.request?.id == request.id
                    val clearPopup = state.selectedExtendRequestForPopup?.id == request.id
                    state.copy(
                        activeLiveNotification = if (clearLive) null else state.activeLiveNotification,
                        selectedExtendRequestForPopup = if (clearPopup) null else state.selectedExtendRequestForPopup
                    )
                }
                showBanner(msg)
            }.onFailure { showBanner(it.localizedMessage ?: "Failed to respond to request") }
            _localState.update {
                it.copy(processingBonusRequestIds = it.processingBonusRequestIds - request.id)
            }
        }
    }

    fun updateDnsShield(
        enabled: Boolean?,
        blockSocialWeb: Boolean?,
        blockAdultDomains: Boolean?
    ) {
        val child = uiState.value.selectedChild ?: return
        viewModelScope.launch {
            firebaseRepository.setDnsFilterConfig(
                childDeviceId = child.policy.childDeviceId,
                enabled = enabled,
                blockSocialWeb = blockSocialWeb,
                blockAdultDomains = blockAdultDomains
            ).onFailure { showBanner(it.localizedMessage ?: "Failed to update DNS Shield") }
        }
    }

    fun addBlockedDomain(rawDomain: String) {
        val child = uiState.value.selectedChild ?: return
        val normalized = BlockedDomainsCatalog.normalizeDomain(rawDomain)
        if (normalized.isBlank()) {
            showBanner("Enter a valid domain like example.com")
            return
        }
        viewModelScope.launch {
            firebaseRepository.updateBlockedDomain(child.policy.childDeviceId, normalized, add = true)
                .onFailure { showBanner(it.localizedMessage ?: "Failed to add blocked domain") }
        }
    }

    fun removeBlockedDomain(domain: String) {
        val child = uiState.value.selectedChild ?: return
        viewModelScope.launch {
            firebaseRepository.updateBlockedDomain(child.policy.childDeviceId, domain, add = false)
                .onFailure { showBanner(it.localizedMessage ?: "Failed to remove domain") }
        }
    }

    fun onPairedDeviceShown() {
        _localState.update { it.copy(justPairedChildId = null) }
    }

    fun dismissBanner() {
        _localState.update { it.copy(statusBanner = null) }
    }

    fun clearAuthError() {
        _localState.update { it.copy(authError = null, resetEmailMessage = null) }
    }

    fun continueWithSavedAccount(account: SavedParentAccount) {
        if (_localState.value.isAuthLoading || _localState.value.continuingAccountUid != null) return
        authJob?.cancel()
        authJob = viewModelScope.launch {
            _localState.update {
                it.copy(
                    isAuthLoading = true,
                    continuingAccountUid = account.uid.ifBlank { account.email },
                    authError = null
                )
            }
            firebaseRepository.signInWithSavedAccount(account)
                .onSuccess { res ->
                    when (res) {
                        is FirebaseRepository.SavedAccountSignInResult.SignedIn -> {
                            val uid = res.uid
                            val pinHash = res.pinHash
                            preferences.clearParentPinLockoutState(uid)
                            val stage = if (pinHash.isBlank()) {
                                ParentAuthStage.CREATE_PIN
                            } else {
                                ParentAuthStage.AUTHENTICATED
                            }
                            val (nick, avatar) = runCatching {
                                firebaseRepository.pullParentProfileFromCloudIfAvailable(uid)
                            }.getOrDefault(account.displayName to account.avatarBase64)
                            cloudProfileLoadedForPidFlow.value = uid
                            parentIdFlow.value = uid
                            _localState.update {
                                it.copy(
                                    isAuthLoading = false,
                                    continuingAccountUid = null,
                                    authStage = stage,
                                    parentId = uid,
                                    parentEmail = account.email,
                                    parentNickname = nick,
                                    parentAvatarBase64 = avatar,
                                    selectedChildId = preferences.getSelectedChildId(),
                                    authError = null,
                                    pinError = null
                                )
                            }
                        }
                        is FirebaseRepository.SavedAccountSignInResult.NeedsPassword -> {
                            _localState.update {
                                it.copy(
                                    isAuthLoading = false,
                                    continuingAccountUid = null,
                                    authError = res.message,
                                    prefillSignInEmail = res.account.email,
                                    prefillSignInSeq = it.prefillSignInSeq + 1L
                                )
                            }
                        }
                    }
                }
                .onFailure { err ->
                    _localState.update {
                        it.copy(
                            isAuthLoading = false,
                            continuingAccountUid = null,
                            authError = err.localizedMessage ?: "Failed to continue as ${account.displayName}"
                        )
                    }
                }
        }
    }

    fun removeSavedParentAccount(uidOrEmail: String) {
        preferences.removeSavedParentAccount(uidOrEmail)
    }

    fun switchParentAccount() {
        authJob?.cancel()
        pinVerifyJob?.cancel()
        pinUnlockJob?.cancel()
        pinLockoutTickerJob?.cancel()
        cloudProfileLoadedForPidFlow.value = ""
        firebaseRepository.signOutParent(switchRoleToUnassigned = false)
        parentIdFlow.value = ""
        _localState.value = initialState().copy(
            authStage = ParentAuthStage.LOGIN_OR_REGISTER
        )
    }

    fun signOutAndSwitchRole() {
        authJob?.cancel()
        pinVerifyJob?.cancel()
        pinUnlockJob?.cancel()
        pinLockoutTickerJob?.cancel()
        cloudProfileLoadedForPidFlow.value = ""
        firebaseRepository.signOutParent(switchRoleToUnassigned = true)
        parentIdFlow.value = ""
        _localState.value = initialState()
        preferences.setRole(AppRole.UNASSIGNED)
    }

    fun syncActiveSessionFromAuth() {
        val fresh = initialState()
        if (fresh.parentId.isNotBlank() && fresh.parentEmail.isNotBlank()) {
            preferences.saveParentAccountFromSession(
                uid = fresh.parentId,
                email = fresh.parentEmail,
                nickname = fresh.parentNickname,
                avatarBase64 = fresh.parentAvatarBase64
            )
        }
        _localState.value = fresh.copy(
            savedParentAccounts = preferences.getSavedParentAccounts()
        )
        parentIdFlow.value = fresh.parentId
        if (fresh.authStage == ParentAuthStage.PIN_GATE && fresh.pinLockoutRemainingSeconds > 0) {
            startPinLockoutTicker(fresh.parentId)
        } else {
            pinLockoutTickerJob?.cancel()
        }
    }

    fun switchRoleWithoutSignOut() = switchUseMode(AppRole.UNASSIGNED)

    fun switchToPersonalUse() = switchUseMode(AppRole.PERSONAL)

    private fun switchUseMode(role: AppRole) {
        authJob?.cancel()
        pinVerifyJob?.cancel()
        pinUnlockJob?.cancel()
        pinLockoutTickerJob?.cancel()
        parentIdFlow.value = ""
        _localState.value = initialState()
        preferences.setRole(role)
    }

    override fun onCleared() {
        super.onCleared()
        pinLockoutTickerJob?.cancel()
    }

    private fun showBanner(message: String) {
        _localState.update { it.copy(statusBanner = message) }
    }

    class Factory(
        private val preferences: AppPreferences,
        private val firebaseRepository: FirebaseRepository,
        private val presenceManager: FirebasePresenceManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ParentViewModel(preferences, firebaseRepository, presenceManager) as T
        }
    }
}

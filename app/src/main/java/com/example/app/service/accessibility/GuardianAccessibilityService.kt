package com.example.app.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.provider.Browser
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import com.example.app.GuardianApplication
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ChildTelemetryGate
import com.example.app.domain.model.ContentVerdict
import com.example.app.domain.model.DailyAppTimeLimit
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.domain.model.SocialApp
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.domain.model.StudyAudioStealOutcome
import com.example.app.domain.model.StudyContentClassifier
import com.example.app.domain.model.StudySessionOutcome
import com.example.app.domain.model.YouTubeStudySessionState
import com.example.app.service.admin.DeviceAdminHelper
import com.example.app.service.monitor.ShieldNotificationHiderService
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class GuardianAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val reelsDetector = ReelsDetector()
    private val reelsCountMutex = Mutex()
    private val studyEvalMutex = Mutex()

    @Volatile
    private var seenSessionResetSeq: Long = sessionResetSeq.get()

    private val foregroundPackage = MutableStateFlow("")
    private var currentForegroundPackage: String
        get() = foregroundPackage.value
        set(value) {
            if (foregroundPackage.value != value) {
                val next = value.ifBlank { packageName }
                reelsDetector.clearContextIfPackageChanged(next)
                val isStudyOverlayActive = container.policyEnforcementCoordinator.overlayLockManager.currentMode() ==
                    com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                if (value.isNotBlank() &&
                    SocialAppCatalog.canonicalPackageFor(next) != ChildDevicePolicy.YOUTUBE_PACKAGE
                ) {
                    val ytStillActiveInMiniScreen = isYouTubeWindowVisible() ||
                        (readYouTubeMediaSessionInfo()?.isPlaying == true)
                    if (!ytStillActiveInMiniScreen) {
                        clearTransientStudyPauseState()
                    }
                } else if (value.isBlank() && !isStudyOverlayActive) {
                    clearTransientStudyPauseState()
                }
                foregroundPackage.value = value
            }
        }

    @Volatile
    private var lastStudyCheckElapsedMs: Long = 0L

    @Volatile
    private var pendingYouTubeStudyRescanRunnable: Runnable? = null

    // The last scan of the YouTube screen that could actually identify the video.
    @Volatile
    private var lastStudyVerdictElapsedMs: Long = 0L

    @Volatile
    private var lastOwnPauseTapElapsedMs: Long = -10_000L

    private val studyPauseRetry = StudyPauseRetry()
    private val studyPauseWatch = Runnable { continueStudyPause() }
    private val feedReelTracker = FeedReelTracker()
    private var pendingFeedReelRunnable: Runnable? = null

    private val studySessionState: YouTubeStudySessionState
        get() = sharedStudySessionState

    private fun clearTransientStudyPauseState() {
        mainHandler.removeCallbacks(studyPauseWatch)
        pendingYouTubeStudyRescanRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingYouTubeStudyRescanRunnable = null
        studySessionState.clearTransientState()
        lastStudyCheckElapsedMs = 0L
        abandonPendingAudioFocus()
        val lockManager = container.policyEnforcementCoordinator.overlayLockManager
        if (lockManager.currentMode() == com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED) {
            lockManager.hideOverlay()
        }
    }

    @Volatile
    private var lastTamperActionElapsedMs: Long = 0L

    @Volatile
    private var lastTamperAlertElapsedMs: Long = 0L

    // Main thread only.
    private var lastStoreSoftBlockElapsedMs: Long = 0L
    private var storeSoftBlockStreak: Int = 0

    @Volatile
    private var lastParentAutoUnlinkElapsedMs: Long = 0L

    @Volatile
    private var lastChildRemovalUnlinkElapsedMs: Long = 0L

    @Volatile
    private var pendingTamperRescanRunnable: Runnable? = null

    @Volatile
    private var pendingReelsRescanRunnable: Runnable? = null

    private var timeLimitWatchJob: Job? = null
    private var reelsPolicyWatchJob: Job? = null
    private var foregroundWatchJob: Job? = null
    private var youtubeStudyPlaybackWatchJob: Job? = null
    private var personalUsageCounterJob: Job? = null
    private var personalUsageCounter: PersonalUsageCounter? = null

    private fun isReelsTrackingPackage(pkg: String): Boolean =
        SocialAppCatalog.isShortFormCapablePackage(pkg) &&
            !BrowserGuardDetector.isBrowserOrSearchPackage(pkg) &&
            !container.usageStatsCollector.isInstalledGame(pkg)

    @Volatile
    private var lastShieldGuardContextElapsedMs: Long = 0L

    @Volatile
    private var lastBrowserScanElapsedMs: Long = 0L

    @Volatile
    private var lastSettingsScanElapsedMs: Long = 0L

    @Volatile
    private var lastReelsScanElapsedMs: Long = 0L

    @Volatile
    private var lastForegroundBlockCheckElapsedMs: Long = 0L

    @Volatile
    private var cachedImePackages: Set<String> = emptySet()

    @Volatile
    private var lastImeRefreshElapsedMs: Long = 0L

    @Volatile
    private var lastReelsLimitAlertDate: String = ""

    @Volatile
    private var lastPowerMenuScanElapsedMs: Long = 0L

    @Volatile
    private var lastPowerMenuActionElapsedMs: Long = 0L

    @Volatile
    private var lastBootGuardCheckElapsedMs: Long = 0L

    @Volatile
    private var lastReelRemoteSyncElapsedMs: Long = 0L

    @Volatile
    private var trailingReelSyncJob: Job? = null

    private var pendingIdlePresenceJob: Job? = null

    @Volatile
    private var lastLivePresencePackage: String = ""

    @Volatile
    private var lastLivePresenceName: String = ""

    @Volatile
    private var lastEvictionElapsedMs: Long = 0L

    @Volatile
    private var lastEvictedPkg: String = ""

    @Volatile
    private var lastPipDismissElapsedMs: Long = 0L

    @Volatile
    private var lastReelsLimitCheckElapsedMs: Long = 0L

    @Volatile
    private var lastBrowserBackElapsedMs: Long = 0L

    @Volatile
    private var lastBrowserBackPkg: String = ""

    @Volatile
    private var browserDismissSettleUntilElapsedMs: Long = 0L

    @Volatile
    private var lastDismissedBrowserTarget: String = ""

    @Volatile
    private var lastSafeRedirectElapsedMs: Long = 0L

    @Volatile
    private var lastSafeRedirectPkg: String = ""

    private val reelsAlertLock = Any()

    private val lastBrowserAlertAt = ConcurrentHashMap<String, Long>()

    private val container by lazy { (application as GuardianApplication).container }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        serviceInfo = serviceInfo?.apply {
            flags = flags or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        }
        startAppTimeLimitWatch()
        startReelsPolicyWatch()
        startForegroundEnforcementWatch()
        startYouTubeStudyPlaybackWatch()
        if (personalUsageCounterJob?.isActive != true) {
            val counter = PersonalUsageCounter(this, container)
            personalUsageCounter = counter
            personalUsageCounterJob = serviceScope.launch {
                counter.observe(foregroundPackage, ::isReelsTrackingPackage)
            }
        }
        val prefs = container.preferences
        if (prefs.isLocalProtectionDevice() && prefs.isChildSetupComplete() && prefs.isProtectionEnabled()) {
            refreshForegroundPackageFromWindows()
        }
        com.example.app.service.monitor.GuardianForegroundService.clearAllAppNotifications(applicationContext)
        if (prefs.isLocalProtectionDevice()) {
            serviceScope.launch {
                val policy = container.policyDao.getPolicy()?.toDomain()
                val mode = policy?.effectiveHideAppMode() ?: prefs.getChildHideAppMode()
                prefs.setChildHideAppMode(mode)
                com.example.app.service.monitor.AppIconManager.syncLauncherVisibility(
                    context = applicationContext,
                    hideAppMode = mode,
                    hideAppIcon = policy?.hideAppIcon ?: (mode != com.example.app.domain.model.HideAppMode.VISIBLE),
                    role = prefs.getRole(),
                    isChildPaired = prefs.isChildPaired()
                )
                if (prefs.isChildSetupComplete()) {
                    runCatching { com.example.app.service.monitor.GuardianForegroundService.start(applicationContext) }
                    if (container.policyEnforcementCoordinator.isBootPinLockPending()) {
                        container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeededWithoutPolicy()
                    }
                }
            }
        }
    }

    private data class ActivePolicySnapshot(
        val policy: com.example.app.domain.model.ChildDevicePolicy,
        val role: AppRole,
        val usageDao: com.example.app.data.local.DailyUsageDao
    )

    private suspend fun loadActiveLocalPolicySnapshot(): ActivePolicySnapshot? {
        val prefs = container.preferences
        val role = prefs.getRole()
        val db = container.database
        if (!prefs.isLocalProtectionDevice() || !prefs.isChildSetupComplete() || !prefs.isProtectionEnabled()) {
            return null
        }
        val expectedParentId = if (role == AppRole.PERSONAL) "personal" else prefs.getChildParentId()
        val policy = db.policyDao().getPolicy()?.toDomain() ?: return null
        if (prefs.getRole() != role || policy.parentId != expectedParentId || !policy.isEffectiveProtectionOn()) {
            return null
        }
        return ActivePolicySnapshot(
            policy = policy,
            role = role,
            usageDao = db.dailyUsageDao()
        )
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun startReelsPolicyWatch() {
        reelsPolicyWatchJob?.cancel()
        reelsPolicyWatchJob = serviceScope.launch {
            val prefs = container.preferences
            val todayKeyFlow = flow {
                var current = AppPreferences.todayDateKey()
                emit(current)
                while (true) {
                    delay(30_000L)
                    val next = AppPreferences.todayDateKey()
                    if (next != current) {
                        current = next
                        emit(next)
                    }
                }
            }
            combine(prefs.roleFlow, prefs.childPairedFlow) { role, paired ->
                role to paired
            }.distinctUntilChanged().flatMapLatest { (role, paired) ->
                val db = container.database
                combine(
                    db.policyDao().observePolicy(),
                    todayKeyFlow.flatMapLatest { dateKey -> db.dailyUsageDao().observeByDate(dateKey) }
                ) { entity, usage ->
                    Triple(role, paired, entity?.toDomain() to usage)
                }
            }.collectLatest { (role, paired, policyAndUsage) ->
                val (policy, todayUsage) = policyAndUsage
                if (policy == null) return@collectLatest
                val expectedParentId = if (role == AppRole.PERSONAL) "personal" else prefs.getChildParentId()
                val localReady = when (role) {
                    AppRole.PERSONAL -> prefs.isChildSetupComplete() && prefs.isProtectionEnabled()
                    AppRole.CHILD -> paired && prefs.isChildSetupComplete() && prefs.isProtectionEnabled()
                    else -> false
                }
                if (!localReady || prefs.getRole() != role || policy.parentId != expectedParentId) {
                    return@collectLatest
                }
                if (!policy.isEffectiveProtectionOn() || prefs.isContentOverrideActive()) {
                    return@collectLatest
                }
                val totalCount = todayUsage?.dailyReelsCount ?: 0
                val perAppMap = todayUsage?.perAppReelsMap().orEmpty()
                val targetPkg = withContext(Dispatchers.Main) {
                    currentForegroundPackage.ifBlank {
                        refreshForegroundPackageFromWindows().orEmpty()
                    }
                }
                if (targetPkg.isBlank() || !isReelsTrackingPackage(targetPkg)) return@collectLatest
                if (!withContext(Dispatchers.Main) { isPackageInForegroundOrWindow(targetPkg) }) return@collectLatest
                val now = System.currentTimeMillis()
                if (!policy.isReelsLimitExceededForApp(targetPkg, totalCount, perAppMap, now)) return@collectLatest

                val nowElapsed = SystemClock.elapsedRealtime()
                if (confirmShortFormScreen(targetPkg, nowElapsed)) {
                    val (effectiveLimit, effectiveCount) = policy.resolvedReelsLimitAndCount(
                        targetPkg,
                        totalCount,
                        perAppMap,
                        now
                    )
                    enforceReelsLimitExceeded(policy.childDeviceId, effectiveLimit, effectiveCount, targetPkg)
                }
            }
        }
    }

    private suspend fun confirmShortFormScreen(targetPkg: String, nowElapsed: Long): Boolean {
        if (reelsDetector.isRecentlyInShortFormContext(targetPkg, nowElapsed)) return true
        return withContext(Dispatchers.Main) {
            if (!isPackageInForegroundOrWindow(targetPkg)) return@withContext false
            val root = runCatching { rootInActiveWindow }.getOrNull()
            try {
                val uiContext = extractReelsUiContext(targetPkg = targetPkg, root = root)
                reelsDetector.updateConfirmedContext(targetPkg, uiContext, nowElapsed)
            } finally {
                if (root != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    @Suppress("DEPRECATION")
                    runCatching { root.recycle() }
                }
            }
        }
    }

    private fun showAppBlockedOverlay(
        policy: com.example.app.domain.model.ChildDevicePolicy,
        pkg: String,
        canonicalPkg: String,
        appName: String,
        studyModeActive: Boolean
    ) {
        val lockMgr = container.policyEnforcementCoordinator.overlayLockManager
        mainHandler.post {
            if (!isPackageInForegroundOrWindow(pkg)) return@post
            val alreadyShowingThisBlock = lockMgr.isShowing() &&
                lockMgr.currentMode() == com.example.app.service.monitor.LockOverlayMode.APP_BLOCKED &&
                lockMgr.currentTargetKey() == canonicalPkg
            if (alreadyShowingThisBlock) {
                // Reopened from Recents while the popup was up: the app must not stay behind it.
                stopMediaAndExitToHome(targetPackage = pkg, sendBackFirst = false)
                return@post
            }
            stopMediaAndExitToHome(targetPackage = pkg, sendBackFirst = true)
            lockMgr.showAppBlocked(
                appName = appName,
                targetPackage = canonicalPkg,
                studyModeActive = studyModeActive,
                onReturnHome = { stopMediaAndExitToHome(targetPackage = pkg, sendBackFirst = false) },
                onRequestBonusReels = { customAmount, customReason ->
                    container.policyEnforcementCoordinator.requestCustomExtension(
                        childDeviceId = policy.childDeviceId,
                        requestType = com.example.app.domain.model.BonusRequestType.APP_ACCESS_MINUTES,
                        requestedReels = 0,
                        requestedMinutes = customAmount,
                        reason = customReason.ifBlank { "Requested +$customAmount min access to $appName" },
                        targetPackage = pkg
                    )
                },
                onParentOverride = {
                    container.policyEnforcementCoordinator.grantShortOverrideBypass()
                }
            )
        }
    }

    private fun startForegroundEnforcementWatch() {
        foregroundWatchJob?.cancel()
        foregroundWatchJob = serviceScope.launch {
            val prefs = container.preferences
            val power = getSystemService(PowerManager::class.java)
            val keyguard = getSystemService(KeyguardManager::class.java)
            while (true) {
                delay(1_500L)
                if (power?.isInteractive == false || keyguard?.isKeyguardLocked == true) continue
                val lockMgr = container.policyEnforcementCoordinator.overlayLockManager
                if (lockMgr.isMandatoryLockActive() || prefs.isContentOverrideActive()) continue
                val snapshot = loadActiveLocalPolicySnapshot() ?: continue
                val fgPkg = withContext(Dispatchers.Main) {
                    currentForegroundPackage.ifBlank { refreshForegroundPackageFromWindows().orEmpty() }
                }
                if (fgPkg.isBlank() ||
                    fgPkg == packageName ||
                    AntiTamperDetector.isLauncherPackage(fgPkg) ||
                    AntiTamperDetector.isTamperSurfacePackage(fgPkg)
                ) {
                    continue
                }
                val policy = snapshot.policy
                val now = System.currentTimeMillis()
                val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
                if (policy.isAnyDeviceLockActive(now, scheduleState.isBedtimeLocked)) {
                    container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeeded(policy)
                    continue
                }
                val blockedSet = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, now)
                val canonicalPkg = SocialAppCatalog.canonicalPackageFor(fgPkg)
                if (fgPkg in blockedSet || canonicalPkg in blockedSet) {
                    val appName = container.usageStatsCollector.resolveAppLabel(fgPkg)
                    showAppBlockedOverlay(
                        policy = policy,
                        pkg = fgPkg,
                        canonicalPkg = canonicalPkg,
                        appName = appName,
                        studyModeActive = policy.studyModeEnabled || scheduleState.isStudyModeActive
                    )
                    continue
                }
                if (enforceExceededTimeLimitIfNeeded(policy, fgPkg, now)) continue
                if (isReelsTrackingPackage(fgPkg)) {
                    val today = snapshot.usageDao.getByDate(AppPreferences.todayDateKey(now))
                    val totalCount = today?.dailyReelsCount ?: 0
                    val perAppMap = today?.perAppReelsMap().orEmpty()
                    if (policy.isReelsLimitExceededForApp(fgPkg, totalCount, perAppMap, now) &&
                        confirmShortFormScreen(fgPkg, SystemClock.elapsedRealtime())
                    ) {
                        val (effectiveLimit, effectiveCount) = policy.resolvedReelsLimitAndCount(
                            fgPkg,
                            totalCount,
                            perAppMap,
                            now
                        )
                        enforceReelsLimitExceeded(policy.childDeviceId, effectiveLimit, effectiveCount, fgPkg)
                    }
                }
            }
        }
    }

    private data class AppTimeWatch(
        val childDeviceId: String,
        val packageName: String,
        val limit: DailyAppTimeLimit
    )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun startAppTimeLimitWatch() {
        timeLimitWatchJob?.cancel()
        timeLimitWatchJob = serviceScope.launch {
            val prefs = container.preferences
            val power = getSystemService(PowerManager::class.java)
            val keyguard = getSystemService(KeyguardManager::class.java)
            combine(prefs.roleFlow.flatMapLatest { container.policyDao.observePolicy() }, foregroundPackage, prefs.childPairedFlow, prefs.roleFlow) {
                entity, pkg, paired, role ->
                val policy = entity?.takeIf { ((role == AppRole.PERSONAL && it.parentId == "personal") || (paired && role == AppRole.CHILD && it.parentId != "personal")) && it.protectionEnabled }?.toDomain()
                val limit = policy?.dailyAppTimeLimit(pkg)
                if (policy != null && limit != null) {
                    AppTimeWatch(policy.childDeviceId, pkg, limit)
                } else null
            }.distinctUntilChanged().collectLatest { watch ->
                if (watch == null) return@collectLatest
                val canonical = SocialAppCatalog.canonicalPackageFor(watch.packageName)
                val collector = container.usageStatsCollector
                while (true) {
                    val now = System.currentTimeMillis()
                    var waitMs = 8_000L
                    if (power?.isInteractive != false && keyguard?.isKeyguardLocked != true &&
                        prefs.isChildSetupComplete() && prefs.isProtectionEnabled() &&
                        watch.limit.appliesAt(now) && !prefs.isContentOverrideActive() && collector.hasUsageAccessPermission()
                    ) {
                        val used = collector.collectTodayScreenTime(now).packageUsageMs[canonical] ?: 0L
                        val remaining = watch.limit.remainingMs(used)
                        if (remaining <= 0L) {
                            showAppTimeLimit(watch, canonical, AppPreferences.todayDateKey(now))
                            waitMs = 1_500L
                        } else {
                            waitMs = remaining.coerceIn(1_000L, waitMs)
                        }
                    }
                    delay(waitMs)
                }
            }
        }
    }

    private suspend fun showAppTimeLimit(watch: AppTimeWatch, canonical: String, dateKey: String) {
        val appName = container.usageStatsCollector.resolveAppLabel(watch.packageName)
        val coordinator = container.policyEnforcementCoordinator
        withContext(Dispatchers.Main) {
            val lockManager = coordinator.overlayLockManager
            if (lockManager.isMandatoryLockActive()) return@withContext
            val fgCanonical = foregroundPackage.value.takeIf { it.isNotBlank() }
                ?.let(SocialAppCatalog::canonicalPackageFor)
                .orEmpty()
            if (fgCanonical != canonical && !isPackageInForegroundOrWindow(watch.packageName)) {
                return@withContext
            }
            val expectedKey = "$canonical:${watch.limit.minutes}:$dateKey"
            val alreadyShowingThisTimeLock = lockManager.isOverlayAttached() &&
                lockManager.currentMode() == com.example.app.service.monitor.LockOverlayMode.APP_TIME_LIMIT_REACHED &&
                lockManager.currentTargetKey() == expectedKey
            if (!alreadyShowingThisTimeLock) {
                stopMediaAndExitToHome(targetPackage = canonical, sendBackFirst = true)
            }
            lockManager.showAppTimeLimitReached(
                appName = appName,
                packageName = canonical,
                limitMinutes = watch.limit.minutes,
                dateKey = dateKey,
                onReturnHome = { stopMediaAndExitToHome(targetPackage = watch.packageName, sendBackFirst = false) },
                onRequestExtension = { minutes, reason ->
                    coordinator.requestCustomExtension(
                        childDeviceId = watch.childDeviceId,
                        requestType = com.example.app.domain.model.BonusRequestType.APP_ACCESS_MINUTES,
                        requestedReels = 0,
                        requestedMinutes = minutes,
                        reason = reason.ifBlank { "Requested +$minutes min access to $appName" },
                        targetPackage = canonical
                    )
                },
                onParentOverride = coordinator::grantShortOverrideBypass
            )
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val latestResetSeq = sessionResetSeq.get()
        if (seenSessionResetSeq != latestResetSeq) {
            seenSessionResetSeq = latestResetSeq
            reelsDetector.resetForTest()
            feedReelTracker.reset()
            studySessionState.resetAll()
            clearTransientStudyPauseState()
            currentForegroundPackage = ""
        }
        val prefs = container.preferences
        val isChildMonitoringRole = prefs.isLocalProtectionDevice() &&
            prefs.isChildSetupComplete()
        val isTamperProtected = prefs.isTamperGuardSetupActive()
        if (!isChildMonitoringRole && !isTamperProtected) return

        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED &&
            isChildMonitoringRole &&
            prefs.isProtectionEnabled() &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.P ||
                event.windowChanges and AccessibilityEvent.WINDOWS_CHANGE_FOCUSED != 0) &&
            !container.policyEnforcementCoordinator.overlayLockManager.isShowing()
        ) {
            val focusedPkg = refreshForegroundPackageFromWindows()
            if (focusedPkg != null && !prefs.isContentOverrideActive() && isReelsTrackingPackage(focusedPkg)) {
                scheduleDelayedReelsRescan(focusedPkg, 180L)
            }
        }
        val fallbackRoot = if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED &&
            event.packageName.isNullOrBlank()
        ) {
            rootInActiveWindow
        } else {
            null
        }
        val eventPkg = event.packageName?.toString()?.takeIf { it.isNotBlank() }
            ?: fallbackRoot?.packageName?.toString()?.takeIf { it.isNotBlank() }
        if (fallbackRoot != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            runCatching { fallbackRoot.recycle() }
        }
        if (eventPkg == null) return
        val nowElapsed = SystemClock.elapsedRealtime()
        val mandatoryLocked = container.policyEnforcementCoordinator.overlayLockManager.isMandatoryLockActive()

        if (!mandatoryLocked && isTamperProtected && !prefs.isTamperBypassActive() &&
            AntiTamperDetector.isPowerMenuPackage(eventPkg) &&
            (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED)
        ) {
            val candidateRoot = rootInActiveWindow
            val isPowerMenuRoot = candidateRoot != null &&
                AntiTamperDetector.isPowerMenuPackage(candidateRoot.packageName?.toString())
            val confirmationText = extractEventTexts(event) + if (isPowerMenuRoot) {
                extractWindowHierarchyUiContext(
                    candidateRoot,
                    isTamperSurface = true,
                    includeAllWindows = false
                ).textsAndDescriptions
            } else {
                if (candidateRoot != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    @Suppress("DEPRECATION")
                    runCatching { candidateRoot.recycle() }
                }
                emptyList()
            }
            if (AntiTamperDetector.isSystemUninstallConfirmation(eventPkg, confirmationText)) {
                triggerAntiTamperPrompt(eventPkg, "app uninstall", nowElapsed)
                return
            }
        }

        if (!isChildMonitoringRole) {
            handleParentTamperOnlyEvent(event, eventPkg, nowElapsed)
            return
        }

        val protectionPaused = !prefs.isProtectionEnabled()

        if (protectionPaused) {
            pendingIdlePresenceJob?.cancel()
            pendingIdlePresenceJob = null
            trailingReelSyncJob?.cancel()
            trailingReelSyncJob = null
            pendingReelsRescanRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingReelsRescanRunnable = null
            currentForegroundPackage = ""
            lastLivePresencePackage = ""
            lastLivePresenceName = ""
            clearLiveForeground(resetToIdle = false)
            val currentOverlayMode = container.policyEnforcementCoordinator.overlayLockManager.currentMode()
            if (currentOverlayMode != null &&
                currentOverlayMode != com.example.app.service.monitor.LockOverlayMode.TAMPER_PIN_PROMPT
            ) {
                container.policyEnforcementCoordinator.overlayLockManager.hideOverlay()
            }
        }

        if (!protectionPaused && prefs.isChildSetupComplete() && prefs.isPendingBootPinVerification()) {
            if (nowElapsed - lastBootGuardCheckElapsedMs >= 400L) {
                lastBootGuardCheckElapsedMs = nowElapsed
                container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeededWithoutPolicy()
            }
        }

        if (AntiTamperDetector.isPowerMenuPackage(eventPkg)) {
            if (!protectionPaused) {
                if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED &&
                    eventPkg == "com.android.systemui"
                ) {
                    handlePipControlInteractionAsync(nowElapsed)
                }
                handlePowerMenuGuardEvent(event, eventPkg, nowElapsed)
            }
            return
        }

        val currentOverlayMode = container.policyEnforcementCoordinator.overlayLockManager.currentMode()
        if (container.policyEnforcementCoordinator.overlayLockManager.isMandatoryLockActive()) {
            return
        }
        if (currentOverlayMode == com.example.app.service.monitor.LockOverlayMode.TAMPER_PIN_PROMPT) {
            val activeTamperSurface = !prefs.isTamperBypassActive() &&
                AntiTamperDetector.isTamperSurfacePackage(eventPkg) &&
                !AntiTamperDetector.isLauncherPackage(eventPkg)
            if (!activeTamperSurface) return
        }

        if (event.isPassword) return

        if (eventPkg == packageName) {
            // Only window changes matter below. Looking up windows for every content event of our own
            // screens would run on the UI thread and make the app stutter while scrolling.
            if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
            if (com.example.app.service.monitor.FingerprintGateActivity.isActive) return
            val eventCls = event.className?.toString().orEmpty()
            val windowType = runCatching {
                windows?.firstOrNull { it.id == event.windowId }?.type
            }.getOrNull()
            val isOwnActivityWindow = windowType == AccessibilityWindowInfo.TYPE_APPLICATION ||
                (windowType == null && (eventCls.contains("Activity") || eventCls.contains("Alias")))
            val recentlyDismissedStudy = studySessionState.lastDismissedElapsedMs > 0L &&
                (nowElapsed - studySessionState.lastDismissedElapsedMs) < 1_500L
            // Ignore our own overlay window events (including right after "Close & Scroll") so we
            // don't clear currentForegroundPackage and wipe dismissedVideoKey in a re-pop loop.
            if (!isOwnActivityWindow && (
                    currentOverlayMode == com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED ||
                        recentlyDismissedStudy ||
                        eventCls.startsWith("android.widget.") ||
                        eventCls.contains("OverlayLockManager")
                    )
            ) {
                return
            }
            if (isOwnActivityWindow) {
                if (prefs.isPersonalUse() && prefs.personalUsageCounterEnabled.value) {
                    // A non-focusable counter can report a window change while another app is still active.
                    val focused = windows?.firstOrNull { it.id == event.windowId }?.isFocused
                        ?: (rootInActiveWindow?.packageName?.toString() == packageName)
                    if (!focused) return
                }
                if (currentOverlayMode == com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED) {
                    clearTransientStudyPauseState()
                } else if (currentOverlayMode != null &&
                    !currentOverlayMode.isMandatoryLock() &&
                    currentOverlayMode != com.example.app.service.monitor.LockOverlayMode.TAMPER_PIN_PROMPT
                ) {
                    container.policyEnforcementCoordinator.overlayLockManager.hideOverlay()
                }
                currentForegroundPackage = ""
                lastShieldGuardContextElapsedMs = 0L
                if (!protectionPaused) {
                    updateSharedLiveForeground("", "Protected Idle", nowElapsed)
                    scheduleIdlePresencePush("Protected Idle")
                }
            }
            return
        }
        if (isSystemOverlayOrInputPackage(eventPkg)) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val isLauncher = AntiTamperDetector.isLauncherPackage(eventPkg)
                val isTamperSurface = AntiTamperDetector.isTamperSurfacePackage(eventPkg)
                if (isTamperSurface) {
                    lastSettingsScanElapsedMs = 0L
                }
                if (protectionPaused) {
                    if (isTamperSurface) {
                        val uiContext = extractCombinedUiContext(
                            event = event,
                            includeAllWindows = !isLauncher,
                            isTamperSurface = true,
                            targetTamperPackage = eventPkg
                        )
                        trackShieldGuardSettingsContext(eventPkg, uiContext, nowElapsed)
                        checkAntiTamper(eventPkg, uiContext, nowElapsed)
                        scheduleDelayedTamperRescan(eventPkg)
                    } else {
                        lastShieldGuardContextElapsedMs = 0L
                    }
                    return
                }
                val isTransientResolver = eventPkg == "com.android.intentresolver" ||
                    eventPkg == "com.google.android.intentresolver" ||
                    eventPkg == "com.samsung.android.app.cocktailbarservice" ||
                    eventPkg == "com.samsung.android.app.aodservice"
                if (!isTransientResolver) {
                    currentForegroundPackage = eventPkg
                    publishForegroundAppToPresence(eventPkg, protectionPaused, nowElapsed)
                    if (!isTamperSurface && !isLauncher) {
                        lastShieldGuardContextElapsedMs = 0L
                    }
                    // Auto-dismiss stale non-mandatory app/browser overlays when the user switches
                    // into a different app; if that new app is also blocked, the check below re-locks it.
                    if (!isLauncher && !isTamperSurface) {
                        val lockMgr = container.policyEnforcementCoordinator.overlayLockManager
                        val activeMode = lockMgr.currentMode()
                        val canonicalEventPkg = SocialAppCatalog.canonicalPackageFor(eventPkg)
                        val lockedTargetPackage = lockMgr.currentTargetKey().substringBefore(':')
                        val shouldDismissStaleOverlay = when (activeMode) {
                            com.example.app.service.monitor.LockOverlayMode.APP_BLOCKED,
                            com.example.app.service.monitor.LockOverlayMode.APP_TIME_LIMIT_REACHED ->
                                lockedTargetPackage.isNotBlank() && lockedTargetPackage != canonicalEventPkg
                            com.example.app.service.monitor.LockOverlayMode.BROWSER_BLOCKED ->
                                !BrowserGuardDetector.isBrowserOrSearchPackage(eventPkg)
                            com.example.app.service.monitor.LockOverlayMode.REELS_LIMIT_REACHED ->
                                !isReelsTrackingPackage(eventPkg) ||
                                    (lockedTargetPackage.contains('.') && lockedTargetPackage != canonicalEventPkg)
                            else -> false
                        }
                        if (shouldDismissStaleOverlay) {
                            lockMgr.hideOverlay()
                        }
                    }
                }
                val isBrowser = BrowserGuardDetector.isBrowserOrSearchPackage(eventPkg)
                val isReelsPkg = isReelsTrackingPackage(eventPkg)
                if (isReelsPkg) {
                    lastReelsScanElapsedMs = 0L
                }
                val reelsUiContext = if (isReelsPkg) {
                    extractReelsUiContextForEvent(eventPkg, event)
                } else {
                    null
                }
                val uiContext = if (reelsUiContext != null && !isTamperSurface && !isBrowser) {
                    reelsUiContext
                } else {
                    extractCombinedUiContext(
                        event = event,
                        includeAllWindows = !(isTamperSurface && isLauncher),
                        isBrowserContext = isBrowser,
                        isTamperSurface = isTamperSurface,
                        targetTamperPackage = if (isTamperSurface) eventPkg else ""
                    )
                }
                trackShieldGuardSettingsContext(eventPkg, uiContext, nowElapsed)
                handleWindowOrContentCheck(eventPkg, uiContext, nowElapsed, reelsUiContext ?: uiContext)
                if (isTamperSurface && !isLauncher) {
                    scheduleDelayedTamperRescan(eventPkg)
                } else if (isReelsPkg && !prefs.isContentOverrideActive()) {
                    scheduleDelayedReelsRescan(eventPkg, 280L)
                    if (SocialAppCatalog.canonicalPackageFor(eventPkg) == ChildDevicePolicy.YOUTUBE_PACKAGE) {
                        scheduleDelayedYouTubeStudyRescan(eventPkg, 320L, replaceExisting = false)
                    }
                }
            }

            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                val activePkg = currentForegroundPackage.ifBlank { eventPkg }
                val checkPkg = if (AntiTamperDetector.isLauncherPackage(eventPkg)) eventPkg else activePkg
                if (AntiTamperDetector.isLauncherPackage(checkPkg)) {
                    val stealthActive = prefs.getChildHideAppMode() != com.example.app.domain.model.HideAppMode.VISIBLE
                    val longPressedTexts = extractClickedNodeTexts(event)
                    if (AntiTamperDetector.isLauncherProtectedIconLongPress(
                            packageName = checkPkg,
                            clickedTexts = longPressedTexts,
                            isSetupComplete = prefs.isTamperGuardSetupActive(),
                            isTamperBypassActive = prefs.isTamperBypassActive(),
                            includeStealthAlias = stealthActive
                        )
                    ) {
                        lastShieldGuardContextElapsedMs = nowElapsed
                    } else if (longPressedTexts.isNotEmpty()) {
                        lastShieldGuardContextElapsedMs = 0L
                    }
                }
            }

            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                val activePkg = currentForegroundPackage.ifBlank { eventPkg }
                if (AntiTamperDetector.isTamperSurfacePackage(eventPkg) ||
                    AntiTamperDetector.isTamperSurfacePackage(activePkg)
                ) {
                    if (nowElapsed - lastSettingsScanElapsedMs < SETTINGS_SCAN_THROTTLE_MS) return
                    lastSettingsScanElapsedMs = nowElapsed
                    val checkPkg = if (AntiTamperDetector.isTamperSurfacePackage(eventPkg)) eventPkg else activePkg
                    val isLauncher = AntiTamperDetector.isLauncherPackage(checkPkg)
                    val uiContext = extractCombinedUiContext(
                        event = event,
                        includeAllWindows = !isLauncher,
                        isTamperSurface = true,
                        targetTamperPackage = checkPkg
                    )
                    trackShieldGuardSettingsContext(checkPkg, uiContext, nowElapsed)
                    checkAntiTamper(checkPkg, uiContext, nowElapsed)
                }
            }

            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val activePkg = currentForegroundPackage.ifBlank { eventPkg }
                val needsImmediateTamperCheck =
                    AntiTamperDetector.isSettingsOrInstallerPackage(activePkg) ||
                        AntiTamperDetector.isSettingsOrInstallerPackage(eventPkg) ||
                        AntiTamperDetector.isPlayStorePackage(activePkg) ||
                        AntiTamperDetector.isPlayStorePackage(eventPkg)
                if (needsImmediateTamperCheck ||
                    AntiTamperDetector.isLauncherPackage(eventPkg)
                ) {
                    val stealthActive = prefs.getChildHideAppMode() != com.example.app.domain.model.HideAppMode.VISIBLE
                    val clickedTexts = extractClickedNodeTexts(event)
                    val removalCheckPkg = when {
                        AntiTamperDetector.isSettingsOrInstallerPackage(eventPkg) -> eventPkg
                        AntiTamperDetector.isPlayStorePackage(eventPkg) -> eventPkg
                        AntiTamperDetector.isLauncherPackage(eventPkg) -> eventPkg
                        else -> activePkg
                    }
                    val uiContext = extractCombinedUiContext(
                        event = event,
                        includeAllWindows = !AntiTamperDetector.isLauncherPackage(removalCheckPkg),
                        isTamperSurface = true,
                        targetTamperPackage = removalCheckPkg
                    )
                    trackShieldGuardSettingsContext(removalCheckPkg, uiContext, nowElapsed)
                    val allowChildRemovalTrigger = prefs.isTamperBypassActive() ||
                        !prefs.isTamperGuardSetupActive()
                    if (allowChildRemovalTrigger) {
                        if (AntiTamperDetector.isPostPinRemovalConfirmation(
                                packageName = removalCheckPkg,
                                clickedTexts = clickedTexts,
                                screenTexts = uiContext.textsAndDescriptions,
                                isTamperBypassActive = true,
                                lastShieldGuardContextElapsedMs = lastShieldGuardContextElapsedMs,
                                nowElapsedMs = nowElapsed,
                                includeStealthAlias = stealthActive
                            )
                        ) {
                            triggerChildRemovalUnlink(prefs, nowElapsed)
                            return
                        }
                    }
                    if (needsImmediateTamperCheck) {
                        val checkPkg = if (
                            AntiTamperDetector.isSettingsOrInstallerPackage(eventPkg) ||
                            AntiTamperDetector.isPlayStorePackage(eventPkg)
                        ) {
                            eventPkg
                        } else {
                            activePkg
                        }
                        checkAntiTamper(checkPkg, uiContext, nowElapsed)
                    } else if (
                        AntiTamperDetector.isLauncherTamperActionClick(
                            packageName = eventPkg,
                            clickedTexts = clickedTexts,
                            isSetupComplete = prefs.isTamperGuardSetupActive(),
                            isTamperBypassActive = prefs.isTamperBypassActive(),
                            lastShieldGuardContextElapsedMs = lastShieldGuardContextElapsedMs,
                            nowElapsedMs = nowElapsed,
                            includeStealthAlias = stealthActive
                        )
                    ) {
                        triggerAntiTamperPrompt(
                            pkg = eventPkg,
                            actionLabel = "app uninstall",
                            nowElapsed = nowElapsed
                        )
                    } else {
                        checkAntiTamper(eventPkg, uiContext, nowElapsed)
                    }
                } else if (!protectionPaused && BrowserGuardDetector.isBrowserOrSearchPackage(activePkg)) {
                    if (nowElapsed - lastBrowserScanElapsedMs >= BROWSER_SCAN_THROTTLE_MS) {
                        lastBrowserScanElapsedMs = nowElapsed
                        val uiContext = extractCombinedUiContext(event, includeAllWindows = true, isBrowserContext = true)
                        checkBrowserGuardAsync(activePkg, uiContext)
                    }
                } else if (!protectionPaused) {
                    if (SocialAppCatalog.isShortFormCapablePackage(eventPkg)) {
                        // Catch taps on PiP mini-window Next/Pause/Play controls for blocked or limit-exceeded apps
                        handlePipControlInteractionAsync(nowElapsed, eventPkg)
                    }
                    val clickTargetPkg = when {
                        isReelsTrackingPackage(eventPkg) -> eventPkg
                        isReelsTrackingPackage(activePkg) -> activePkg
                        else -> ""
                    }
                    if (clickTargetPkg.isNotBlank() && !prefs.isContentOverrideActive()) {
                        scheduleDelayedReelsRescan(clickTargetPkg, 320L)
                    }
                    if (!prefs.isContentOverrideActive() &&
                        SocialAppCatalog.canonicalPackageFor(eventPkg) == ChildDevicePolicy.YOUTUBE_PACKAGE &&
                        container.policyEnforcementCoordinator.overlayLockManager.currentMode() !=
                        com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                    ) {
                        if (isLikelyYouTubePlayTap(event)) {
                            checkYouTubeStudyModeAsync(eventPkg, fromPlayOrTap = true)
                        } else {
                            scheduleDelayedYouTubeStudyRescan(eventPkg, 520L)
                        }
                    }
                }
            }

            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                if (protectionPaused) return
                val activePkg = currentForegroundPackage.ifBlank { eventPkg }
                if (BrowserGuardDetector.isBrowserOrSearchPackage(activePkg) ||
                    BrowserGuardDetector.isBrowserOrSearchPackage(eventPkg)
                ) {
                    if (nowElapsed - lastBrowserScanElapsedMs >= 60L) {
                        lastBrowserScanElapsedMs = nowElapsed
                        val targetPkg = if (BrowserGuardDetector.isBrowserOrSearchPackage(eventPkg)) eventPkg else activePkg
                        val uiContext = extractCombinedUiContext(event, includeAllWindows = true, isBrowserContext = true)
                        checkBrowserGuardAsync(targetPkg, uiContext, isActivelyTyping = true)
                    }
                } else if (AntiTamperDetector.isPlayStorePackage(activePkg) ||
                    AntiTamperDetector.isPlayStorePackage(eventPkg)
                ) {
                    if (nowElapsed - lastSettingsScanElapsedMs >= SETTINGS_SCAN_THROTTLE_MS) {
                        lastSettingsScanElapsedMs = nowElapsed
                        val targetPkg = if (AntiTamperDetector.isPlayStorePackage(eventPkg)) eventPkg else activePkg
                        val uiContext = extractCombinedUiContext(
                            event = event,
                            includeAllWindows = true,
                            isTamperSurface = true,
                            targetTamperPackage = targetPkg
                        )
                        checkAntiBypass(targetPkg, uiContext, nowElapsed)
                    }
                }
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                val activePkg = currentForegroundPackage.ifBlank { eventPkg }
                if (AntiTamperDetector.isSettingsOrInstallerPackage(activePkg) ||
                    AntiTamperDetector.isSettingsOrInstallerPackage(eventPkg) ||
                    AntiTamperDetector.isPlayStorePackage(activePkg) ||
                    AntiTamperDetector.isPlayStorePackage(eventPkg) ||
                    AntiTamperDetector.isLauncherPackage(eventPkg)
                ) {
                    if (nowElapsed - lastSettingsScanElapsedMs < SETTINGS_SCAN_THROTTLE_MS) {
                        return
                    }
                    lastSettingsScanElapsedMs = nowElapsed
                    val checkPkg = if (
                        AntiTamperDetector.isSettingsOrInstallerPackage(eventPkg) ||
                        AntiTamperDetector.isPlayStorePackage(eventPkg) ||
                        AntiTamperDetector.isLauncherPackage(eventPkg)
                    ) {
                        eventPkg
                    } else {
                        activePkg
                    }
                    val uiContext = extractCombinedUiContext(
                        event = event,
                        includeAllWindows = !AntiTamperDetector.isLauncherPackage(checkPkg),
                        isTamperSurface = true,
                        targetTamperPackage = checkPkg
                    )
                    trackShieldGuardSettingsContext(checkPkg, uiContext, nowElapsed)
                    checkAntiTamper(checkPkg, uiContext, nowElapsed)
                    return
                }

                if (protectionPaused) return

                // Periodically evict an already-open app (including Split-Screen windows)
                val blockTargetPkg = if (eventPkg != "android") eventPkg else activePkg
                if (nowElapsed - lastForegroundBlockCheckElapsedMs >= FOREGROUND_BLOCK_CHECK_MS) {
                    lastForegroundBlockCheckElapsedMs = nowElapsed
                    checkForegroundAppLockedOrBlockedAsync(blockTargetPkg)
                }

                val browserTargetPkg = if (BrowserGuardDetector.isBrowserOrSearchPackage(eventPkg)) eventPkg else activePkg
                val reelsTargetPkg = if (isReelsTrackingPackage(eventPkg)) eventPkg else activePkg
                if (BrowserGuardDetector.isBrowserOrSearchPackage(browserTargetPkg)) {
                    if (nowElapsed - lastBrowserScanElapsedMs >= BROWSER_SCAN_THROTTLE_MS) {
                        lastBrowserScanElapsedMs = nowElapsed
                        val uiContext = extractCombinedUiContext(event, includeAllWindows = true, isBrowserContext = true)
                        checkBrowserGuardAsync(browserTargetPkg, uiContext)
                    }
                } else if (isReelsTrackingPackage(reelsTargetPkg)) {
                    if ((currentForegroundPackage.isBlank() ||
                            SocialAppCatalog.canonicalPackageFor(currentForegroundPackage) != SocialAppCatalog.canonicalPackageFor(reelsTargetPkg)) &&
                        isFocusedApplicationWindow(reelsTargetPkg)
                    ) {
                        currentForegroundPackage = reelsTargetPkg
                    }
                    if (nowElapsed - lastReelsScanElapsedMs >= CONTENT_SCAN_THROTTLE_MS) {
                        lastReelsScanElapsedMs = nowElapsed
                        val feedNodes = ArrayList<FeedNode>()
                        val uiContext = extractReelsUiContextForEvent(reelsTargetPkg, event, feedNodes)
                        trackFeedReel(reelsTargetPkg, uiContext, feedNodes, nowElapsed)
                        val wasRecentlyShort = reelsDetector.isRecentlyInShortFormContext(reelsTargetPkg, nowElapsed)
                        if (reelsDetector.checkContentAdvanceAndShouldCount(
                                packageName = reelsTargetPkg,
                                uiContext = uiContext,
                                nowElapsedMs = nowElapsed
                            )
                        ) {
                            recordReelWatchedAndEnforce(reelsTargetPkg, nowElapsed)
                        } else {
                            val isNowShort = reelsDetector.isRecentlyInShortFormContext(reelsTargetPkg, nowElapsed)
                            if (isNowShort && (!wasRecentlyShort || nowElapsed - lastReelsLimitCheckElapsedMs >= 350L)) {
                                lastReelsLimitCheckElapsedMs = nowElapsed
                                checkReelsLimitReachedAsync(reelsTargetPkg)
                            }
                        }
                        if (!prefs.isContentOverrideActive() &&
                            SocialAppCatalog.canonicalPackageFor(reelsTargetPkg) == ChildDevicePolicy.YOUTUBE_PACKAGE &&
                            container.policyEnforcementCoordinator.overlayLockManager.currentMode() !=
                            com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                        ) {
                            if (nowElapsed - lastStudyCheckElapsedMs >= 550L) {
                                lastStudyCheckElapsedMs = nowElapsed
                                checkYouTubeStudyModeAsync(reelsTargetPkg, fromPlayOrTap = false)
                            } else {
                                scheduleDelayedYouTubeStudyRescan(reelsTargetPkg, 380L, replaceExisting = false)
                            }
                        }
                    } else if (!prefs.isContentOverrideActive() &&
                        !reelsDetector.isRecentlyInShortFormContext(reelsTargetPkg, nowElapsed)
                    ) {
                        scheduleDelayedReelsRescan(reelsTargetPkg, 240L)
                    }
                }
            }

            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                if (protectionPaused) return
                val activePkg = eventPkg
                if (!isReelsTrackingPackage(activePkg)) return
                if ((currentForegroundPackage.isBlank() ||
                        SocialAppCatalog.canonicalPackageFor(currentForegroundPackage) != SocialAppCatalog.canonicalPackageFor(activePkg)) &&
                    isFocusedApplicationWindow(activePkg)
                ) {
                    currentForegroundPackage = activePkg
                }
                val personalUse = prefs.isPersonalUse()
                val feedNodes = ArrayList<FeedNode>()
                val uiContext = extractReelsUiContextForEvent(activePkg, event, feedNodes)
                trackFeedReel(activePkg, uiContext, feedNodes, nowElapsed)
                val scrollDeltaX = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) event.scrollDeltaX else 0
                val scrollDeltaY = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) event.scrollDeltaY else 0
                val shouldCount = reelsDetector.shouldCountReelScroll(
                    packageName = activePkg,
                    uiContext = uiContext,
                    eventClassName = event.className?.toString(),
                    fromIndex = event.fromIndex,
                    toIndex = event.toIndex,
                    scrollX = event.scrollX,
                    scrollY = event.scrollY,
                    nowElapsedMs = nowElapsed,
                    scrollDeltaX = scrollDeltaX,
                    scrollDeltaY = scrollDeltaY,
                    requireVerticalMovement = personalUse
                )
                if (shouldCount) {
                    recordReelWatchedAndEnforce(activePkg, nowElapsed)
                } else if (reelsDetector.isRecentlyInShortFormContext(activePkg, nowElapsed) &&
                    nowElapsed - lastReelsLimitCheckElapsedMs >= 350L
                ) {
                    lastReelsLimitCheckElapsedMs = nowElapsed
                    checkReelsLimitReachedAsync(activePkg)
                }
                if (SocialAppCatalog.canonicalPackageFor(activePkg) == ChildDevicePolicy.YOUTUBE_PACKAGE &&
                    reelsDetector.isRecentlyInShortFormContext(activePkg, nowElapsed)
                ) {
                    scheduleDelayedYouTubeStudyRescan(activePkg, 320L)
                }
            }

            else -> Unit
        }
    }

    private fun refreshForegroundPackageFromWindows(): String? {
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        var focusedPkg: String? = null
        runCatching {
            windows?.forEach { win ->
                if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION || !win.isFocused) return@forEach
                if (isMiniFloatingPipWindow(win)) return@forEach
                val root = win.root ?: return@forEach
                val pkg = root.packageName?.toString()
                if (shouldRecycle) {
                    @Suppress("DEPRECATION")
                    runCatching { root.recycle() }
                }
                if (!pkg.isNullOrBlank() && focusedPkg == null) {
                    focusedPkg = pkg
                }
            }
        }
        val pkg = focusedPkg ?: return null
        if (isSystemOverlayOrInputPackage(pkg)) return null
        if (pkg == packageName) {
            currentForegroundPackage = ""
            return null
        }
        currentForegroundPackage = pkg
        return pkg
    }

    private fun isFocusedApplicationWindow(targetPkg: String): Boolean {
        if (targetPkg.isBlank()) return false
        val targetCanonical = SocialAppCatalog.canonicalPackageFor(targetPkg)
        fun matches(candidate: String): Boolean =
            candidate.isNotBlank() &&
                (candidate == targetPkg || SocialAppCatalog.canonicalPackageFor(candidate) == targetCanonical)

        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        var sawAnyFocusedAppWindow = false
        var focusedMatchesTarget = false
        runCatching {
            windows?.forEach { win ->
                if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION || !win.isFocused) return@forEach
                if (isMiniFloatingPipWindow(win)) return@forEach
                val root = win.root ?: return@forEach
                val winPkg = root.packageName?.toString().orEmpty()
                if (shouldRecycle) {
                    @Suppress("DEPRECATION")
                    runCatching { root.recycle() }
                }
                if (winPkg.isNotBlank()) {
                    sawAnyFocusedAppWindow = true
                    if (matches(winPkg)) {
                        focusedMatchesTarget = true
                    }
                }
            }
        }
        if (sawAnyFocusedAppWindow) return focusedMatchesTarget
        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
        val activePkg = activeRoot?.packageName?.toString().orEmpty()
        if (activeRoot != null && shouldRecycle) {
            @Suppress("DEPRECATION")
            runCatching { activeRoot.recycle() }
        }
        return matches(activePkg)
    }

    private fun scheduleDelayedReelsRescan(pkg: String, delayMs: Long, remainingPasses: Int = 2) {
        if (pkg.isBlank() || !isReelsTrackingPackage(pkg)) return
        pendingReelsRescanRunnable?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingReelsRescanRunnable = null
            val prefs = container.preferences
            val mandatoryLocked = container.policyEnforcementCoordinator.overlayLockManager.isMandatoryLockActive()
            val protectionPaused = !prefs.isProtectionEnabled() || prefs.isContentOverrideActive() || mandatoryLocked
            if (protectionPaused || !prefs.isLocalProtectionDevice() || !prefs.isChildSetupComplete()) {
                return@Runnable
            }
            if (!isPackageInForegroundOrWindow(pkg)) return@Runnable
            val root = runCatching { rootInActiveWindow }.getOrNull()
            val uiContext = try {
                extractReelsUiContext(targetPkg = pkg, root = root)
            } finally {
                if (root != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    @Suppress("DEPRECATION")
                    runCatching { root.recycle() }
                }
            }
            val nowElapsed = SystemClock.elapsedRealtime()
            val inShortForm = reelsDetector.updateConfirmedContext(
                packageName = pkg,
                uiContext = uiContext,
                nowElapsedMs = nowElapsed
            ) || reelsDetector.isRecentlyInShortFormContext(pkg, nowElapsed)
            if (inShortForm) {
                checkReelsLimitReachedAsync(pkg)
            } else if (remainingPasses > 1) {
                scheduleDelayedReelsRescan(pkg, 600L, remainingPasses - 1)
            }
        }
        pendingReelsRescanRunnable = task
        mainHandler.postDelayed(task, delayMs)
    }

    /** Counts a Reel that plays between normal posts in the Facebook or Instagram feed. */
    private fun trackFeedReel(pkg: String, uiContext: ScreenUiContext, nodes: List<FeedNode>, nowElapsed: Long) {
        val app = SocialAppCatalog.findByPackage(pkg) ?: return
        if (app != SocialApp.FACEBOOK && app != SocialApp.INSTAGRAM) return
        pendingFeedReelRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingFeedReelRunnable = null
        if (container.preferences.isContentOverrideActive() ||
            container.policyEnforcementCoordinator.overlayLockManager.isShowing()
        ) return
        val metrics = resources.displayMetrics
        // The full-screen player already counts its own pages.
        val reel = if (reelsDetector.isShortFormFeed(app, uiContext)) null
        else FeedReelFinder.find(nodes, metrics.widthPixels, metrics.heightPixels)
        when (feedReelTracker.observe(SocialAppCatalog.canonicalPackageFor(pkg), reel, nowElapsed)) {
            FeedReelTracker.Result.NONE -> Unit
            FeedReelTracker.Result.COUNT -> {
                reelsDetector.noteFeedReelCounted(nowElapsed)
                recordReelWatchedAndEnforce(pkg, nowElapsed)
            }
            // A feed that has stopped moving may send no further events, so look again ourselves.
            FeedReelTracker.Result.WAIT -> {
                val task = Runnable {
                    pendingFeedReelRunnable = null
                    val prefs = container.preferences
                    if (!prefs.isProtectionEnabled() || !isFocusedApplicationWindow(pkg)) return@Runnable
                    val root = runCatching { rootInActiveWindow }.getOrNull()
                    val latest = ArrayList<FeedNode>()
                    val latestContext = try {
                        extractReelsUiContext(targetPkg = pkg, root = root, feedNodes = latest)
                    } finally {
                        if (root != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            @Suppress("DEPRECATION")
                            runCatching { root.recycle() }
                        }
                    }
                    trackFeedReel(pkg, latestContext, latest, SystemClock.elapsedRealtime())
                }
                pendingFeedReelRunnable = task
                mainHandler.postDelayed(task, FeedReelTracker.DWELL_MS / 2)
            }
        }
    }

    private fun handleWindowOrContentCheck(
        pkg: String,
        uiContext: ScreenUiContext,
        nowElapsed: Long,
        reelsUiContext: ScreenUiContext = uiContext
    ) {
        val isSettingsOrPlay = AntiTamperDetector.isSettingsOrInstallerPackage(pkg) ||
            AntiTamperDetector.isPlayStorePackage(pkg)
        if (isSettingsOrPlay) {
            checkAntiTamper(pkg, uiContext, nowElapsed)
        }

        serviceScope.launch {
            val prefs = container.preferences
            val role = prefs.getRole()
            val db = container.database
            val policy = db.policyDao().getPolicy()?.toDomain() ?: return@launch
            if (prefs.getRole() != role) return@launch
            if (!policy.protectionEnabled) {
                val overlayMode = container.policyEnforcementCoordinator.overlayLockManager.currentMode()
                if (overlayMode != null &&
                    overlayMode != com.example.app.service.monitor.LockOverlayMode.TAMPER_PIN_PROMPT
                ) {
                    container.policyEnforcementCoordinator.overlayLockManager.hideOverlay()
                }
                return@launch
            }
            val expectedParentId = if (role == AppRole.PERSONAL) "personal" else prefs.getChildParentId()
            if (!prefs.isLocalProtectionDevice() ||
                !prefs.isChildSetupComplete() ||
                !prefs.isProtectionEnabled() ||
                policy.parentId != expectedParentId ||
                !policy.isEffectiveProtectionOn()
            ) {
                return@launch
            }
            val now = System.currentTimeMillis()
            val todayKey = AppPreferences.todayDateKey(now)
            val todayUsage = db.dailyUsageDao().getByDate(todayKey)
            val currentReels = todayUsage?.dailyReelsCount ?: 0
            val perAppCounts = todayUsage?.perAppReelsMap().orEmpty()

            val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
            if (policy.isAnyDeviceLockActive(now, scheduleState.isBedtimeLocked)) {
                container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeeded(policy)
                return@launch
            }

            val blockedSet = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, now)
            val canonicalPkg = SocialAppCatalog.canonicalPackageFor(pkg)
            if ((pkg in blockedSet || canonicalPkg in blockedSet) && !container.preferences.isContentOverrideActive()) {
                val appName = container.usageStatsCollector.resolveAppLabel(pkg)
                showAppBlockedOverlay(
                    policy = policy,
                    pkg = pkg,
                    canonicalPkg = canonicalPkg,
                    appName = appName,
                    studyModeActive = policy.studyModeEnabled || scheduleState.isStudyModeActive
                )
                return@launch
            }

            if (isSettingsOrPlay) return@launch

            if (policy.antiBypassGuardEnabled && !prefs.isTamperBypassActive()) {
                val appLabel = container.usageStatsCollector.resolveAppLabel(pkg)
                val bypass = AntiBypassDetector.evaluate(
                    packageName = pkg,
                    uiContext = uiContext,
                    antiBypassGuardEnabled = true,
                    isSetupComplete = prefs.isChildSetupComplete(),
                    isTamperBypassActive = false,
                    appLabel = appLabel
                )
                if (bypass.blocked) {
                    triggerAntiTamperPrompt(pkg, bypass.actionLabel, nowElapsed)
                    return@launch
                }
            }

            if (enforceExceededTimeLimitIfNeeded(policy, pkg, now)) return@launch

            if (BrowserGuardDetector.isBrowserOrSearchPackage(pkg) &&
                !container.preferences.isContentOverrideActive()
            ) {
                evaluateBrowserPolicyAndBlock(pkg, uiContext, policy, currentReels, perAppCounts, now)
            }

            if (isReelsTrackingPackage(pkg) && !container.preferences.isContentOverrideActive()) {
                val confirmedNow = reelsDetector.updateConfirmedContext(
                    packageName = pkg,
                    uiContext = reelsUiContext,
                    nowElapsedMs = nowElapsed
                )
                val inShortForm = confirmedNow || reelsDetector.isRecentlyInShortFormContext(pkg, nowElapsed)
                if (inShortForm && policy.isReelsLimitExceededForApp(pkg, currentReels, perAppCounts, now)) {
                    val (effectiveLimit, effectiveCount) = policy.resolvedReelsLimitAndCount(
                        pkg,
                        currentReels,
                        perAppCounts,
                        now
                    )
                    enforceReelsLimitExceeded(policy.childDeviceId, effectiveLimit, effectiveCount, pkg)
                    return@launch
                }
                val activeSalah = policy.activeSalahPause(now)
                if (activeSalah != null &&
                    (inShortForm || com.example.app.domain.model.SocialAppCatalog.findByPackage(pkg) in SALAH_PURE_SHORT_FORM_APPS)
                ) {
                    enforceSalahFocusPause(pkg, activeSalah, now)
                    return@launch
                }
                if (policy.isMindfulBreakActive(now)) {
                    enforceMindfulBreak(policy.mindfulBreakUntilMs)
                    return@launch
                }
                if (SocialAppCatalog.canonicalPackageFor(pkg) == ChildDevicePolicy.YOUTUBE_PACKAGE &&
                    policy.isYoutubeStudyFilterActive(now) &&
                    container.policyEnforcementCoordinator.overlayLockManager.currentMode() !=
                    com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                ) {
                    evaluateYouTubeStudyMode(pkg, fromPlayOrTap = false)
                }
            } else if (!container.preferences.isContentOverrideActive() &&
                container.usageStatsCollector.isInstalledGame(pkg)
            ) {
                val activeSalah = policy.activeSalahPause(now)
                if (activeSalah != null) {
                    enforceSalahFocusPause(pkg, activeSalah, now)
                    return@launch
                }
            }
        }
    }

    private fun scheduleDelayedYouTubeStudyRescan(
        pkg: String,
        delayMs: Long,
        replaceExisting: Boolean = true
    ) {
        if (SocialAppCatalog.canonicalPackageFor(pkg) != ChildDevicePolicy.YOUTUBE_PACKAGE) return
        if (!replaceExisting && pendingYouTubeStudyRescanRunnable != null) return
        pendingYouTubeStudyRescanRunnable?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingYouTubeStudyRescanRunnable = null
            val prefs = container.preferences
            val lockManager = container.policyEnforcementCoordinator.overlayLockManager
            if (!prefs.isProtectionEnabled() ||
                prefs.isContentOverrideActive() ||
                lockManager.isMandatoryLockActive() ||
                lockManager.currentMode() == com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
            ) {
                return@Runnable
            }
            if (!isPackageInForegroundOrWindow(pkg)) return@Runnable
            lastStudyCheckElapsedMs = SystemClock.elapsedRealtime()
            checkYouTubeStudyModeAsync(pkg, fromPlayOrTap = false)
        }
        pendingYouTubeStudyRescanRunnable = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun checkYouTubeStudyModeAsync(pkg: String, fromPlayOrTap: Boolean) {
        serviceScope.launch {
            val snapshot = loadActiveLocalPolicySnapshot() ?: return@launch
            val policy = snapshot.policy
            val now = System.currentTimeMillis()
            if (container.preferences.isContentOverrideActive() || !policy.isYoutubeStudyFilterActive(now)) {
                studySessionState.clearTransientState()
                mainHandler.post {
                    abandonPendingAudioFocus()
                    if (container.policyEnforcementCoordinator.overlayLockManager.currentMode() ==
                        com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                    ) {
                        container.policyEnforcementCoordinator.overlayLockManager.hideOverlay()
                    }
                }
                return@launch
            }
            evaluateYouTubeStudyMode(pkg, fromPlayOrTap)
        }
    }

    /** Instagram marks a Reel post in the home feed only by its view ids. */
    private fun isFeedReelViewId(resId: String?): Boolean =
        resId != null && resId.startsWith("com.instagram.android:id/clips_") && !resId.endsWith("clips_tab")

    private fun isLikelyYouTubePlayTap(event: AccessibilityEvent): Boolean {
        // Our own tap on the pause button is reported like one from the user.
        if (SystemClock.elapsedRealtime() - lastOwnPauseTapElapsedMs < 900L) return false
        val clickedTexts = (extractEventTexts(event) + extractClickedNodeTexts(event))
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
        // Exclude navigation/non-playback controls. Do NOT exclude "pause video" / "pause",
        // because Android often dispatches TYPE_VIEW_CLICKED after YouTube flips Play -> Pause.
        val nonPlayNav = setOf(
            "home", "shorts", "subscriptions", "library", "you", "create",
            "search", "search youtube", "back", "navigate up", "close", "collapse",
            "collapse player", "share", "save", "download", "notifications", "settings",
            "more options", "more actions", "action menu", "comments", "comment",
            "like", "dislike", "subscribe", "subscribed", "close & scroll",
            "enter fullscreen", "exit fullscreen", "captions", "turn on captions",
            "turn off captions", "playback speed", "quality", "audio track",
            "cast", "more video options", "next video", "previous video",
            "miniplayer", "expand miniplayer", "close miniplayer",
            "হোম", "শর্টস", "সাবস্ক্রিপশন", "আপনি", "লাইব্রেরি",
            "সাবস্ক্রাইব", "সাবস্ক্রাইব করা হয়েছে", "লাইক", "ডিসলাইক", "শেয়ার", "শেয়ার", "মন্তব্য"
        )
        if (clickedTexts.any {
                it in nonPlayNav ||
                    it.startsWith("go to channel") ||
                    it.startsWith("like") ||
                    it.startsWith("dislike") ||
                    it.startsWith("subscribe") ||
                    it.startsWith("share") ||
                    it.startsWith("comment") ||
                    it.startsWith("seek slider")
            }
        ) return false
        if (clickedTexts.any {
                it.contains("play video") || it == "play" || it.contains("resume") ||
                    it.contains("replay") || it.contains("unpause") || it.contains("tap to play") ||
                    it == "pause video" || it == "pause" ||
                    it == "ভিডিও চালান" || it == "ভিডিও পজ করুন"
            }
        ) {
            return true
        }
        val src = runCatching { event.source }.getOrNull()
        val sourceId = src?.viewIdResourceName?.lowercase().orEmpty()
        val srcRect = Rect()
        val hasBounds = if (src != null) {
            runCatching { src.getBoundsInScreen(srcRect); true }.getOrDefault(false)
        } else {
            false
        }
        if (src != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            runCatching { src.recycle() }
        }
        if (sourceId.contains("search") ||
            sourceId.contains("menu_") ||
            sourceId.contains("navigate_up") ||
            sourceId.contains("toolbar") ||
            sourceId.contains("topbar")
        ) {
            return false
        }
        if (sourceId.contains("play_pause") ||
            sourceId.contains("play_button") ||
            sourceId.contains("player_control_play") ||
            sourceId.contains("reel_play")
        ) {
            return true
        }
        if (studySessionState.dismissedVideoKey.isNotBlank() &&
            SystemClock.elapsedRealtime() - studySessionState.lastDismissedElapsedMs >= YouTubeStudySessionState.CLICK_BLEED_GUARD_MS
        ) {
            val metrics = resources.displayMetrics
            val screenHeight = metrics.heightPixels.coerceAtLeast(1)
            val minTopRatio = if (studySessionState.dismissedVideoKey.startsWith("shorts_")) 0.10f else 0.06f
            val maxBottomRatio = if (studySessionState.dismissedVideoKey.startsWith("shorts_")) 0.86f else 0.44f
            val tappedUpperPlayerArea = hasBounds &&
                srcRect.top >= (screenHeight * minTopRatio).toInt() &&
                srcRect.bottom > srcRect.top &&
                srcRect.bottom <= (screenHeight * maxBottomRatio).toInt()
            val isPlayerContainerId = sourceId.contains("watch_player") ||
                sourceId.contains("player_view") ||
                sourceId.contains("player_fragment") ||
                sourceId.contains("player_overlay") ||
                sourceId.contains("reel_player")
            val tappedWhileSourceUnknown = !hasBounds && clickedTexts.isEmpty()
            if (isPlayerContainerId || tappedUpperPlayerArea || tappedWhileSourceUnknown) {
                return true
            }
        }
        return false
    }

    private fun clickYouTubePauseControlIfVisible(targetPkg: String, allowShortsPlayer: Boolean = false): Boolean {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return false
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val targetRoot = findTargetAppWindowRoot(targetPkg, root) ?: run {
            if (shouldRecycle) {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
            return false
        }
        var pausedViaNode = false
        try {
            val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
            queue.add(targetRoot to 0)
            var visited = 0
            while (queue.isNotEmpty() && visited < 240) {
                val (node, depth) = queue.removeFirst()
                visited++
                val isRootNode = node === targetRoot
                val visible = if (depth > 0) runCatching { node.isVisibleToUser }.getOrDefault(true) else true
                if (!visible) {
                    if (shouldRecycle && (!isRootNode || targetRoot !== root)) {
                        @Suppress("DEPRECATION")
                        runCatching { node.recycle() }
                    }
                    continue
                }
                val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                val resId = node.viewIdResourceName?.lowercase().orEmpty()
                val isPauseButton = desc == "pause video" || desc == "pause" || desc == "tap to pause" ||
                    desc == "ভিডিও পজ করুন" || desc == "পজ করুন" ||
                    ((resId.contains("play_pause") || resId.contains("pause_button")) &&
                        desc.contains("pause") && !desc.contains("play")) ||
                    (allowShortsPlayer && node.isClickable && SHORTS_TAP_TARGET_IDS.any { resId.endsWith(it) })
                if (isPauseButton) {
                    if (node.isClickable) {
                        pausedViaNode = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
                    } else {
                        // On Litho/Compose trees the clickable wrapper may sit 1-3 ancestors above the icon node.
                        var ancestor = runCatching { node.parent }.getOrNull()
                        var hops = 0
                        while (ancestor != null && hops < 3 && !pausedViaNode) {
                            if (ancestor.isClickable) {
                                pausedViaNode = runCatching { ancestor.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
                            }
                            val nextParent = if (!pausedViaNode) runCatching { ancestor.parent }.getOrNull() else null
                            if (shouldRecycle) {
                                @Suppress("DEPRECATION")
                                runCatching { ancestor.recycle() }
                            }
                            ancestor = nextParent
                            hops++
                        }
                        if (ancestor != null && shouldRecycle) {
                            @Suppress("DEPRECATION")
                            runCatching { ancestor.recycle() }
                        }
                    }
                    if (pausedViaNode) {
                        lastOwnPauseTapElapsedMs = SystemClock.elapsedRealtime()
                        if (shouldRecycle && (!isRootNode || targetRoot !== root)) {
                            @Suppress("DEPRECATION")
                            runCatching { node.recycle() }
                        }
                        break
                    }
                }
                if (depth < 28) {
                    for (i in 0 until node.childCount) {
                        val child = node.getChild(i) ?: continue
                        queue.add(child to depth + 1)
                    }
                }
                if (shouldRecycle && (!isRootNode || targetRoot !== root)) {
                    @Suppress("DEPRECATION")
                    runCatching { node.recycle() }
                }
            }
            if (shouldRecycle) {
                while (queue.isNotEmpty()) {
                    val (leftover, _) = queue.removeFirst()
                    if (leftover !== targetRoot || targetRoot !== root) {
                        @Suppress("DEPRECATION")
                        runCatching { leftover.recycle() }
                    }
                }
            }
        } finally {
            if (shouldRecycle) {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }
        return pausedViaNode
    }

    /** Starts checking that the pause really took effect, for as long as the popup is open. */
    private fun startStudyPauseWatch() {
        studyPauseRetry.reset()
        mainHandler.removeCallbacks(studyPauseWatch)
        mainHandler.postDelayed(studyPauseWatch, studyPauseRetry.nextDelayMs)
    }

    private fun continueStudyPause() {
        val mode = container.policyEnforcementCoordinator.overlayLockManager.currentMode()
        if (mode != com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED) return
        val youtube = ChildDevicePolicy.YOUTUBE_PACKAGE
        when (studyPauseRetry.next(isYouTubePlaying())) {
            StudyPauseStep.NONE -> Unit
            StudyPauseStep.COMMAND -> pauseMediaPlaybackOnce(youtube, holdUntilStudyOrPin = true)
            StudyPauseStep.PAUSE_BUTTON -> if (!clickYouTubePauseControlIfVisible(youtube)) {
                pauseMediaPlaybackOnce(youtube, holdUntilStudyOrPin = true)
            }
            // Shorts have no labelled pause button. Tapping the player is their pause control.
            StudyPauseStep.PLAYER_TAP -> if (!clickYouTubePauseControlIfVisible(youtube, allowShortsPlayer = true)) {
                pauseMediaPlaybackOnce(youtube, holdUntilStudyOrPin = true)
            }
        }
        mainHandler.postDelayed(studyPauseWatch, studyPauseRetry.nextDelayMs)
    }

    private fun isYouTubePlaying(): Boolean {
        var youtubePlaying = false
        var otherPlaying = false
        runCatching {
            activeMediaControllers().forEach { controller ->
                if (!isPlayingState(controller.playbackState?.state)) return@forEach
                if (SocialAppCatalog.canonicalPackageFor(controller.packageName) == ChildDevicePolicy.YOUTUBE_PACKAGE) {
                    youtubePlaying = true
                } else {
                    otherPlaying = true
                }
            }
        }
        val audioActive = runCatching {
            (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.isMusicActive == true
        }.getOrDefault(false)
        return StudyPauseRetry.isPlaying(youtubePlaying, otherPlaying, audioActive)
    }

    private fun isPlayingState(state: Int?): Boolean =
        state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING

    /** Throws when notification access is off. Callers fall back to the audio state. */
    private fun activeMediaControllers(): List<MediaController> {
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return emptyList()
        return manager.getActiveSessions(ComponentName(this, ShieldNotificationHiderService::class.java))
    }

    private fun youTubeControllers(): List<MediaController> = activeMediaControllers()
        .filter { SocialAppCatalog.canonicalPackageFor(it.packageName) == ChildDevicePolicy.YOUTUBE_PACKAGE }
        .sortedByDescending { isPlayingState(it.playbackState?.state) }

    private fun pauseMediaPlaybackOnce(targetPkg: String = "", holdUntilStudyOrPin: Boolean = false) {
        if (targetPkg.isBlank() ||
            SocialAppCatalog.canonicalPackageFor(targetPkg) == ChildDevicePolicy.YOUTUBE_PACKAGE
        ) {
            pauseYouTubeMediaSession()
        }
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val now = SystemClock.uptimeMillis()
        runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
        }
        // Request permanent AUDIOFOCUS_GAIN so Android dispatches AUDIOFOCUS_LOSS to YouTube.
        // While holdUntilStudyOrPin = true, our listener intercepts any attempt by YouTube to
        // retake audio focus (resume playing) until a Study video, PIN unlock, or app exit occurs.
        abandonPendingAudioFocus()
        val effectivePkg = targetPkg.ifBlank { ChildDevicePolicy.YOUTUBE_PACKAGE }
        val listener = AudioManager.OnAudioFocusChangeListener { focusChange ->
            if (focusChange == AudioManager.AUDIOFOCUS_LOSS || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                val nowElapsed = SystemClock.elapsedRealtime()
                val overlayShowing = container.policyEnforcementCoordinator.overlayLockManager.currentMode() ==
                    com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                when (studySessionState.onAudioFocusStolen(nowElapsed, overlayShowing)) {
                    StudyAudioStealOutcome.Ignore -> Unit
                    StudyAudioStealOutcome.SilentRePauseAndHold -> {
                        mainHandler.post {
                            if (studySessionState.holdStudyAudioFocus && isPackageInForegroundOrWindow(effectivePkg)) {
                                if (container.policyEnforcementCoordinator.overlayLockManager.currentMode() ==
                                    com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                                ) {
                                    pauseMediaPlaybackOnce(effectivePkg, holdUntilStudyOrPin = true)
                                } else {
                                    scheduleDelayedYouTubeStudyRescan(effectivePkg, 380L)
                                }
                            }
                        }
                    }
                    is StudyAudioStealOutcome.RePauseAndShowLock -> {
                        mainHandler.post {
                            if (studySessionState.holdStudyAudioFocus && isPackageInForegroundOrWindow(effectivePkg) &&
                                container.policyEnforcementCoordinator.overlayLockManager.currentMode() == null
                            ) {
                                // Focus may have moved to a new educational Short. Check its
                                // current title and playback state before sending any pause.
                                scheduleDelayedYouTubeStudyRescan(effectivePkg, 320L)
                            }
                        }
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(listener)
                .build()
            synchronized(audioFocusLock) {
                activeAudioFocusRequest = req
                activeAudioFocusListener = listener
            }
            runCatching { am.requestAudioFocus(req) }
        } else {
            synchronized(audioFocusLock) {
                activeAudioFocusListener = listener
            }
            @Suppress("DEPRECATION")
            runCatching {
                am.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
        }
        if (!holdUntilStudyOrPin) {
            val abandonRunnable = Runnable { abandonPendingAudioFocus() }
            synchronized(audioFocusLock) {
                abandonAudioFocusRunnable = abandonRunnable
            }
            mainHandler.postDelayed(abandonRunnable, 350L)
        }
    }

    private data class YouTubeStudyPayload(
        val uiContext: ScreenUiContext,
        val activeTitle: String,
        val activeChannel: String,
        val hasHighConfidenceTitle: Boolean,
        val caption: String = "",
        val isUiPlaying: Boolean = false,
        val isSearchOrTyping: Boolean = false
    )

    private suspend fun evaluateYouTubeStudyMode(pkg: String, fromPlayOrTap: Boolean) = studyEvalMutex.withLock {
        val lockManagerPre = container.policyEnforcementCoordinator.overlayLockManager
        if (lockManagerPre.currentMode() == com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED) {
            return@withLock
        }

        val (scanId, payload) = withContext(Dispatchers.Main) {
            studySessionState.beginScan() to extractYouTubeStudyContext(pkg)
        }
        val isShorts = StudyContentClassifier.isYouTubeShortsContext(payload.uiContext)
        val decision = StudyContentClassifier.classifyYouTubeScreen(
            uiContext = payload.uiContext,
            isShortsPlayer = isShorts,
            watchTitleHints = listOfNotNull(payload.activeTitle.takeIf { it.isNotBlank() }),
            channelHint = payload.activeChannel,
            captionHint = payload.caption,
            hasHighConfidenceTitle = payload.hasHighConfidenceTitle,
            checkSafety = true,
            isSearchOrTyping = payload.isSearchOrTyping
        )

        withContext(Dispatchers.Main) {
            val lockManager = container.policyEnforcementCoordinator.overlayLockManager
            val prefs = container.preferences
            if (!prefs.isProtectionEnabled() || prefs.isContentOverrideActive() || lockManager.isMandatoryLockActive()) {
                return@withContext
            }
            if (lockManager.currentMode() != null) {
                return@withContext
            }
            if (!isPackageInForegroundOrWindow(pkg)) return@withContext
            if (!studySessionState.isCurrentScan(scanId)) return@withContext
            if (decision.verdict != ContentVerdict.NEUTRAL) {
                lastStudyVerdictElapsedMs = SystemClock.elapsedRealtime()
            }

            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val audioCurrentlyPlaying = runCatching { am?.isMusicActive == true }.getOrDefault(false)
            val nowElapsed = SystemClock.elapsedRealtime()
            when (val outcome = studySessionState.evaluate(
                decision = decision,
                nowElapsedMs = nowElapsed,
                fromPlayOrTap = fromPlayOrTap,
                audioCurrentlyPlaying = audioCurrentlyPlaying,
                scanId = scanId
            )) {
                StudySessionOutcome.AllowStudyAndReleaseFocus -> {
                    abandonPendingAudioFocus()
                }
                StudySessionOutcome.KeepExistingState,
                StudySessionOutcome.NoOp -> Unit
                is StudySessionOutcome.ScheduleConfirmationScan -> {
                    scheduleDelayedYouTubeStudyRescan(pkg, outcome.delayMs)
                }
                StudySessionOutcome.SilentRePauseOnly -> {
                    pauseMediaPlaybackOnce(pkg, holdUntilStudyOrPin = true)
                    scheduleDelayedYouTubeStudyRescan(pkg, 680L, replaceExisting = false)
                }
                is StudySessionOutcome.PauseAndShowLock -> {
                    val key = outcome.videoKey
                    val lockedDecision = outcome.decision
                    val mediaCurrentlyPlaying = audioCurrentlyPlaying || payload.isUiPlaying
                    if (!studySessionState.shouldThrottlePause(key, nowElapsed, force = fromPlayOrTap || mediaCurrentlyPlaying)) {
                        studySessionState.markPauseDispatched(key, nowElapsed)
                        pauseMediaPlaybackOnce(pkg, holdUntilStudyOrPin = true)
                    } else {
                        studySessionState.markPauseDispatched(key, nowElapsed)
                    }
                    startStudyPauseWatch()
                    lockManager.showStudyContentPaused(
                        videoKey = key,
                        categoryLabel = lockedDecision.categoryLabel,
                        isHarmful = lockedDecision.verdict == ContentVerdict.HARMFUL,
                        onDismissToScroll = {
                            val dismissNow = SystemClock.elapsedRealtime()
                            studySessionState.onDismissToScroll(key, dismissNow)
                        },
                        onAllowVideoWithPin = {
                            studySessionState.onAllowVideoWithPin(key, SystemClock.elapsedRealtime())
                            abandonPendingAudioFocus()
                            resumeYouTubeAfterUnlock()
                        }
                    )
                }
            }
        }
    }

    private data class TitleCandidate(
        val text: String,
        val topPx: Int,
        val bottomPx: Int,
        val priority: Int,
        val description: String = ""
    )

    private data class YouTubeMediaSessionInfo(
        val title: String,
        val channel: String,
        val isPlaying: Boolean
    )

    private fun pauseYouTubeMediaSession() {
        runCatching { youTubeControllers().forEach { it.transportControls.pause() } }
    }

    /** The button says "Play", so start the video instead of leaving it paused for a second tap. */
    private fun resumeYouTubeAfterUnlock(attemptsLeft: Int = 6) {
        // The popup and the fingerprint screen need a moment to close before YouTube accepts the
        // command, so repeat it until the video plays. A repeated PLAY never pauses.
        mainHandler.postDelayed({
            val overlayMode = container.policyEnforcementCoordinator.overlayLockManager.currentMode()
            if (overlayMode != null || !isPackageInForegroundOrWindow(ChildDevicePolicy.YOUTUBE_PACKAGE)) {
                return@postDelayed
            }
            if (!com.example.app.service.monitor.FingerprintGateActivity.isActive) {
                if (isYouTubePlaying()) return@postDelayed
                val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@postDelayed
                val now = SystemClock.uptimeMillis()
                runCatching {
                    audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
                    audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
                }
            }
            if (attemptsLeft > 1) resumeYouTubeAfterUnlock(attemptsLeft - 1)
        }, 600L)
    }

    private fun isYouTubeWindowVisible(): Boolean {
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        return runCatching {
            windows?.any { window ->
                val wRoot = window.root
                val pkg = wRoot?.packageName?.toString().orEmpty()
                if (wRoot != null && shouldRecycle) {
                    @Suppress("DEPRECATION")
                    runCatching { wRoot.recycle() }
                }
                SocialAppCatalog.canonicalPackageFor(pkg) == ChildDevicePolicy.YOUTUBE_PACKAGE
            } == true
        }.getOrDefault(false)
    }

    private fun startYouTubeStudyPlaybackWatch() {
        youtubeStudyPlaybackWatchJob?.cancel()
        youtubeStudyPlaybackWatchJob = serviceScope.launch {
            var lastObservedTitle = ""
            var consecutiveSameTitleCount = 0
            while (true) {
                delay(1_200L)
                val snapshot = loadActiveLocalPolicySnapshot()
                val prefs = container.preferences
                val now = System.currentTimeMillis()
                if (snapshot == null ||
                    !prefs.isProtectionEnabled() ||
                    prefs.isContentOverrideActive() ||
                    !snapshot.policy.isYoutubeStudyFilterActive(now)
                ) {
                    lastObservedTitle = ""
                    consecutiveSameTitleCount = 0
                    continue
                }
                val ytMedia = readYouTubeMediaSessionInfo()
                if (ytMedia == null) {
                    lastObservedTitle = ""
                    consecutiveSameTitleCount = 0
                    continue
                }
                val lockManager = container.policyEnforcementCoordinator.overlayLockManager
                val mode = lockManager.currentMode()
                val decision = if (ytMedia.title.isNotBlank()) {
                    val baseDecision = StudyContentClassifier.classifyTopicText(
                        titleForDisplay = ytMedia.title,
                        fullText = ytMedia.title,
                        channelHint = ytMedia.channel,
                        strictDefaultNonStudy = true
                    )
                    val safeHit = listOf(ytMedia.title, ytMedia.channel)
                        .filter { it.isNotBlank() }
                        .firstNotNullOfOrNull { text ->
                            com.example.app.domain.model.LocalizedSafeTextFilter.findMatch(text, allowContextual = true)
                                ?: com.example.app.domain.model.AdultContentClassifier
                                    .findBlockedTerm(text, allowContextualNsfw = true)
                                    ?.let { term ->
                                        com.example.app.domain.model.SafeFilterMatch(
                                            matchedTerm = term,
                                            category = "Adult Content"
                                        )
                                    }
                        }
                    if (safeHit != null) {
                        baseDecision.copy(
                            verdict = ContentVerdict.HARMFUL,
                            categoryLabel = safeHit.category,
                            reason = "Detected ${safeHit.category} · \"${ytMedia.title.take(64)}\""
                        )
                    } else {
                        baseDecision
                    }
                } else {
                    null
                }
                // Never let stale Watch-page MediaSession metadata override Shorts or dismiss Shorts pause lock.
                if (isActiveYouTubeInShortsUi(currentForegroundPackage)) {
                    lastObservedTitle = ""
                    consecutiveSameTitleCount = 0
                    continue
                }
                // Auto-clear a stale non-study pause overlay if YouTube moved to a real Study video;
                // otherwise block media-key / headset / PiP playback from leaking behind the overlay.
                if (mode == com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED) {
                    if (decision?.verdict == ContentVerdict.STUDY) {
                        withContext(Dispatchers.Main) {
                            studySessionState.clearTransientState()
                            abandonPendingAudioFocus()
                            lockManager.hideOverlay()
                        }
                    }
                    continue
                }
                if (mode != null || lockManager.isMandatoryLockActive()) continue
                val fg = currentForegroundPackage
                if (fg == packageName) continue
                val inYouTube = SocialAppCatalog.canonicalPackageFor(fg) == ChildDevicePolicy.YOUTUBE_PACKAGE
                val ytVisible = inYouTube || withContext(Dispatchers.Main) { isYouTubeWindowVisible() }
                if (!ytVisible && !ytMedia.isPlaying) {
                    lastObservedTitle = ""
                    consecutiveSameTitleCount = 0
                    continue
                }
                if (decision == null) continue
                val nowElapsed = SystemClock.elapsedRealtime()
                if (!ytMedia.isPlaying) {
                    lastObservedTitle = ""
                    consecutiveSameTitleCount = 0
                    if (studySessionState.dismissedVideoKey.isNotBlank()) {
                        studySessionState.evaluate(
                            decision = decision,
                            nowElapsedMs = nowElapsed,
                            fromPlayOrTap = false,
                            audioCurrentlyPlaying = false
                        )
                    }
                    continue
                }
                if (ytMedia.title == lastObservedTitle) {
                    consecutiveSameTitleCount++
                } else {
                    lastObservedTitle = ytMedia.title
                    consecutiveSameTitleCount = 1
                }
                // Let the foreground accessibility evaluator lead when on an active YouTube screen.
                if (inYouTube && nowElapsed - lastStudyVerdictElapsedMs < 1_500L) continue
                val settled = consecutiveSameTitleCount >= 2 || !decision.needsMetadataConfirmation
                if (!settled) continue

                withContext(Dispatchers.Main) {
                    if (!prefs.isProtectionEnabled() || prefs.isContentOverrideActive() ||
                        lockManager.isMandatoryLockActive() || lockManager.currentMode() != null ||
                        currentForegroundPackage == packageName
                    ) {
                        return@withContext
                    }
                    val evalElapsed = SystemClock.elapsedRealtime()
                    when (val outcome = studySessionState.evaluate(
                        decision = decision,
                        nowElapsedMs = evalElapsed,
                        // After "Close" this must not look like a tap on Play.
                        fromPlayOrTap = studySessionState.dismissedVideoKey.isBlank(),
                        audioCurrentlyPlaying = true
                    )) {
                        StudySessionOutcome.AllowStudyAndReleaseFocus -> abandonPendingAudioFocus()
                        StudySessionOutcome.KeepExistingState,
                        StudySessionOutcome.NoOp,
                        is StudySessionOutcome.ScheduleConfirmationScan -> Unit
                        StudySessionOutcome.SilentRePauseOnly -> {
                            pauseMediaPlaybackOnce(ChildDevicePolicy.YOUTUBE_PACKAGE, holdUntilStudyOrPin = true)
                        }
                        is StudySessionOutcome.PauseAndShowLock -> {
                            val key = outcome.videoKey
                            val lockedDecision = outcome.decision
                            studySessionState.markPauseDispatched(key, evalElapsed)
                            pauseMediaPlaybackOnce(ChildDevicePolicy.YOUTUBE_PACKAGE, holdUntilStudyOrPin = true)
                            startStudyPauseWatch()
                            lockManager.showStudyContentPaused(
                                videoKey = key,
                                categoryLabel = lockedDecision.categoryLabel,
                                isHarmful = lockedDecision.verdict == ContentVerdict.HARMFUL,
                                onDismissToScroll = {
                                    studySessionState.onDismissToScroll(key, SystemClock.elapsedRealtime())
                                },
                                onAllowVideoWithPin = {
                                    studySessionState.onAllowVideoWithPin(key, SystemClock.elapsedRealtime())
                                    abandonPendingAudioFocus()
                                    resumeYouTubeAfterUnlock()
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun isActiveYouTubeInShortsUi(foregroundPkg: String): Boolean {
        if (SocialAppCatalog.canonicalPackageFor(foregroundPkg) != ChildDevicePolicy.YOUTUBE_PACKAGE) {
            return false
        }
        val viewIds = withContext(Dispatchers.Main) {
            val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            val root = runCatching { rootInActiveWindow }.getOrNull()
            val targetRoot = findTargetAppWindowRoot(foregroundPkg, root)
            val ids = ArrayList<String>(48)
            try {
                if (targetRoot != null) {
                    val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
                    queue.add(targetRoot to 0)
                    var visited = 0
                    while (queue.isNotEmpty() && visited < 220) {
                        val (node, depth) = queue.removeFirst()
                        visited++
                        node.viewIdResourceName?.takeIf { it.isNotBlank() }?.let(ids::add)
                        if (depth < 24) {
                            for (i in 0 until node.childCount) {
                                node.getChild(i)?.let { queue.add(it to depth + 1) }
                            }
                        }
                        if (shouldRecycle && (node !== targetRoot || targetRoot !== root)) {
                            @Suppress("DEPRECATION")
                            runCatching { node.recycle() }
                        }
                    }
                    if (shouldRecycle) {
                        while (queue.isNotEmpty()) {
                            val (leftover, _) = queue.removeFirst()
                            if (leftover !== targetRoot || targetRoot !== root) {
                                @Suppress("DEPRECATION")
                                runCatching { leftover.recycle() }
                            }
                        }
                    }
                }
            } finally {
                if (root != null && shouldRecycle) {
                    @Suppress("DEPRECATION")
                    runCatching { root.recycle() }
                }
            }
            ids
        }
        return StudyContentClassifier.isYouTubeShortsContext(
            ScreenUiContext(viewIds = viewIds, textsAndDescriptions = emptyList(), classNames = emptyList())
        )
    }

    private fun readYouTubeMediaSessionInfo(): YouTubeMediaSessionInfo? {
        return runCatching {
            val controller = youTubeControllers().firstOrNull() ?: return null
            val meta = controller.metadata
            val title = listOf(
                meta?.getString(MediaMetadata.METADATA_KEY_TITLE),
                meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
            val channel = listOf(
                meta?.getString(MediaMetadata.METADATA_KEY_ARTIST),
                meta?.getString(MediaMetadata.METADATA_KEY_AUTHOR),
                meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
            val isPlaying = isPlayingState(controller.playbackState?.state)
            if (title.isBlank() && channel.isBlank() && !isPlaying) null
            else YouTubeMediaSessionInfo(title = title, channel = channel, isPlaying = isPlaying)
        }.getOrNull()
    }

    private fun extractYouTubeStudyContext(targetPkg: String): YouTubeStudyPayload {
        val viewIds = ArrayList<String>(96)
        val texts = ArrayList<String>(160)
        val classes = ArrayList<String>(48)
        val inputs = ArrayList<String>(8)
        val titleCandidates = ArrayList<TitleCandidate>(8)
        val channelCandidates = ArrayList<TitleCandidate>(6)

        val metrics = resources.displayMetrics
        val screenWidth = metrics.widthPixels.coerceAtLeast(1)
        val screenHeight = metrics.heightPixels.coerceAtLeast(1)
        val isLandscape = screenWidth > screenHeight
        val shortMetadata = YouTubeShortMetadata(screenWidth, screenHeight)
        val bounds = Rect()
        // Track the topmost Watch engagement bar (Like / Dislike / Subscribe / Share) and
        // Comments preview card header. On portrait Watch, active video metadata ALWAYS sits
        // above both; comments, sponsored ads, and recommendation cards ("Up next") sit below
        // and must NEVER overwrite the active title.
        var engagementBarTopPx = Int.MAX_VALUE
        var commentsCardTopPx = Int.MAX_VALUE
        var playerBottomPx = 0
        var isUiPlaying = false
        var sawEditableSearch = false

        val imeVisible = runCatching {
            windows?.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } == true
        }.getOrDefault(false)
        if (imeVisible) {
            inputs.add("__ime_open__")
        }

        val root = runCatching { rootInActiveWindow }.getOrNull()
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val targetRoot = findTargetAppWindowRoot(targetPkg, root)
        try {
            if (targetRoot != null) {
                val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
                queue.add(targetRoot to 0)
                var visited = 0
                while (queue.isNotEmpty() && visited < 1400) {
                    val (node, depth) = queue.removeFirst()
                    visited++
                    val isRootNode = node === targetRoot
                    val visible = if (depth > 0) runCatching { node.isVisibleToUser }.getOrDefault(true) else true
                    if (!visible) {
                        if (shouldRecycle && (!isRootNode || targetRoot !== root)) {
                            @Suppress("DEPRECATION")
                            runCatching { node.recycle() }
                        }
                        continue
                    }

                    val resId = node.viewIdResourceName?.takeIf { it.isNotBlank() }
                    val resIdLower = resId?.lowercase().orEmpty()
                    if (resId != null) viewIds.add(resId)
                    val className = node.className?.toString()?.takeIf { it.isNotBlank() }
                    className?.let(classes::add)

                    val isEditableSearch = node.isEditable ||
                        className?.endsWith("EditText") == true ||
                        resIdLower.contains("search_edit_text") ||
                        resIdLower.contains("search_box") ||
                        resIdLower.contains("search_query")
                    if (isEditableSearch) {
                        sawEditableSearch = true
                        inputs.add("__editing__")
                    }

                    val skipSubtree = resIdLower.contains("comment") ||
                        resIdLower.contains("chip_cloud") ||
                        resIdLower.contains("chip_bar") ||
                        resIdLower.contains("search_") ||
                        resIdLower.contains("shelf") ||
                        resIdLower.substringAfterLast('/').startsWith("ad_") ||
                        resIdLower.contains("sponsor") ||
                        resIdLower.contains("promo")
                    val isNoiseContainer = skipSubtree ||
                        resIdLower.contains("bottom_bar") ||
                        resIdLower.contains("pivot_bar") ||
                        resIdLower.contains("tab_layout") ||
                        resIdLower.contains("navigation_bar") ||
                        resIdLower.contains("toolbar") ||
                        resIdLower.contains("topbar")

                    val isSensitive = runCatching { node.isPassword }.getOrDefault(false)
                    if (!isSensitive) {
                        val txt = node.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
                        val desc = node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }
                        if (txt != null) texts.add(txt)
                        if (desc != null && desc != txt) texts.add(desc)

                        bounds.setEmpty()
                        runCatching { node.getBoundsInScreen(bounds) }
                        val top = bounds.top
                        val bottom = bounds.bottom
                        val left = bounds.left
                        val width = bounds.width()
                        val validBounds = top >= 0 && bottom > top && width > 0

                        if (validBounds && !isLandscape &&
                            (resIdLower.endsWith("watch_player") ||
                                resIdLower.endsWith("player_fragment_container") ||
                                resIdLower.endsWith("player_view")) &&
                            bottom in (screenHeight * 0.16f).toInt()..(screenHeight * 0.60f).toInt()
                        ) {
                            if (bottom > playerBottomPx) playerBottomPx = bottom
                        }

                        if (desc?.trim()?.equals("pause video", ignoreCase = true) == true ||
                            txt?.trim()?.equals("pause video", ignoreCase = true) == true ||
                            desc?.trim() == "ভিডিও পজ করুন" || txt?.trim() == "ভিডিও পজ করুন"
                        ) {
                            isUiPlaying = true
                        }

                        if (!isLandscape && validBounds && top in (screenHeight * 0.20f).toInt()..(screenHeight * 0.85f).toInt()) {
                            val txtLower = txt?.trim()?.lowercase().orEmpty()
                            val descLowerCheck = desc?.trim()?.lowercase().orEmpty()
                            val isEngagementControl = resIdLower.contains("subscribe_button") ||
                                resIdLower.contains("engagement_bar") ||
                                resIdLower.contains("action_buttons") ||
                                resIdLower.contains("segmented_like_dislike") ||
                                listOf(txtLower, descLowerCheck).any { label ->
                                    label == "subscribe" ||
                                        label == "subscribed" ||
                                        label == "like" ||
                                        label == "dislike" ||
                                        label == "share" ||
                                        label == "সাবস্ক্রাইব" ||
                                        label == "সাবস্ক্রাইব করা হয়েছে" ||
                                        label == "লাইক" ||
                                        label == "ডিসলাইক" ||
                                        label == "পছন্দ" ||
                                        label == "অপছন্দ" ||
                                        label.startsWith("subscribe to ") ||
                                        label.startsWith("subscribed to ") ||
                                        label.startsWith("like this") ||
                                        label.startsWith("dislike this") ||
                                        label.startsWith("share this") ||
                                        label.startsWith("remix this") ||
                                        label == "save to playlist"
                                }
                            if (isEngagementControl && top < engagementBarTopPx) {
                                engagementBarTopPx = top
                            }
                            val isCommentsHeader = listOf(txtLower, descLowerCheck).any { label ->
                                label == "comments" ||
                                    label == "মন্তব্য" ||
                                    COMMENT_HEADER_COUNT_REGEX.matches(label)
                            }
                            if (isCommentsHeader && top < commentsCardTopPx) {
                                commentsCardTopPx = top
                            }
                        }

                        if (!isNoiseContainer && !node.isEditable && (txt != null || desc != null)) {
                            shortMetadata.consider(resIdLower, txt, desc, left, top, bounds.right, bottom)
                            val descLower = desc?.lowercase().orEmpty()
                            if (desc != null && descLower.startsWith("go to channel ") &&
                                validBounds && top < (screenHeight * if (isLandscape) 0.45f else 0.65f).toInt()
                            ) {
                                val channelName = desc.substring("go to channel ".length).trim()
                                if (channelName.length in 2..80) {
                                    channelCandidates.add(TitleCandidate(channelName, top, bottom, priority = 3))
                                }
                            } else if ((resIdLower.contains("channel_name") || resIdLower.contains("owner") || resIdLower.contains("byline")) &&
                                validBounds && top < (screenHeight * if (isLandscape) 0.45f else 0.65f).toInt()
                            ) {
                                val ch = (txt ?: desc)?.trim()
                                if (ch != null && ch.length in 2..80 && !ch.equals("Subscribe", ignoreCase = true)) {
                                    channelCandidates.add(TitleCandidate(ch, top, bottom, priority = 2))
                                }
                            }

                            val isPlayerOverlayChrome = resIdLower.contains("youtube_controls") ||
                                resIdLower.contains("player_overlay") ||
                                resIdLower.contains("time_bar") ||
                                resIdLower.contains("chapter") ||
                                resIdLower.contains("watermark") ||
                                resIdLower.contains("live_badge") ||
                                resIdLower.contains("paid_promotion")

                            val looksLikeSponsoredAd = listOfNotNull(txt, desc).any { raw ->
                                val low = raw.trim().lowercase()
                                low == "sponsored" ||
                                    low.startsWith("sponsored ") ||
                                    low.startsWith("sponsored:") ||
                                    low.startsWith("sponsored·") ||
                                    low.startsWith("sponsored•") ||
                                    low.startsWith("ad ·") ||
                                    low.startsWith("ad •") ||
                                    low.startsWith("ad –") ||
                                    low.contains("· sponsored") ||
                                    low.contains("• sponsored") ||
                                    low.startsWith("বিজ্ঞাপন ·") ||
                                    low.startsWith("বিজ্ঞাপন –")
                            }
                            val candidateText = if (looksLikeSponsoredAd) {
                                null
                            } else {
                                txt?.takeIf(StudyContentClassifier::isMeaningfulVideoText)
                                    ?: desc?.take(220)
                            }
                            if (candidateText != null && !isPlayerOverlayChrome &&
                                !resIdLower.contains("channel_name") &&
                                !resIdLower.contains("byline") &&
                                StudyContentClassifier.isMeaningfulVideoText(candidateText)
                            ) {
                                val isExactTitleId = resIdLower.contains("video_title") ||
                                    resIdLower.contains("watch_metadata_title") ||
                                    resIdLower.contains("player_title") ||
                                    resIdLower.contains("metadata_title")
                                val isSoftTitleId = !resIdLower.contains("playlist") && (
                                    resIdLower.contains("title") ||
                                        resIdLower.contains("watch_metadata") ||
                                        resIdLower.contains("video_info") ||
                                        resIdLower.contains("reel_player_header")
                                    )
                                val insideVideoCanvas = !isExactTitleId &&
                                    !isLandscape &&
                                    playerBottomPx > 0 &&
                                    top < playerBottomPx - (screenHeight * 0.02f).toInt()
                                val inPortraitMetaZone = !isLandscape && validBounds &&
                                    !insideVideoCanvas &&
                                    top in (screenHeight * 0.20f).toInt()..(screenHeight * 0.68f).toInt() &&
                                    bottom <= (screenHeight * 0.76f).toInt() &&
                                    width >= (screenWidth * 0.14f).toInt() &&
                                    left <= (screenWidth * 0.25f).toInt() &&
                                    candidateText.length in 2..220
                                val inLandscapeTitleZone = isLandscape && validBounds &&
                                    top in 0..(screenHeight * 0.34f).toInt() &&
                                    width >= (screenWidth * 0.18f).toInt() &&
                                    left <= (screenWidth * 0.25f).toInt() &&
                                    candidateText.length in 2..220

                                val priority = when {
                                    isExactTitleId && (!validBounds || top < (screenHeight * 0.64f).toInt()) -> 3
                                    isSoftTitleId && (inPortraitMetaZone || inLandscapeTitleZone) -> 2
                                    inPortraitMetaZone || inLandscapeTitleZone -> 1
                                    else -> 0
                                }
                                if (priority > 0) {
                                    val description = desc?.takeIf {
                                        priority >= 2 && it != candidateText &&
                                            StudyContentClassifier.isMeaningfulVideoText(it.take(220))
                                    }?.take(500).orEmpty()
                                    titleCandidates.add(TitleCandidate(candidateText, top, bottom, priority, description))
                                }
                            }
                        }
                    }

                    if (!skipSubtree && depth < 52) {
                        val count = node.childCount
                        for (i in 0 until count) {
                            val child = node.getChild(i) ?: continue
                            queue.add(child to depth + 1)
                        }
                    }
                    if (shouldRecycle && (!isRootNode || targetRoot !== root)) {
                        @Suppress("DEPRECATION")
                        runCatching { node.recycle() }
                    }
                }
                if (shouldRecycle) {
                    while (queue.isNotEmpty()) {
                        val (leftover, _) = queue.removeFirst()
                        if (leftover !== targetRoot || targetRoot !== root) {
                            @Suppress("DEPRECATION")
                            runCatching { leftover.recycle() }
                        }
                    }
                }
            }
        } finally {
            if (root != null && shouldRecycle) {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }

        val isSearchOrTyping = imeVisible || sawEditableSearch
        val context = ScreenUiContext(viewIds, texts, classes, inputs)
        if (StudyContentClassifier.isYouTubeShortsContext(context)) {
            // Do not fall back to MediaSession metadata inside Shorts because YouTube retains
            // the previously watched regular video's title/channel in MediaSessionManager.
            return YouTubeStudyPayload(
                uiContext = context,
                activeTitle = shortMetadata.title,
                activeChannel = shortMetadata.channel,
                hasHighConfidenceTitle = shortMetadata.title.isNotBlank(),
                caption = shortMetadata.caption,
                isUiPlaying = isUiPlaying,
                isSearchOrTyping = isSearchOrTyping
            )
        }
        val ytMedia = if (!isSearchOrTyping) readYouTubeMediaSessionInfo() else null

        // Filter out comments, sponsored ads, and recommendation cards below the active video header.
        val upperMetaCutoffPx = minOf(engagementBarTopPx, commentsCardTopPx)
        val filteredTitles = if (!isLandscape && upperMetaCutoffPx < Int.MAX_VALUE) {
            val tolerancePx = (screenHeight * 0.02f).toInt()
            titleCandidates.filter { it.topPx <= upperMetaCutoffPx + tolerancePx }
        } else {
            titleCandidates
        }

        val bestTitle = filteredTitles
            .sortedWith(
                compareByDescending<TitleCandidate> { it.priority }
                    .thenBy { it.topPx }
                    .thenByDescending { it.text.length }
            )
            .firstOrNull()
        val bestChannel = channelCandidates
            .filter { ch ->
                (bestTitle == null || ch.text != bestTitle.text) &&
                    (isLandscape || upperMetaCutoffPx == Int.MAX_VALUE || ch.topPx <= upperMetaCutoffPx + (screenHeight * 0.06f).toInt())
            }
            .sortedWith(
                compareByDescending<TitleCandidate> { it.priority }
                    .thenBy { kotlin.math.abs(it.topPx - (bestTitle?.bottomPx ?: it.topPx)) }
            )
            .firstOrNull()
            ?.text
            .orEmpty()
        val activeHeaderLines = buildList {
            bestTitle?.description?.takeIf { it.isNotBlank() }?.let(::add)
            // Without a visible action bar these lines can belong to recommended videos.
            if (!isLandscape && upperMetaCutoffPx < Int.MAX_VALUE) filteredTitles
                .asSequence()
                .map { it.text }
                .filter { it.isNotBlank() && it != bestTitle?.text && it != bestChannel }
                .distinct()
                .take(4)
                .forEach(::add)
        }.joinToString(" · ").take(500)

        val isWatchScreen = !isSearchOrTyping && StudyContentClassifier.isYouTubeWatchPlayer(context)
        val rawTitle = bestTitle?.text.orEmpty()
        val useMediaTitle = isWatchScreen &&
            ytMedia != null &&
            ytMedia.title.isNotBlank() &&
            StudyContentClassifier.isMeaningfulVideoText(ytMedia.title) &&
            (bestTitle == null || bestTitle.priority <= 1 || rawTitle.isBlank())
        val resolvedTitle = if (useMediaTitle) ytMedia!!.title else rawTitle
        val resolvedChannel = if (bestChannel.isBlank() && isWatchScreen) ytMedia?.channel.orEmpty() else bestChannel
        val resolvedHighConf = useMediaTitle || (
            bestTitle != null &&
                (bestTitle.priority > 1 ||
                    upperMetaCutoffPx != Int.MAX_VALUE ||
                    isLandscape)
            )

        return YouTubeStudyPayload(
            uiContext = context,
            activeTitle = resolvedTitle,
            activeChannel = resolvedChannel,
            caption = activeHeaderLines,
            hasHighConfidenceTitle = resolvedHighConf,
            isUiPlaying = isUiPlaying || (isWatchScreen && ytMedia?.isPlaying == true),
            isSearchOrTyping = isSearchOrTyping
        )
    }

    private fun enforceSalahFocusPause(
        pkg: String,
        salahPause: com.example.app.domain.model.ActivePrayerPause,
        nowMs: Long
    ) {
        val minsLeft = (((salahPause.endsAtMillis - nowMs).coerceAtLeast(60_000L)) / 60_000L).coerceAtLeast(1L)
        val appName = container.usageStatsCollector.resolveAppLabel(pkg)
        mainHandler.post {
            val prefs = container.preferences
            val lockManager = container.policyEnforcementCoordinator.overlayLockManager
            if (!prefs.isProtectionEnabled() || prefs.isContentOverrideActive() || lockManager.isMandatoryLockActive()) {
                return@post
            }
            if (!isPackageInForegroundOrWindow(pkg)) return@post
            if (lockManager.isShowing()) return@post
            stopMediaAndExitToHome(targetPackage = pkg, sendBackFirst = true)
            lockManager.showAppBlocked(
                appName = "$appName (${salahPause.prayer.label} · ${minsLeft}m left)",
                targetPackage = SocialAppCatalog.canonicalPackageFor(pkg),
                studyModeActive = false,
                onReturnHome = {
                    stopMediaAndExitToHome(targetPackage = pkg, sendBackFirst = false, bypassCooldown = true)
                },
                onRequestBonusReels = { _, _ -> },
                onParentOverride = {
                    container.policyEnforcementCoordinator.grantShortOverrideBypass()
                }
            )
        }
    }

    private fun checkForegroundAppLockedOrBlockedAsync(pkg: String) {
        if (pkg.isBlank() || pkg == packageName) return
        val appObj = application as? GuardianApplication ?: return
        val prefs = appObj.container.preferences
        if (!prefs.isProtectionEnabled() || prefs.isContentOverrideActive()) return
        serviceScope.launch {
            val snapshot = loadActiveLocalPolicySnapshot() ?: return@launch
            val policy = snapshot.policy
            val now = System.currentTimeMillis()
            if (container.preferences.isLocalEmergencyUnlockActive(policy.isDeviceLocked, policy.lockUpdatedAt, now)) {
                return@launch
            }
            val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
            if (policy.isAnyDeviceLockActive(now, scheduleState.isBedtimeLocked)) {
                container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeeded(policy)
                return@launch
            }
            val blockedSet = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, now)
            val canonicalPkg = SocialAppCatalog.canonicalPackageFor(pkg)
            if ((pkg in blockedSet || canonicalPkg in blockedSet) && !container.preferences.isContentOverrideActive()) {
                val appName = container.usageStatsCollector.resolveAppLabel(pkg)
                showAppBlockedOverlay(
                    policy = policy,
                    pkg = pkg,
                    canonicalPkg = canonicalPkg,
                    appName = appName,
                    studyModeActive = policy.studyModeEnabled || scheduleState.isStudyModeActive
                )
                return@launch
            }
            if (!AntiTamperDetector.isSettingsOrInstallerPackage(pkg) &&
                !AntiTamperDetector.isPlayStorePackage(pkg)
            ) {
                if (policy.antiBypassGuardEnabled && !prefs.isTamperBypassActive()) {
                    val appLabel = container.usageStatsCollector.resolveAppLabel(pkg)
                    val bypass = AntiBypassDetector.evaluate(
                        packageName = pkg,
                        uiContext = ScreenUiContext(emptyList(), emptyList(), emptyList()),
                        antiBypassGuardEnabled = true,
                        isSetupComplete = prefs.isChildSetupComplete(),
                        isTamperBypassActive = false,
                        appLabel = appLabel
                    )
                    if (bypass.blocked) {
                        triggerAntiTamperPrompt(pkg, bypass.actionLabel, SystemClock.elapsedRealtime())
                        return@launch
                    }
                }
                if (enforceExceededTimeLimitIfNeeded(policy, pkg, now)) return@launch
                val trackingReels = isReelsTrackingPackage(pkg)
                val today = if (trackingReels) snapshot.usageDao.getByDate(AppPreferences.todayDateKey(now)) else null
                val totalReels = today?.dailyReelsCount ?: 0
                val perAppMap = today?.perAppReelsMap().orEmpty()
                val reelsExceeded = trackingReels &&
                    !container.preferences.isContentOverrideActive() &&
                    policy.isReelsLimitExceededForApp(pkg, totalReels, perAppMap, now)
                val inShortFormContext = trackingReels && (
                    reelsDetector.isRecentlyInShortFormContext(pkg, SystemClock.elapsedRealtime()) ||
                        (reelsExceeded && confirmShortFormScreen(pkg, SystemClock.elapsedRealtime()))
                    )
                val isPureShortForm = SocialAppCatalog.findByPackage(pkg) in SALAH_PURE_SHORT_FORM_APPS
                if ((inShortFormContext || isPureShortForm) &&
                    !container.preferences.isContentOverrideActive()
                ) {
                    if (inShortFormContext && reelsExceeded) {
                        val (effectiveLimit, effectiveCount) = policy.resolvedReelsLimitAndCount(
                            pkg,
                            totalReels,
                            perAppMap,
                            now
                        )
                        enforceReelsLimitExceeded(policy.childDeviceId, effectiveLimit, effectiveCount, pkg)
                        return@launch
                    }
                    val activeSalah = policy.activeSalahPause(now)
                    if (activeSalah != null) {
                        enforceSalahFocusPause(pkg, activeSalah, now)
                        return@launch
                    }
                    if (policy.isMindfulBreakActive(now)) {
                        enforceMindfulBreak(policy.mindfulBreakUntilMs)
                        return@launch
                    }
                } else if (reelsExceeded) {
                    mainHandler.post { scheduleDelayedReelsRescan(pkg, 300L) }
                } else if (!container.preferences.isContentOverrideActive() &&
                    container.usageStatsCollector.isInstalledGame(pkg)
                ) {
                    val activeSalah = policy.activeSalahPause(now)
                    if (activeSalah != null) {
                        enforceSalahFocusPause(pkg, activeSalah, now)
                        return@launch
                    }
                }
            }
            evictBlockedPipIfOpen(policy, now)
        }
    }

    private suspend fun enforceExceededTimeLimitIfNeeded(
        policy: com.example.app.domain.model.ChildDevicePolicy,
        pkg: String,
        now: Long
    ): Boolean {
        val prefs = container.preferences
        if (!prefs.isProtectionEnabled() || prefs.isContentOverrideActive()) return false
        val limit = policy.dailyAppTimeLimit(pkg) ?: return false
        if (!limit.appliesAt(now)) return false
        val collector = container.usageStatsCollector
        if (!collector.hasUsageAccessPermission()) return false
        val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
        val used = collector.collectTodayScreenTime(now).packageUsageMs[canonical] ?: 0L
        if (limit.remainingMs(used) > 0L) return false
        showAppTimeLimit(AppTimeWatch(policy.childDeviceId, pkg, limit), canonical, AppPreferences.todayDateKey(now))
        return true
    }

    private fun isPackageInForegroundOrWindow(targetPkg: String): Boolean {
        if (targetPkg.isBlank()) return false
        val targetCanonical = SocialAppCatalog.canonicalPackageFor(targetPkg)
        fun matchesPackage(candidate: String): Boolean {
            if (candidate.isBlank()) return false
            return candidate == targetPkg || SocialAppCatalog.canonicalPackageFor(candidate) == targetCanonical
        }
        if (matchesPackage(currentForegroundPackage)) return true
        val activeRootPkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull().orEmpty()
        if (matchesPackage(activeRootPkg)) return true
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val appWindows = runCatching { windows }.getOrNull().orEmpty()
        for (win in appWindows) {
            val root = runCatching { win.root }.getOrNull() ?: continue
            val winPkg = root.packageName?.toString().orEmpty()
            if (shouldRecycle) {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
            if (matchesPackage(winPkg)) return true
        }
        return false
    }

    private fun checkBrowserGuardAsync(
        pkg: String,
        uiContext: ScreenUiContext,
        isActivelyTyping: Boolean = false
    ) {
        serviceScope.launch {
            val prefs = container.preferences
            val policy = container.policyDao.getPolicy()?.toDomain() ?: return@launch
            val currentRole = prefs.getRole()
            val expectedParentId = if (currentRole == AppRole.PERSONAL) "personal" else prefs.getChildParentId()
            if (!prefs.isLocalProtectionDevice() || policy.parentId != expectedParentId || !policy.protectionEnabled) return@launch
            val now = System.currentTimeMillis()
            if (container.preferences.isContentOverrideActive()) return@launch
            val todayUsage = container.dailyUsageDao.getByDate(AppPreferences.todayDateKey(now))
            val currentReels = todayUsage?.dailyReelsCount ?: 0
            val perAppCounts = todayUsage?.perAppReelsMap().orEmpty()
            evaluateBrowserPolicyAndBlock(pkg, uiContext, policy, currentReels, perAppCounts, now, isActivelyTyping)
        }
    }

    private suspend fun evaluateBrowserPolicyAndBlock(
        pkg: String,
        uiContext: ScreenUiContext,
        policy: com.example.app.domain.model.ChildDevicePolicy,
        currentReels: Int,
        perAppReelsCount: Map<String, Int>,
        now: Long,
        isActivelyTyping: Boolean = false
    ) {
        val decision = BrowserGuardDetector.evaluate(
            packageName = pkg,
            uiContext = uiContext,
            policy = policy,
            dailyReelsCount = currentReels,
            nowMs = now,
            perAppReelsCount = perAppReelsCount,
            isActivelyTyping = isActivelyTyping
        )
        if (!decision.blocked) return
        if (BrowserGuardDetector.isTabOverview(uiContext)) return
        val nowElapsed = SystemClock.elapsedRealtime()
        // Until the replacement page has loaded, the screen can still show the page that was just left.
        if (nowElapsed < browserDismissSettleUntilElapsedMs &&
            (decision.isAdultContent || decision.matchedTarget == lastDismissedBrowserTarget)
        ) {
            return
        }

        if (decision.isAdultContent) {
            // A half-typed query or its suggestions are not a page yet; act once the search is opened.
            if (decision.matchedTarget.startsWith("search:", ignoreCase = true) &&
                (isActivelyTyping || withContext(Dispatchers.Main) { isKeyboardVisible() })
            ) {
                return
            }
            if (!decision.matchedTarget.startsWith("search:", ignoreCase = true)) {
                com.example.app.service.vpn.SmartControlVpnService.blockAdultHostDynamically(decision.matchedTarget)
            }
            mainHandler.post {
                if (!container.preferences.isProtectionEnabled() ||
                    container.preferences.isContentOverrideActive() ||
                    !isPackageInForegroundOrWindow(pkg)
                ) {
                    return@post
                }
                if (isActivelyTyping) return@post
                if (lastBrowserBackPkg != pkg || nowElapsed - lastBrowserBackElapsedMs >= 1_200L) {
                    lastBrowserBackPkg = pkg
                    lastBrowserBackElapsedMs = nowElapsed
                    lastDismissedBrowserTarget = decision.matchedTarget
                    browserDismissSettleUntilElapsedMs = nowElapsed + 2_000L
                    if (leaveBlockedBrowserPage(pkg)) {
                        Toast.makeText(
                            applicationContext,
                            "Blocked by Safe Browsing. Search for something else.",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        showAdultBrowserFallbackOverlay(decision.matchedTarget)
                    }
                }
            }
        } else {
            mainHandler.post {
                if (!container.preferences.isProtectionEnabled() ||
                    container.preferences.isContentOverrideActive() ||
                    container.policyEnforcementCoordinator.overlayLockManager.isShowing() ||
                    !isPackageInForegroundOrWindow(pkg)
                ) {
                    return@post
                }
                stopActiveMediaPlayback()
                container.policyEnforcementCoordinator.overlayLockManager.showBrowserBlocked(
                    blockedTarget = decision.matchedTarget,
                    isAdultContent = decision.isAdultContent,
                    isStudyFiltered = decision.isStudyFiltered,
                    navigateHome = false,
                    onReturnHome = {
                        lastDismissedBrowserTarget = decision.matchedTarget
                        browserDismissSettleUntilElapsedMs = SystemClock.elapsedRealtime() + 2_500L
                        if (!leaveBlockedBrowserPage(pkg)) performGlobalAction(GLOBAL_ACTION_HOME)
                    },
                    onParentOverride = {
                        container.policyEnforcementCoordinator.grantShortOverrideBypass()
                    }
                )
            }
        }

        val sanitizedTarget = if (decision.matchedTarget.startsWith("search:", ignoreCase = true) && decision.isAdultContent) {
            "adult search query"
        } else {
            decision.matchedTarget
        }
        val alertKey = "${sanitizedTarget.lowercase(java.util.Locale.ROOT)}_${decision.isIncognitoDetected}_${decision.isStudyFiltered}"
        var shouldSendAlert = false
        lastBrowserAlertAt.compute(alertKey) { _, prev ->
            if (prev == null || now - prev >= BROWSER_ALERT_COOLDOWN_MS) {
                shouldSendAlert = true
                now
            } else {
                prev
            }
        }
        if (shouldSendAlert && container.preferences.isLocalProtectionDevice()) {
            val childId = container.preferences.getOrCreateChildDeviceId()
            val surface = if (decision.isIncognitoDetected) "Incognito / Private Mode" else "Browser"
            container.firebaseRepository.pushSecurityAlert(
                childDeviceId = childId,
                alert = SecurityAlert(
                    type = SecurityAlertType.WEBSITE_BLOCKED,
                    title = when {
                        decision.isAdultContent -> "Adult Content Search Blocked"
                        decision.isStudyFiltered -> "Browser Study Mode Blocked"
                        else -> "Restricted Website Blocked"
                    },
                    detail = "Blocked $sanitizedTarget in $surface ($pkg)",
                    timestamp = now
                )
            )
        }
    }

    private fun showAdultBrowserFallbackOverlay(matchedTarget: String) {
        val lockManager = container.policyEnforcementCoordinator.overlayLockManager
        if (!lockManager.isShowing() || lockManager.currentMode() != com.example.app.service.monitor.LockOverlayMode.BROWSER_BLOCKED) {
            lockManager.showBrowserBlocked(
                blockedTarget = matchedTarget,
                isAdultContent = true,
                navigateHome = false,
                onReturnHome = {
                    lastDismissedBrowserTarget = matchedTarget
                    browserDismissSettleUntilElapsedMs = SystemClock.elapsedRealtime() + 900L
                    performGlobalAction(GLOBAL_ACTION_BACK)
                },
                onParentOverride = {
                    container.policyEnforcementCoordinator.grantShortOverrideBypass()
                }
            )
        }
    }

    private fun trackShieldGuardSettingsContext(
        pkg: String,
        uiContext: ScreenUiContext,
        nowElapsed: Long
    ) {
        val stealthActive = container.preferences.getChildHideAppMode() != com.example.app.domain.model.HideAppMode.VISIBLE
        when (AntiTamperDetector.evaluateProtectedContextUpdate(pkg, uiContext.textsAndDescriptions, stealthActive)) {
            AntiTamperDetector.ProtectedContextUpdate.ARM -> lastShieldGuardContextElapsedMs = nowElapsed
            AntiTamperDetector.ProtectedContextUpdate.CLEAR -> lastShieldGuardContextElapsedMs = 0L
            AntiTamperDetector.ProtectedContextUpdate.KEEP -> Unit
        }
    }

    private fun handleParentTamperOnlyEvent(
        event: AccessibilityEvent,
        eventPkg: String,
        nowElapsed: Long
    ) {
        if (eventPkg == packageName) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                currentForegroundPackage = eventPkg
            }
            return
        }
        if (isSystemOverlayOrInputPackage(eventPkg)) return
        val prefs = container.preferences
        val isTamperOverlayShowing = container.policyEnforcementCoordinator.overlayLockManager.currentMode() ==
            com.example.app.service.monitor.LockOverlayMode.TAMPER_PIN_PROMPT
        if (isTamperOverlayShowing) {
            val activeTamperSurface = !prefs.isTamperBypassActive() &&
                AntiTamperDetector.isTamperSurfacePackage(eventPkg) &&
                !AntiTamperDetector.isLauncherPackage(eventPkg)
            if (!activeTamperSurface) return
        }

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                currentForegroundPackage = eventPkg
                if (AntiTamperDetector.isTamperSurfacePackage(eventPkg)) {
                    lastSettingsScanElapsedMs = 0L
                    val uiContext = extractCombinedUiContext(
                        event = event,
                        includeAllWindows = !AntiTamperDetector.isLauncherPackage(eventPkg),
                        isTamperSurface = true,
                        targetTamperPackage = eventPkg
                    )
                    trackShieldGuardSettingsContext(eventPkg, uiContext, nowElapsed)
                    checkAntiTamper(eventPkg, uiContext, nowElapsed)
                    if (!AntiTamperDetector.isLauncherPackage(eventPkg)) {
                        scheduleDelayedTamperRescan(eventPkg)
                    }
                } else {
                    lastShieldGuardContextElapsedMs = 0L
                }
            }

            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                val activePkg = currentForegroundPackage.ifBlank { eventPkg }
                val checkPkg = if (AntiTamperDetector.isLauncherPackage(eventPkg)) eventPkg else activePkg
                if (AntiTamperDetector.isLauncherPackage(checkPkg)) {
                    val stealthActive = prefs.getChildHideAppMode() != com.example.app.domain.model.HideAppMode.VISIBLE
                    val longPressedTexts = extractClickedNodeTexts(event)
                    if (AntiTamperDetector.isLauncherProtectedIconLongPress(
                            packageName = checkPkg,
                            clickedTexts = longPressedTexts,
                            isSetupComplete = prefs.isTamperGuardSetupActive(),
                            isTamperBypassActive = prefs.isTamperBypassActive(),
                            includeStealthAlias = stealthActive
                        )
                    ) {
                        lastShieldGuardContextElapsedMs = nowElapsed
                    } else if (longPressedTexts.isNotEmpty()) {
                        lastShieldGuardContextElapsedMs = 0L
                    }
                }
            }

            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                val activePkg = currentForegroundPackage.ifBlank { eventPkg }
                if (AntiTamperDetector.isTamperSurfacePackage(eventPkg) ||
                    AntiTamperDetector.isTamperSurfacePackage(activePkg)
                ) {
                    if (nowElapsed - lastSettingsScanElapsedMs < SETTINGS_SCAN_THROTTLE_MS) return
                    lastSettingsScanElapsedMs = nowElapsed
                    val checkPkg = if (AntiTamperDetector.isTamperSurfacePackage(eventPkg)) eventPkg else activePkg
                    val uiContext = extractCombinedUiContext(
                        event = event,
                        includeAllWindows = !AntiTamperDetector.isLauncherPackage(checkPkg),
                        isTamperSurface = true,
                        targetTamperPackage = checkPkg
                    )
                    trackShieldGuardSettingsContext(checkPkg, uiContext, nowElapsed)
                    checkAntiTamper(checkPkg, uiContext, nowElapsed)
                }
            }

            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val activePkg = currentForegroundPackage.ifBlank { eventPkg }
                if (AntiTamperDetector.isTamperSurfacePackage(eventPkg) ||
                    AntiTamperDetector.isTamperSurfacePackage(activePkg)
                ) {
                    val stealthActive = prefs.getChildHideAppMode() != com.example.app.domain.model.HideAppMode.VISIBLE
                    val clickedTexts = extractClickedNodeTexts(event)
                    val checkPkg = if (AntiTamperDetector.isTamperSurfacePackage(eventPkg)) eventPkg else activePkg
                    val uiContext = extractCombinedUiContext(
                        event = event,
                        includeAllWindows = !AntiTamperDetector.isLauncherPackage(checkPkg),
                        isTamperSurface = true,
                        targetTamperPackage = checkPkg
                    )
                    trackShieldGuardSettingsContext(checkPkg, uiContext, nowElapsed)
                    if (prefs.isTamperBypassActive()) {
                        if (AntiTamperDetector.isPostPinRemovalConfirmation(
                                packageName = checkPkg,
                                clickedTexts = clickedTexts,
                                screenTexts = uiContext.textsAndDescriptions,
                                isTamperBypassActive = true,
                                lastShieldGuardContextElapsedMs = lastShieldGuardContextElapsedMs,
                                nowElapsedMs = nowElapsed,
                                includeStealthAlias = stealthActive
                            )
                        ) {
                            triggerParentUninstallChildDisconnect(prefs, nowElapsed)
                        }
                    }
                    if (AntiTamperDetector.isLauncherTamperActionClick(
                            packageName = eventPkg,
                            clickedTexts = clickedTexts,
                            isSetupComplete = prefs.isTamperGuardSetupActive(),
                            isTamperBypassActive = prefs.isTamperBypassActive(),
                            lastShieldGuardContextElapsedMs = lastShieldGuardContextElapsedMs,
                            nowElapsedMs = nowElapsed,
                            includeStealthAlias = stealthActive
                        )
                    ) {
                        triggerAntiTamperPrompt(
                            pkg = eventPkg,
                            actionLabel = "app uninstall",
                            nowElapsed = nowElapsed
                        )
                    } else {
                        checkAntiTamper(checkPkg, uiContext, nowElapsed)
                    }
                }
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                val activePkg = currentForegroundPackage.ifBlank { eventPkg }
                if (AntiTamperDetector.isTamperSurfacePackage(eventPkg) ||
                    AntiTamperDetector.isTamperSurfacePackage(activePkg)
                ) {
                    if (nowElapsed - lastSettingsScanElapsedMs < SETTINGS_SCAN_THROTTLE_MS) return
                    lastSettingsScanElapsedMs = nowElapsed
                    val checkPkg = if (AntiTamperDetector.isTamperSurfacePackage(eventPkg)) eventPkg else activePkg
                    val uiContext = extractCombinedUiContext(
                        event = event,
                        includeAllWindows = !AntiTamperDetector.isLauncherPackage(checkPkg),
                        isTamperSurface = true,
                        targetTamperPackage = checkPkg
                    )
                    trackShieldGuardSettingsContext(checkPkg, uiContext, nowElapsed)
                    checkAntiTamper(checkPkg, uiContext, nowElapsed)
                }
            }

            else -> Unit
        }
    }

    private fun checkAntiTamper(
        pkg: String,
        uiContext: ScreenUiContext,
        nowElapsed: Long
    ) {
        val prefs = container.preferences
        if (prefs.isPersonalUse() && AntiTamperDetector.isSettingsOrInstallerPackage(pkg) &&
            uiContext.textsAndDescriptions.any { it.trim() == DeviceAdminHelper.PERSONAL_ACTIVATION_EXPLANATION } &&
            uiContext.textsAndDescriptions.none {
                val label = it.trim().lowercase(java.util.Locale.ROOT)
                label.contains("deactivate") || label.contains("want to uninstall") ||
                    label == "uninstall?" || label.contains("uninstall shieldguard")
            }
        ) return
        val isChildRole = prefs.getRole() == AppRole.CHILD &&
            prefs.isChildPaired() &&
            prefs.isChildSetupComplete()
        val stealthActive = prefs.getChildHideAppMode() != com.example.app.domain.model.HideAppMode.VISIBLE
        val isTamper = AntiTamperDetector.isTamperAttempt(
            packageName = pkg,
            screenTexts = uiContext.textsAndDescriptions,
            isSetupComplete = prefs.isTamperGuardSetupActive(),
            isTamperBypassActive = prefs.isTamperBypassActive(),
            lastShieldGuardContextElapsedMs = lastShieldGuardContextElapsedMs,
            nowElapsedMs = nowElapsed,
            restrictDeviceSettings = isChildRole,
            includeStealthAlias = stealthActive
        )
        if (isTamper) {
            val actionLabel = AntiTamperDetector.describeTamperAction(uiContext.textsAndDescriptions)
            triggerAntiTamperPrompt(pkg, actionLabel, nowElapsed)
            return
        }
        checkAntiBypass(pkg, uiContext, nowElapsed)
    }

    private fun checkAntiBypass(
        pkg: String,
        uiContext: ScreenUiContext,
        nowElapsed: Long
    ) {
        val prefs = container.preferences
        if (!prefs.isLocalProtectionDevice() ||
            !prefs.isChildSetupComplete() ||
            !prefs.isProtectionEnabled() ||
            !prefs.isAntiBypassGuardEnabled() ||
            prefs.isTamperBypassActive()
        ) {
            return
        }
        val appLabel = container.usageStatsCollector.resolveAppLabel(pkg)
        val bypass = AntiBypassDetector.evaluate(
            packageName = pkg,
            uiContext = uiContext,
            antiBypassGuardEnabled = true,
            isSetupComplete = true,
            isTamperBypassActive = false,
            appLabel = appLabel
        )
        if (!bypass.blocked) return
        if (AntiTamperDetector.isPlayStorePackage(pkg)) {
            softBlockPlayStorePage(bypass, nowElapsed)
        } else {
            triggerAntiTamperPrompt(pkg, bypass.actionLabel, nowElapsed)
        }
    }

    /**
     * Takes the user off a VPN / cloner page but leaves them in the Play Store: clears the search
     * text, else steps back one page, else restarts the store on its home page.
     */
    private fun softBlockPlayStorePage(bypass: BypassAttemptDecision, nowElapsed: Long) {
        if (nowElapsed - lastStoreSoftBlockElapsedMs < STORE_SOFT_BLOCK_INTERVAL_MS) return
        val cleared = clearBypassStoreQuery()
        // While typing, the suggestions underneath can mention anything; wait for the actual search.
        if (!cleared && isKeyboardVisible()) return
        storeSoftBlockStreak = if (nowElapsed - lastStoreSoftBlockElapsedMs < 6_000L) storeSoftBlockStreak + 1 else 1
        lastStoreSoftBlockElapsedMs = nowElapsed
        if (!cleared) {
            val restarted = storeSoftBlockStreak >= 3 && openAppFresh("com.android.vending")
            if (restarted) storeSoftBlockStreak = 0 else performGlobalAction(GLOBAL_ACTION_BACK)
        }
        Toast.makeText(
            applicationContext,
            "VPN and app cloners are blocked. Search for something else.",
            Toast.LENGTH_SHORT
        ).show()
        pushTamperAlert(
            title = "Play Store: ${bypass.actionLabel.replaceFirstChar { it.uppercase() }}",
            detail = bypass.detail,
            nowElapsed = nowElapsed
        )
    }

    private fun clearBypassStoreQuery(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (!AntiTamperDetector.isPlayStorePackage(root.packageName?.toString())) return false
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!field.isEditable || !AntiBypassDetector.isBypassAppSearchOrTitle(field.text?.toString().orEmpty())) return false
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
        }
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun isKeyboardVisible(): Boolean =
        runCatching { windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } }.getOrDefault(false)

    /** Reopens [pkg] on its first screen, dropping whatever page it was on. */
    private fun openAppFresh(pkg: String): Boolean = runCatching {
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return false
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        true
    }.getOrDefault(false)

    /** Swaps a blocked page for a clean start page inside the same app. */
    private fun leaveBlockedBrowserPage(pkg: String): Boolean {
        if (pkg == "com.google.android.googlequicksearchbox") return openAppFresh(pkg)
        return runCatching {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(BrowserGuardDetector.SAFE_START_URL)).apply {
                    setPackage(pkg)
                    // Browsers reuse one tab per calling app, so repeated blocks do not pile up tabs.
                    putExtra(Browser.EXTRA_APPLICATION_ID, packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        }.getOrDefault(false) || openAppFresh(pkg)
    }

    private fun scheduleDelayedTamperRescan(targetPkg: String) {
        if (!AntiTamperDetector.isSettingsOrInstallerPackage(targetPkg) &&
            !AntiTamperDetector.isPlayStorePackage(targetPkg)
        ) {
            return
        }
        pendingTamperRescanRunnable?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingTamperRescanRunnable = null
            val activeRoot = rootInActiveWindow ?: return@Runnable
            val rootPkg = activeRoot.packageName?.toString()?.takeIf { it.isNotBlank() } ?: targetPkg
            if (!AntiTamperDetector.isTamperSurfacePackage(rootPkg)) return@Runnable
            val nowElapsed = SystemClock.elapsedRealtime()
            val uiContext = extractWindowHierarchyUiContext(
                activeRoot = activeRoot,
                isTamperSurface = true,
                includeAllWindows = !AntiTamperDetector.isLauncherPackage(rootPkg),
                targetTamperPackage = rootPkg
            )
            trackShieldGuardSettingsContext(rootPkg, uiContext, nowElapsed)
            checkAntiTamper(rootPkg, uiContext, nowElapsed)
        }
        pendingTamperRescanRunnable = task
        mainHandler.postDelayed(task, 140L)
    }

    private fun triggerAntiTamperPrompt(
        pkg: String,
        actionLabel: String,
        nowElapsed: Long
    ) {
        val prefs = container.preferences
        if (nowElapsed - lastTamperActionElapsedMs < 900L) return
        lastTamperActionElapsedMs = nowElapsed

        mainHandler.post {
            // Dismiss any system confirmation modal ("Delete app data?" / "Uninstall?") immediately.
            performGlobalAction(GLOBAL_ACTION_BACK)
            performGlobalAction(GLOBAL_ACTION_HOME)

            val overlayMgr = container.policyEnforcementCoordinator.overlayLockManager
            val hasOverlay = Settings.canDrawOverlays(applicationContext)
            if (hasOverlay) {
                val pinLabel = if (prefs.isPersonalUse()) "Personal PIN" else "Parent PIN"
                overlayMgr.showTamperPinPrompt(
                    actionLabel = actionLabel,
                    pinLabel = pinLabel,
                    onReturnHome = {
                        performGlobalAction(GLOBAL_ACTION_HOME)
                    },
                    onPinVerified = {
                        prefs.grantTamperBypass(TAMPER_UNLOCK_DURATION_MS)
                        lastShieldGuardContextElapsedMs = SystemClock.elapsedRealtime()
                        Toast.makeText(
                            applicationContext,
                            "$pinLabel verified — unlocked for 3 minutes",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                )
            }

            // Guarantee PIN lock via full-screen Activity whenever Overlay permission is missing
            // or Android 12+ HIDE_NON_SYSTEM_OVERLAY_WINDOWS / OEM blockers keep Settings in front.
            mainHandler.postDelayed({
                if (prefs.isTamperBypassActive()) return@postDelayed
                val overlayVisible = hasOverlay &&
                    overlayMgr.currentMode() == com.example.app.service.monitor.LockOverlayMode.TAMPER_PIN_PROMPT &&
                    overlayMgr.isOverlayAttached()
                val fgPkg = currentForegroundPackage
                val sensitiveScreenStillForeground =
                    AntiTamperDetector.isSettingsOrInstallerPackage(fgPkg) ||
                        AntiTamperDetector.isPlayStorePackage(fgPkg) ||
                        (prefs.isProtectionEnabled() &&
                            prefs.isAntiBypassGuardEnabled() &&
                            AntiBypassDetector.isBypassAppPackage(
                                fgPkg,
                                container.usageStatsCollector.resolveAppLabel(fgPkg)
                            ))
                if (!overlayVisible || sensitiveScreenStillForeground) {
                    overlayMgr.hideOverlay()
                    com.example.app.service.monitor.TamperPinActivity.launch(applicationContext, actionLabel)
                }
            }, if (hasOverlay) 180L else 40L)
        }

        pushTamperAlert(
            title = "PIN Required: ${actionLabel.replaceFirstChar { it.uppercase() }}",
            detail = "Blocked $actionLabel attempt until Parent PIN verification ($pkg)",
            nowElapsed = nowElapsed
        )
    }

    private fun pushTamperAlert(title: String, detail: String, nowElapsed: Long) {
        val prefs = container.preferences
        if (prefs.getRole() != AppRole.CHILD || !prefs.isChildPaired()) return
        if (nowElapsed - lastTamperAlertElapsedMs < TAMPER_ALERT_COOLDOWN_MS) return
        lastTamperAlertElapsedMs = nowElapsed

        val childId = prefs.getOrCreateChildDeviceId()
        serviceScope.launch {
            container.firebaseRepository.pushSecurityAlert(
                childDeviceId = childId,
                alert = SecurityAlert(
                    type = SecurityAlertType.TAMPER_ATTEMPT,
                    title = title,
                    detail = detail,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    private fun triggerChildRemovalUnlink(
        prefs: AppPreferences,
        nowElapsed: Long
    ) {
        if (prefs.getRole() != AppRole.CHILD || !prefs.isChildPaired()) return
        if (nowElapsed - lastChildRemovalUnlinkElapsedMs < 8_000L) return
        lastChildRemovalUnlinkElapsedMs = nowElapsed
        serviceScope.launch(Dispatchers.IO) {
            container.childUnlinkManager.unlinkLocally(
                deleteRemoteDocument = true,
                reason = "child_uninstall"
            )
        }
    }

    private fun triggerParentUninstallChildDisconnect(
        prefs: AppPreferences,
        nowElapsed: Long
    ) {
        if (prefs.getRole() == AppRole.CHILD || prefs.isPersonalUse()) return
        val parentId = prefs.getParentId()
        if (parentId.isBlank()) return
        if (nowElapsed - lastParentAutoUnlinkElapsedMs < 8_000L) return
        lastParentAutoUnlinkElapsedMs = nowElapsed
        serviceScope.launch(Dispatchers.IO) {
            container.firebaseRepository.unlinkAllDevicesForParent(
                parentId = parentId,
                presenceManager = container.presenceManager
            )
        }
    }

    private fun extractClickedNodeTexts(event: AccessibilityEvent): List<String> {
        val direct = extractEventTexts(event)
        if (direct.isNotEmpty()) return direct
        val source = runCatching { event.source }.getOrNull() ?: return emptyList()
        val viewIds = ArrayList<String>(4)
        val texts = ArrayList<String>(4)
        val classes = ArrayList<String>(4)
        val inputs = ArrayList<String>(4)
        collectTree(
            root = source,
            viewIds = viewIds,
            texts = texts,
            classes = classes,
            inputs = inputs,
            maxNodes = 4,
            maxDepth = 2,
            recycleRoot = true
        )
        return texts
    }

    private fun handlePowerMenuGuardEvent(
        event: AccessibilityEvent,
        pkg: String,
        nowElapsed: Long
    ) {
        val prefs = container.preferences
        if (!prefs.isChildSetupComplete() ||
            !prefs.isBlockPowerMenuEnabled() ||
            prefs.isTamperBypassActive()
        ) {
            return
        }

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_VIEW_CLICKED -> Unit

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                if (nowElapsed - lastPowerMenuScanElapsedMs < POWER_MENU_SCAN_THROTTLE_MS) return
            }

            else -> return
        }
        lastPowerMenuScanElapsedMs = nowElapsed

        val uiContext = extractPowerMenuOnlyContext(event, pkg)
        val isPowerTamper = AntiTamperDetector.isPowerMenuTamperAttempt(
            packageName = pkg,
            screenTexts = uiContext.textsAndDescriptions,
            viewIds = uiContext.viewIds,
            classNames = uiContext.classNames,
            isSetupComplete = prefs.isChildSetupComplete(),
            isTamperBypassActive = prefs.isTamperBypassActive(),
            blockPowerMenuEnabled = prefs.isBlockPowerMenuEnabled()
        )
        if (!isPowerTamper) return
        if (nowElapsed - lastPowerMenuActionElapsedMs < 1_200L) return
        lastPowerMenuActionElapsedMs = nowElapsed

        mainHandler.post {
            performGlobalAction(GLOBAL_ACTION_BACK)
            if (container.policyEnforcementCoordinator.overlayLockManager.isMandatoryLockActive()) {
                return@post
            }
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            val lockedOnKeyguard = km?.isKeyguardLocked == true
            if (!lockedOnKeyguard && Settings.canDrawOverlays(applicationContext)) {
                val pinLabel = if (prefs.isPersonalUse()) "Personal PIN" else "Parent PIN"
                container.policyEnforcementCoordinator.overlayLockManager.showTamperPinPrompt(
                    actionLabel = "power off / restart menu",
                    pinLabel = pinLabel,
                    onReturnHome = {
                        performGlobalAction(GLOBAL_ACTION_HOME)
                    },
                    onPinVerified = {
                        prefs.grantTamperBypass(TAMPER_UNLOCK_DURATION_MS)
                        lastShieldGuardContextElapsedMs = SystemClock.elapsedRealtime()
                        Toast.makeText(
                            applicationContext,
                            "$pinLabel verified — Power menu unlocked for 3 minutes",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                )
            }
        }

        if (nowElapsed - lastTamperAlertElapsedMs < TAMPER_ALERT_COOLDOWN_MS) return
        lastTamperAlertElapsedMs = nowElapsed

        val childId = prefs.getOrCreateChildDeviceId()
        serviceScope.launch {
            container.firebaseRepository.pushSecurityAlert(
                childDeviceId = childId,
                alert = SecurityAlert(
                    type = SecurityAlertType.TAMPER_ATTEMPT,
                    title = "Blocked Power Off / Restart Menu",
                    detail = "Intercepted on-screen Restart/Power menu and requested Parent PIN ($pkg)",
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    private fun checkReelsLimitReachedAsync(sourcePkg: String = "") {
        serviceScope.launch {
            val snapshot = loadActiveLocalPolicySnapshot() ?: return@launch
            val policy = snapshot.policy
            val now = System.currentTimeMillis()
            if (container.preferences.isContentOverrideActive()) return@launch
            val canonicalSource = sourcePkg.takeIf { it.isNotBlank() }
                ?.let(SocialAppCatalog::canonicalPackageFor)
                .orEmpty()
            val canonicalFg = currentForegroundPackage.takeIf { it.isNotBlank() }
                ?.let(SocialAppCatalog::canonicalPackageFor)
                .orEmpty()
            if (canonicalSource.isNotBlank() &&
                canonicalFg.isNotBlank() &&
                canonicalFg != canonicalSource &&
                !isPackageInForegroundOrWindow(sourcePkg)
            ) {
                return@launch
            }

            val today = snapshot.usageDao.getByDate(AppPreferences.todayDateKey(now))
            val totalCount = today?.dailyReelsCount ?: 0
            val perAppMap = today?.perAppReelsMap().orEmpty()
            val checkPkg = sourcePkg.ifBlank { currentForegroundPackage }
            if (policy.isReelsLimitExceededForApp(checkPkg, totalCount, perAppMap, now)) {
                val (effectiveLimit, effectiveCount) = policy.resolvedReelsLimitAndCount(
                    checkPkg,
                    totalCount,
                    perAppMap,
                    now
                )
                enforceReelsLimitExceeded(policy.childDeviceId, effectiveLimit, effectiveCount, checkPkg)
                return@launch
            }

            val activeSalah = policy.activeSalahPause(now)
            if (activeSalah != null && checkPkg.isNotBlank()) {
                enforceSalahFocusPause(checkPkg, activeSalah, now)
                return@launch
            }

            if (policy.isMindfulBreakActive(now)) {
                enforceMindfulBreak(policy.mindfulBreakUntilMs)
            }
        }
    }

    private fun recordReelWatchedAndEnforce(sourcePkg: String, nowElapsed: Long) {
        if (SocialAppCatalog.canonicalPackageFor(sourcePkg) == ChildDevicePolicy.YOUTUBE_PACKAGE) {
            studySessionState.onShortAdvanced()
        }
        val prefs = container.preferences
        val role = prefs.getRole()
        val database = container.database
        val policyDao = database.policyDao()
        val usageDao = database.dailyUsageDao()
        serviceScope.launch {
            reelsCountMutex.withLock {
                val now = System.currentTimeMillis()
                val dateKey = AppPreferences.todayDateKey(now)
                val policy = policyDao.getPolicy()?.toDomain()
                if (prefs.getRole() != role) return@withLock
                val canCount = if (role == AppRole.PERSONAL) {
                    prefs.isChildSetupComplete() && prefs.isProtectionEnabled() &&
                        policy?.parentId == "personal" && policy.isEffectiveProtectionOn()
                } else {
                    ChildTelemetryGate.shouldStreamTelemetry(
                        role = role,
                        isChildPaired = prefs.isChildPaired(),
                        isChildSetupComplete = prefs.isChildSetupComplete(),
                        isProtectionEnabled = prefs.isProtectionEnabled(),
                        policyProtectionEnabled = policy?.protectionEnabled
                    )
                }
                if (!canCount) return@withLock
                val canonicalPkg = SocialAppCatalog.canonicalPackageFor(sourcePkg)
                val existingUsage = usageDao.getByDate(dateKey)
                if (prefs.getRole() != role || !prefs.isProtectionEnabled()) return@withLock
                val overrideActive = prefs.isContentOverrideActive()
                if (policy != null && !overrideActive && existingUsage != null) {
                    val prevPerApp = existingUsage.perAppReelsMap()
                    if (policy.isReelsLimitExceededForApp(canonicalPkg, existingUsage.dailyReelsCount, prevPerApp, now)) {
                        val (effectiveLimit, rawCount) = policy.resolvedReelsLimitAndCount(
                            canonicalPkg,
                            existingUsage.dailyReelsCount,
                            prevPerApp,
                            now
                        )
                        val effectiveCount = rawCount.coerceAtMost(effectiveLimit.coerceAtLeast(1))
                        enforceReelsLimitExceeded(policy.childDeviceId, effectiveLimit, effectiveCount, canonicalPkg)
                        return@withLock
                    }
                }

                var updated = usageDao.incrementReelsCount(
                    date = dateKey,
                    nowMs = now,
                    sourcePackage = canonicalPkg
                )
                if (prefs.getRole() != role || !prefs.isProtectionEnabled()) return@withLock
                val childId = prefs.getOrCreateChildDeviceId()
                var forceRemoteSync = false

                if (policy != null && !overrideActive) {
                    val perAppMap = updated.perAppReelsMap()
                    val exceeded = policy.isReelsLimitExceededForApp(canonicalPkg, updated.dailyReelsCount, perAppMap, now)
                    val (effectiveLimit, effectiveCount) = policy.resolvedReelsLimitAndCount(
                        canonicalPkg,
                        updated.dailyReelsCount,
                        perAppMap,
                        now
                    )
                    val appLabel = container.usageStatsCollector.resolveAppLabel(canonicalPkg)

                    if (exceeded) {
                        forceRemoteSync = true
                        val displayCount = if (effectiveLimit > 0) effectiveCount.coerceAtMost(effectiveLimit) else effectiveCount
                        enforceReelsLimitExceeded(policy.childDeviceId, effectiveLimit, displayCount, canonicalPkg)
                        val shouldSendLimitAlert = synchronized(reelsAlertLock) {
                            if (lastReelsLimitAlertDate != "$dateKey:$canonicalPkg") {
                                lastReelsLimitAlertDate = "$dateKey:$canonicalPkg"
                                true
                            } else {
                                false
                            }
                        }
                        if (shouldSendLimitAlert && container.preferences.isLocalProtectionDevice()) {
                            val isCustom = policy.customReelsLimitForPackage(canonicalPkg) != null
                            container.firebaseRepository.pushSecurityAlert(
                                childDeviceId = childId,
                                alert = SecurityAlert(
                                    type = SecurityAlertType.REELS_LIMIT_REACHED,
                                    title = if (isCustom) "$appLabel Reels Limit Reached" else "Daily Reels Limit Reached",
                                    detail = if (isCustom) {
                                        "Reached $appLabel limit of $effectiveLimit Reels"
                                    } else {
                                        "Reached daily allowance of $effectiveLimit Reels"
                                    },
                                    timestamp = now
                                )
                            )
                        }
                    } else if (policy.doomscrollGuardEnabled &&
                        reelsDetector.checkAndTriggerDoomscrollBurst(nowElapsed, policy.doomscrollReelsThreshold)
                    ) {
                        forceRemoteSync = true
                        val breakUntil = now + MINDFUL_BREAK_DURATION_MS
                        policyDao.updateMindfulBreak(breakUntil, now)
                        updated = usageDao.incrementDoomscrollBursts(dateKey, now)
                        if (prefs.getRole() != role || !prefs.isProtectionEnabled()) return@withLock
                        enforceMindfulBreak(breakUntil)
                        if (container.preferences.isLocalProtectionDevice()) {
                            container.firebaseRepository.pushSecurityAlert(
                                childDeviceId = childId,
                                alert = SecurityAlert(
                                    type = SecurityAlertType.DOOMSCROLL_BURST,
                                    title = "Doomscrolling Cool-Down",
                                    detail = "Triggered a 5-minute break after ${policy.doomscrollReelsThreshold} Reels in 10 minutes",
                                    timestamp = now
                                )
                            )
                        }
                    }
                }

                if (role == AppRole.CHILD && ChildTelemetryGate.shouldStreamTelemetry(
                        role = container.preferences.getRole(),
                        isChildPaired = container.preferences.isChildPaired(),
                        isChildSetupComplete = container.preferences.isChildSetupComplete(),
                        isProtectionEnabled = container.preferences.isProtectionEnabled(),
                        policyProtectionEnabled = policy?.protectionEnabled
                    )
                ) {
                    if (forceRemoteSync || nowElapsed - lastReelRemoteSyncElapsedMs >= 1_000L) {
                        lastReelRemoteSyncElapsedMs = nowElapsed
                        trailingReelSyncJob?.cancel()
                        val activeAppName = container.usageStatsCollector.resolveAppLabel(canonicalPkg)
                        container.firebaseRepository.pushChildTelemetry(
                            childDeviceId = childId,
                            dateKey = dateKey,
                            dailyUsage = updated,
                            reelsLimit = policy?.reelsLimit ?: 0,
                            batteryLevel = -1,
                            isCharging = false,
                            activeAppPackage = canonicalPkg,
                            activeAppName = activeAppName,
                            includeAppUsageMaps = false
                        )
                    } else {
                        scheduleTrailingReelSync(childId, dateKey, canonicalPkg, policy?.reelsLimit ?: 0)
                    }
                }
            }
        }
    }

    private fun scheduleTrailingReelSync(
        childId: String,
        dateKey: String,
        activePackage: String,
        reelsLimit: Int
    ) {
        trailingReelSyncJob?.cancel()
        trailingReelSyncJob = serviceScope.launch {
            delay(1_500L)
            val policy = container.policyDao.getPolicy()?.toDomain()
            if (!ChildTelemetryGate.shouldStreamTelemetry(
                    role = container.preferences.getRole(),
                    isChildPaired = container.preferences.getRole() == AppRole.CHILD && container.preferences.isChildPaired(),
                    isChildSetupComplete = container.preferences.isChildSetupComplete(),
                    isProtectionEnabled = container.preferences.isProtectionEnabled(),
                    policyProtectionEnabled = policy?.protectionEnabled
                )
            ) {
                return@launch
            }
            val latest = container.dailyUsageDao.getByDate(dateKey) ?: return@launch
            lastReelRemoteSyncElapsedMs = SystemClock.elapsedRealtime()
            val appName = container.usageStatsCollector.resolveAppLabel(activePackage)
            container.firebaseRepository.pushChildTelemetry(
                childDeviceId = childId,
                dateKey = dateKey,
                dailyUsage = latest,
                reelsLimit = reelsLimit,
                batteryLevel = -1,
                isCharging = false,
                activeAppPackage = activePackage,
                activeAppName = appName,
                includeAppUsageMaps = false
            )
        }
    }

    private fun enforceReelsLimitExceeded(
        childDeviceId: String,
        reelsLimit: Int,
        currentCount: Int,
        sourcePackage: String = ""
    ) {
        val canonicalPkg = if (sourcePackage.isNotBlank()) {
            SocialAppCatalog.canonicalPackageFor(sourcePackage)
        } else {
            ""
        }
        val expectedKey = canonicalPkg.ifBlank {
            com.example.app.service.monitor.LockOverlayMode.REELS_LIMIT_REACHED.name
        }
        mainHandler.post {
            val prefs = container.preferences
            val lockManager = container.policyEnforcementCoordinator.overlayLockManager
            if (!prefs.isProtectionEnabled() ||
                prefs.isContentOverrideActive() ||
                lockManager.isMandatoryLockActive()
            ) {
                return@post
            }
            val alreadyShowingThisReelsLock = lockManager.isShowing() &&
                lockManager.currentMode() == com.example.app.service.monitor.LockOverlayMode.REELS_LIMIT_REACHED &&
                lockManager.currentTargetKey() == expectedKey
            val canActivelyEvict = canonicalPkg.isNotBlank() && isPackageInForegroundOrWindow(canonicalPkg)
            if (!canActivelyEvict && !alreadyShowingThisReelsLock) {
                return@post
            }
            if (alreadyShowingThisReelsLock) {
                return@post
            }
            if (canActivelyEvict) {
                stopMediaAndExitToHome(targetPackage = canonicalPkg, sendBackFirst = true)
            }
            lockManager.showReelsLimitReached(
                reelsLimit = reelsLimit,
                dailyCount = currentCount,
                targetPackage = canonicalPkg,
                onReturnHome = {
                    lastEvictionElapsedMs = 0L
                    stopMediaAndExitToHome(
                        targetPackage = canonicalPkg,
                        sendBackFirst = false,
                        bypassCooldown = true
                    )
                },
                onRequestBonusReels = { customAmount, customReason ->
                    container.policyEnforcementCoordinator.requestCustomExtension(
                        childDeviceId = childDeviceId,
                        requestType = com.example.app.domain.model.BonusRequestType.REELS_EXTENSION,
                        requestedReels = customAmount,
                        requestedMinutes = 0,
                        reason = customReason.ifBlank { "Completed $currentCount/$reelsLimit Reels" },
                        targetPackage = canonicalPkg
                    )
                },
                onParentOverride = {
                    container.policyEnforcementCoordinator.grantShortOverrideBypass()
                }
            )
        }
    }

    private val audioFocusLock = Any()
    @Volatile
    private var activeAudioFocusRequest: Any? = null
    @Volatile
    private var activeAudioFocusListener: AudioManager.OnAudioFocusChangeListener? = null
    @Volatile
    private var lastPipEvictElapsedMs: Long = 0L
    private var abandonAudioFocusRunnable: Runnable? = null

    private fun abandonPendingAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val reqToAbandon: Any?
        val listenerToAbandon: AudioManager.OnAudioFocusChangeListener?
        synchronized(audioFocusLock) {
            abandonAudioFocusRunnable?.let { mainHandler.removeCallbacks(it) }
            abandonAudioFocusRunnable = null
            reqToAbandon = activeAudioFocusRequest
            activeAudioFocusRequest = null
            listenerToAbandon = activeAudioFocusListener
            activeAudioFocusListener = null
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && reqToAbandon is AudioFocusRequest) {
            runCatching { am.abandonAudioFocusRequest(reqToAbandon) }
        } else if (listenerToAbandon != null) {
            @Suppress("DEPRECATION")
            runCatching { am.abandonAudioFocus(listenerToAbandon) }
        }
    }

    private fun stopActiveMediaPlayback() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val now = SystemClock.uptimeMillis()
        runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_STOP, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_STOP, 0))
        }
        abandonPendingAudioFocus()
        // A transient request would hand focus back when it ends, and the blocked app would resume.
        val listener = AudioManager.OnAudioFocusChangeListener {}
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(listener)
                .build()
            synchronized(audioFocusLock) {
                activeAudioFocusRequest = req
                activeAudioFocusListener = listener
            }
            runCatching { am.requestAudioFocus(req) }
        } else {
            synchronized(audioFocusLock) {
                activeAudioFocusListener = listener
            }
            @Suppress("DEPRECATION")
            runCatching {
                am.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
        }
        val abandonRunnable = Runnable { abandonPendingAudioFocus() }
        synchronized(audioFocusLock) {
            abandonAudioFocusRunnable = abandonRunnable
        }
        mainHandler.postDelayed(abandonRunnable, 900L)
    }

    private fun stopMediaAndExitToHome(
        targetPackage: String,
        sendBackFirst: Boolean,
        bypassCooldown: Boolean = false
    ) {
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!bypassCooldown &&
            targetPackage.isNotBlank() &&
            lastEvictedPkg == targetPackage &&
            nowElapsed - lastEvictionElapsedMs < 1_000L
        ) {
            return
        }
        if (!bypassCooldown) {
            lastEvictedPkg = targetPackage
            lastEvictionElapsedMs = nowElapsed
        }
        stopActiveMediaPlayback()
        val executeExit = {
            if (sendBackFirst) {
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
            serviceScope.launch {
                if (sendBackFirst) delay(85L)
                mainHandler.post {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                }
                if (targetPackage.isNotBlank()) {
                    delay(200L)
                    mainHandler.post { dismissPipWindowsForPackages(setOf(targetPackage)) }
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            executeExit()
        } else {
            mainHandler.post { executeExit() }
        }
    }

    private fun handlePipControlInteractionAsync(nowElapsed: Long, explicitPkg: String = "") {
        serviceScope.launch {
            val policy = container.policyDao.getPolicy()?.toDomain() ?: return@launch
            if (!policy.protectionEnabled || container.preferences.isContentOverrideActive()) return@launch
            val now = System.currentTimeMillis()
            val today = container.dailyUsageDao.getByDate(AppPreferences.todayDateKey(now))
            val totalReels = today?.dailyReelsCount ?: 0
            val perAppMap = today?.perAppReelsMap().orEmpty()
            val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
            val blockedSet = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, now)

            mainHandler.post {
                val offendingPkg = findOffendingPipPackage(blockedSet, policy, totalReels, perAppMap, explicitPkg)
                if (offendingPkg.isNotBlank()) {
                    stopActiveMediaPlayback()
                    dismissPipWindowsForPackages(setOf(offendingPkg))
                    if (offendingPkg in blockedSet && !container.policyEnforcementCoordinator.overlayLockManager.isShowing()) {
                        val appName = container.usageStatsCollector.resolveAppLabel(offendingPkg)
                        container.policyEnforcementCoordinator.overlayLockManager.showAppBlocked(
                            appName = appName,
                            targetPackage = offendingPkg,
                            studyModeActive = policy.studyModeEnabled || scheduleState.isStudyModeActive,
                            onReturnHome = { stopMediaAndExitToHome(offendingPkg, sendBackFirst = false) },
                            onRequestBonusReels = { customAmount, customReason ->
                                container.policyEnforcementCoordinator.requestCustomExtension(
                                    childDeviceId = policy.childDeviceId,
                                    requestType = com.example.app.domain.model.BonusRequestType.APP_ACCESS_MINUTES,
                                    requestedReels = 0,
                                    requestedMinutes = customAmount,
                                    reason = customReason.ifBlank { "Requested +$customAmount min access to $appName" },
                                    targetPackage = offendingPkg
                                )
                            },
                            onParentOverride = { container.policyEnforcementCoordinator.grantShortOverrideBypass() }
                        )
                    } else if (nowElapsed > 0L &&
                        explicitPkg.isNotBlank() &&
                        !container.policyEnforcementCoordinator.overlayLockManager.isShowing()
                    ) {
                        val (effLimit, effCount) = policy.resolvedReelsLimitAndCount(
                            offendingPkg,
                            totalReels,
                            perAppMap,
                            now
                        )
                        enforceReelsLimitExceeded(policy.childDeviceId, effLimit, effCount, offendingPkg)
                    }
                }
            }
        }
    }

    private suspend fun evictBlockedPipIfOpen(policy: com.example.app.domain.model.ChildDevicePolicy, now: Long) {
        if (container.preferences.isContentOverrideActive()) return
        val today = container.dailyUsageDao.getByDate(AppPreferences.todayDateKey(now))
        val totalReels = today?.dailyReelsCount ?: 0
        val perAppMap = today?.perAppReelsMap().orEmpty()
        val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
        val blockedSet = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, now)

        mainHandler.post {
            val offendingPkg = findOffendingPipPackage(blockedSet, policy, totalReels, perAppMap)
            if (offendingPkg.isNotBlank()) {
                val nowElapsed = SystemClock.elapsedRealtime()
                if (nowElapsed - lastPipEvictElapsedMs >= 2_000L) {
                    lastPipEvictElapsedMs = nowElapsed
                    stopActiveMediaPlayback()
                }
                dismissPipWindowsForPackages(setOf(offendingPkg))
            }
        }
    }

    private fun isMiniFloatingPipWindow(win: AccessibilityWindowInfo): Boolean {
        if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return win.isInPictureInPictureMode
        }
        if (win.isFocused || win.isActive) return false
        val bounds = Rect()
        win.getBoundsInScreen(bounds)
        val metrics = resources.displayMetrics
        val sw = metrics.widthPixels.coerceAtLeast(1)
        val sh = metrics.heightPixels.coerceAtLeast(1)
        val isCompactPipSize = bounds.width() in (sw * 0.18f).toInt()..(sw * 0.65f).toInt() &&
            bounds.height() in (sh * 0.08f).toInt()..(sh * 0.36f).toInt()
        val isNotSystemBar = !(bounds.top == 0 && bounds.height() < (sh * 0.12f).toInt()) &&
            !(bounds.bottom >= (sh * 0.92f).toInt() && bounds.width() >= (sw * 0.80f).toInt())
        return isCompactPipSize && isNotSystemBar
    }

    private fun findOffendingPipPackage(
        blockedSet: Set<String>,
        policy: com.example.app.domain.model.ChildDevicePolicy,
        totalReels: Int,
        perAppMap: Map<String, Int>,
        fallbackPkg: String = ""
    ): String {
        val appWindows = runCatching { windows }.getOrNull().orEmpty()
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        var found = ""
        for (win in appWindows) {
            if (!isMiniFloatingPipWindow(win)) continue
            val root = win.root ?: continue
            val winPkg = root.packageName?.toString().orEmpty()
            if (shouldRecycle) {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
            if (winPkg.isBlank() || winPkg == packageName) continue
            val canonical = SocialAppCatalog.canonicalPackageFor(winPkg)
            val isBlocked = winPkg in blockedSet || canonical in blockedSet
            val isReelsExhausted = SocialAppCatalog.isShortFormCapablePackage(canonical) &&
                policy.isReelsLimitExceededForApp(canonical, totalReels, perAppMap)
            if (isBlocked || isReelsExhausted) {
                found = canonical
                break
            }
        }
        if (found.isBlank() && fallbackPkg.isNotBlank() && appWindows.any { isMiniFloatingPipWindow(it) }) {
            val canonical = SocialAppCatalog.canonicalPackageFor(fallbackPkg)
            val isBlocked = fallbackPkg in blockedSet || canonical in blockedSet
            val isReelsExhausted = SocialAppCatalog.isShortFormCapablePackage(canonical) &&
                policy.isReelsLimitExceededForApp(canonical, totalReels, perAppMap)
            if (isBlocked || isReelsExhausted) {
                found = canonical
            }
        }
        return found
    }

    private fun dismissPipWindowsForPackages(targetPackages: Set<String>) {
        val canonicalTargets = targetPackages
            .filter { it.isNotBlank() }
            .map { SocialAppCatalog.canonicalPackageFor(it) }
            .toSet()
        if (canonicalTargets.isEmpty()) return

        val nowElapsed = SystemClock.elapsedRealtime()
        if (nowElapsed - lastPipDismissElapsedMs < 1_500L) return

        val appWindows = runCatching { windows }.getOrNull().orEmpty()
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE

        var verifiedMatchingPipVisible = false
        for (win in appWindows) {
            if (!isMiniFloatingPipWindow(win)) continue
            val root = win.root ?: continue
            val winPkg = root.packageName?.toString().orEmpty()
            if (shouldRecycle) {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
            if (SocialAppCatalog.canonicalPackageFor(winPkg) in canonicalTargets) {
                verifiedMatchingPipVisible = true
                break
            }
        }
        if (!verifiedMatchingPipVisible) return

        for (win in appWindows) {
            val root = win.root ?: continue
            val winPkg = root.packageName?.toString().orEmpty()
            val canonicalWinPkg = SocialAppCatalog.canonicalPackageFor(winPkg)
            val isPipOwnerWindow = isMiniFloatingPipWindow(win) && canonicalWinPkg in canonicalTargets
            val isSystemUiOverlay = winPkg == "com.android.systemui" &&
                win.type == AccessibilityWindowInfo.TYPE_SYSTEM
            val clicked = if (isPipOwnerWindow) {
                clickPipCloseNodeInTree(root, requirePipNamespace = false)
            } else if (isSystemUiOverlay) {
                clickPipCloseNodeInTree(root, requirePipNamespace = true)
            } else {
                false
            }
            if (shouldRecycle) {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
            if (clicked) {
                lastPipDismissElapsedMs = nowElapsed
                break
            }
        }
    }

    private fun clickPipCloseNodeInTree(root: AccessibilityNodeInfo, requirePipNamespace: Boolean): Boolean {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        var foundClicked = false

        while (queue.isNotEmpty() && visited < 80) {
            val node = queue.removeFirst()
            visited++
            val resId = node.viewIdResourceName?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
            val txt = node.text?.toString()?.lowercase().orEmpty()
            val isExplicitDismiss = resId.contains("dismiss") ||
                resId.contains("close") ||
                desc == "close" ||
                desc == "dismiss" ||
                desc.contains("close picture") ||
                txt == "close" ||
                txt == "dismiss"
            val matchesNamespace = !requirePipNamespace ||
                resId.contains("pip") ||
                desc.contains("picture")
            if (isExplicitDismiss && matchesNamespace && node.isClickable) {
                foundClicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            if (!foundClicked) {
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.add(it) }
                }
            }
            if (shouldRecycle && node !== root) {
                @Suppress("DEPRECATION")
                runCatching { node.recycle() }
            }
            if (foundClicked) break
        }
        if (shouldRecycle) {
            while (queue.isNotEmpty()) {
                val n = queue.removeFirst()
                if (n !== root) {
                    @Suppress("DEPRECATION")
                    runCatching { n.recycle() }
                }
            }
        }
        return foundClicked
    }

    private fun enforceMindfulBreak(untilMs: Long) {
        mainHandler.post {
            if (!container.preferences.isProtectionEnabled() ||
                container.preferences.isContentOverrideActive() ||
                container.policyEnforcementCoordinator.overlayLockManager.isMandatoryLockActive()
            ) {
                return@post
            }
            if (container.policyEnforcementCoordinator.overlayLockManager.currentMode() ==
                com.example.app.service.monitor.LockOverlayMode.MINDFUL_BREAK
            ) {
                return@post
            }
            stopActiveMediaPlayback()
            performGlobalAction(GLOBAL_ACTION_HOME)
            container.policyEnforcementCoordinator.overlayLockManager.showMindfulBreak(
                untilMs = untilMs,
                onReturnHome = { performGlobalAction(GLOBAL_ACTION_HOME) },
                onParentOverride = {
                    container.policyEnforcementCoordinator.grantShortOverrideBypass()
                }
            )
        }
    }

    private fun extractEventTexts(event: AccessibilityEvent): List<String> {
        if (event.isPassword) return emptyList()
        val list = ArrayList<String>(4)
        event.text.forEach { cs ->
            val s = cs?.toString()?.trim()
            if (!s.isNullOrBlank()) list.add(s)
        }
        event.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let {
            list.add(it)
        }
        return list
    }

    private fun extractPowerMenuOnlyContext(
        event: AccessibilityEvent,
        expectedPkg: String
    ): ScreenUiContext {
        val viewIds = ArrayList<String>(24)
        val texts = ArrayList<String>(36)
        val classes = ArrayList<String>(16)
        val inputs = ArrayList<String>(8)

        event.className?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let { classes.add(it) }
        extractEventTexts(event).forEach {
            texts.add(it)
            inputs.add(it)
        }

        val eventSource = runCatching { event.source }.getOrNull()
        val sourcePkg = eventSource?.packageName?.toString().orEmpty()
        if (eventSource != null && (sourcePkg.isBlank() || AntiTamperDetector.isPowerMenuPackage(sourcePkg))) {
            collectTree(eventSource, viewIds, texts, classes, inputs, maxNodes = 64, maxDepth = 10, recycleRoot = true)
        } else if (eventSource != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            runCatching { eventSource.recycle() }
        }

        runCatching {
            val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            windows?.forEach { win ->
                val winRoot = win.root ?: return@forEach
                val winPkg = winRoot.packageName?.toString().orEmpty()
                if (winPkg == expectedPkg || AntiTamperDetector.isPowerMenuPackage(winPkg)) {
                    collectTree(winRoot, viewIds, texts, classes, inputs, maxNodes = 64, maxDepth = 10, recycleRoot = true)
                } else if (shouldRecycle) {
                    @Suppress("DEPRECATION")
                    runCatching { winRoot.recycle() }
                }
            }
        }
        return ScreenUiContext(viewIds, texts, classes, inputs)
    }

    private fun extractWindowHierarchyUiContext(
        activeRoot: AccessibilityNodeInfo?,
        isTamperSurface: Boolean = false,
        includeAllWindows: Boolean = true,
        targetTamperPackage: String = ""
    ): ScreenUiContext {
        val viewIds = ArrayList<String>(36)
        val texts = ArrayList<String>(64)
        val classes = ArrayList<String>(24)
        val inputs = ArrayList<String>(12)
        val rootBudget = if (isTamperSurface) 420 else 110
        val depthLimit = if (isTamperSurface) 24 else MAX_INSPECTED_DEPTH
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val activeRootPkg = activeRoot?.packageName?.toString().orEmpty()
        val activeRootAllowed = !isTamperSurface ||
            targetTamperPackage.isBlank() ||
            activeRootPkg == targetTamperPackage
        if (activeRootAllowed) {
            collectTree(activeRoot, viewIds, texts, classes, inputs, maxNodes = rootBudget, maxDepth = depthLimit, recycleRoot = false)
        }
        var remainingBudget = if (isTamperSurface) 160 else 80
        if (includeAllWindows) {
            runCatching {
                windows?.forEach { win ->
                    val winRoot = win.root ?: return@forEach
                    val winPkg = winRoot.packageName?.toString().orEmpty()
                    val winAllowed = !isTamperSurface ||
                        targetTamperPackage.isBlank() ||
                        winPkg == targetTamperPackage
                    if (remainingBudget <= 0 || !winAllowed) {
                        if (shouldRecycle && winRoot !== activeRoot) {
                            @Suppress("DEPRECATION")
                            runCatching { winRoot.recycle() }
                        }
                        return@forEach
                    }
                    if (winRoot !== activeRoot) {
                        val before = texts.size + viewIds.size
                        val windowCap = if (isTamperSurface) 90 else 50
                        collectTree(winRoot, viewIds, texts, classes, inputs, maxNodes = remainingBudget.coerceAtMost(windowCap), maxDepth = depthLimit, recycleRoot = true)
                        val delta = ((texts.size + viewIds.size) - before).coerceAtLeast(1)
                        remainingBudget -= delta
                    } else if (shouldRecycle) {
                        @Suppress("DEPRECATION")
                        runCatching { winRoot.recycle() }
                    }
                }
            }
        }
        if (shouldRecycle && activeRoot != null) {
            @Suppress("DEPRECATION")
            runCatching { activeRoot.recycle() }
        }
        return ScreenUiContext(viewIds, texts, classes, inputs)
    }

    private fun extractCombinedUiContext(
        event: AccessibilityEvent,
        includeAllWindows: Boolean,
        isBrowserContext: Boolean = false,
        isTamperSurface: Boolean = false,
        targetTamperPackage: String = ""
    ): ScreenUiContext {
        val viewIds = ArrayList<String>(36)
        val texts = ArrayList<String>(64)
        val classes = ArrayList<String>(24)
        val inputs = ArrayList<String>(12)

        event.className?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let {
            classes.add(it)
        }
        // In a browser only typed text is a query. A tapped link or a page announcement is not.
        val eventTextIsInput = !isBrowserContext || event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
        extractEventTexts(event).forEach {
            texts.add(it)
            if (eventTextIsInput) inputs.add(it)
        }

        val rootBudget = when {
            isBrowserContext -> 240
            isTamperSurface -> 420
            else -> 110
        }
        val depthLimit = if (isBrowserContext || isTamperSurface) 24 else MAX_INSPECTED_DEPTH
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val activeRoot = rootInActiveWindow
        val activeRootPkg = activeRoot?.packageName?.toString().orEmpty()
        val activeRootAllowed = !isTamperSurface ||
            targetTamperPackage.isBlank() ||
            activeRootPkg == targetTamperPackage
        if (activeRootAllowed) {
            collectTree(activeRoot, viewIds, texts, classes, inputs, maxNodes = rootBudget, maxDepth = depthLimit, recycleRoot = false)
        }
        val eventSource = runCatching { event.source }.getOrNull()
        if (eventSource != null) {
            if (eventSource !== activeRoot) {
                val sourcePkg = eventSource.packageName?.toString().orEmpty()
                val sourceAllowed = !isTamperSurface ||
                    targetTamperPackage.isBlank() ||
                    sourcePkg.isBlank() ||
                    sourcePkg == targetTamperPackage
                if (sourceAllowed) {
                    collectTree(eventSource, viewIds, texts, classes, inputs, maxNodes = 48, maxDepth = depthLimit, recycleRoot = true)
                } else if (shouldRecycle) {
                    @Suppress("DEPRECATION")
                    runCatching { eventSource.recycle() }
                }
            } else if (shouldRecycle) {
                @Suppress("DEPRECATION")
                runCatching { eventSource.recycle() }
            }
        }

        if (includeAllWindows) {
            var remainingBudget = when {
                isBrowserContext -> 120
                isTamperSurface -> 160
                else -> 80
            }
            val windowCap = if (isTamperSurface) 90 else 50
            runCatching {
                windows?.forEach { win ->
                    val winRoot = win.root ?: return@forEach
                    val winPkg = winRoot.packageName?.toString().orEmpty()
                    val winAllowed = !isTamperSurface ||
                        targetTamperPackage.isBlank() ||
                        winPkg == targetTamperPackage
                    if (remainingBudget <= 0 || !winAllowed) {
                        if (shouldRecycle && winRoot !== activeRoot) {
                            @Suppress("DEPRECATION")
                            runCatching { winRoot.recycle() }
                        }
                        return@forEach
                    }
                    if (winRoot !== activeRoot) {
                        val before = texts.size + viewIds.size
                        collectTree(winRoot, viewIds, texts, classes, inputs, maxNodes = remainingBudget.coerceAtMost(windowCap), maxDepth = depthLimit, recycleRoot = true)
                        val delta = ((texts.size + viewIds.size) - before).coerceAtLeast(1)
                        remainingBudget -= delta
                    } else if (shouldRecycle) {
                        @Suppress("DEPRECATION")
                        runCatching { winRoot.recycle() }
                    }
                }
            }
        }
        if (shouldRecycle && activeRoot != null) {
            @Suppress("DEPRECATION")
            runCatching { activeRoot.recycle() }
        }
        return ScreenUiContext(viewIds, texts, classes, inputs)
    }

    private fun extractUiContext(root: AccessibilityNodeInfo?): ScreenUiContext {
        if (root == null) return ScreenUiContext(emptyList(), emptyList(), emptyList())
        val viewIds = ArrayList<String>(32)
        val texts = ArrayList<String>(48)
        val classes = ArrayList<String>(24)
        val inputs = ArrayList<String>(8)
        collectTree(root, viewIds, texts, classes, inputs, recycleRoot = false)
        return ScreenUiContext(viewIds, texts, classes, inputs)
    }

    private fun extractReelsUiContextForEvent(
        targetPkg: String,
        event: AccessibilityEvent,
        feedNodes: MutableList<FeedNode>? = null
    ): ScreenUiContext {
        val root = runCatching { rootInActiveWindow }.getOrNull()
        val eventSource = runCatching { event.source }.getOrNull()
        val eventClassName = event.className?.toString()
        return try {
            extractReelsUiContext(
                targetPkg = targetPkg,
                root = root,
                eventSource = eventSource,
                eventClassName = eventClassName,
                feedNodes = feedNodes
            )
        } finally {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                if (root != null) {
                    @Suppress("DEPRECATION")
                    runCatching { root.recycle() }
                }
                if (eventSource != null && eventSource !== root) {
                    @Suppress("DEPRECATION")
                    runCatching { eventSource.recycle() }
                }
            }
        }
    }

    private fun extractReelsUiContext(
        targetPkg: String,
        root: AccessibilityNodeInfo?,
        eventSource: AccessibilityNodeInfo? = null,
        eventClassName: String? = null,
        feedNodes: MutableList<FeedNode>? = null
    ): ScreenUiContext {
        val viewIds = ArrayList<String>(64)
        val texts = ArrayList<String>(96)
        val classes = ArrayList<String>(40)
        val inputs = ArrayList<String>(8)

        eventClassName?.trim()?.takeIf { it.isNotBlank() }?.let { classes.add(it) }

        val matchingWindowRoot = findTargetAppWindowRoot(targetPkg, root)
        val shouldInspectEventSource = eventSource != null &&
            eventSource != matchingWindowRoot &&
            eventSource != root &&
            runCatching { eventSource.isVisibleToUser }.getOrDefault(true)
        if (shouldInspectEventSource) {
            collectTree(
                root = eventSource,
                viewIds = viewIds,
                texts = texts,
                classes = classes,
                inputs = inputs,
                maxNodes = 220,
                maxDepth = 36,
                recycleRoot = false,
                skipInvisible = true,
                feedNodes = feedNodes
            )
        }

        if (matchingWindowRoot != null) {
            collectTree(
                root = matchingWindowRoot,
                viewIds = viewIds,
                texts = texts,
                classes = classes,
                inputs = inputs,
                maxNodes = 520,
                maxDepth = 40,
                recycleRoot = matchingWindowRoot !== root,
                skipInvisible = true,
                skipSubtree = if (shouldInspectEventSource) eventSource else null,
                feedNodes = feedNodes
            )
        }
        return ScreenUiContext(viewIds, texts, classes, inputs)
    }

    private fun findTargetAppWindowRoot(
        targetPkg: String,
        activeRoot: AccessibilityNodeInfo?
    ): AccessibilityNodeInfo? {
        val canonicalTarget = SocialAppCatalog.canonicalPackageFor(targetPkg)
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val activePkg = activeRoot?.packageName?.toString().orEmpty()
        val activeMatches = activeRoot != null &&
            (targetPkg.isBlank() || SocialAppCatalog.canonicalPackageFor(activePkg) == canonicalTarget)

        var bestWindowRoot: AccessibilityNodeInfo? = null
        var bestScore = Int.MIN_VALUE
        runCatching {
            windows?.forEach { win ->
                if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) return@forEach
                val winRoot = win.root ?: return@forEach
                val winPkg = winRoot.packageName?.toString().orEmpty()
                val matches = targetPkg.isBlank() || SocialAppCatalog.canonicalPackageFor(winPkg) == canonicalTarget
                if (!matches) {
                    if (shouldRecycle && winRoot !== activeRoot) {
                        @Suppress("DEPRECATION")
                        runCatching { winRoot.recycle() }
                    }
                    return@forEach
                }
                val isPip = isMiniFloatingPipWindow(win)
                val score = (if (!isPip) 8 else 0) +
                    (if (win.isFocused) 4 else 0) +
                    (if (win.isActive) 2 else 0)
                if (score > bestScore) {
                    if (bestWindowRoot != null && shouldRecycle && bestWindowRoot !== activeRoot) {
                        @Suppress("DEPRECATION")
                        runCatching { bestWindowRoot?.recycle() }
                    }
                    bestWindowRoot = winRoot
                    bestScore = score
                } else if (shouldRecycle && winRoot !== activeRoot) {
                    @Suppress("DEPRECATION")
                    runCatching { winRoot.recycle() }
                }
            }
        }
        if (bestWindowRoot != null) {
            return bestWindowRoot
        }
        return if (activeMatches) activeRoot else null
    }

    private fun collectTree(
        root: AccessibilityNodeInfo?,
        viewIds: MutableList<String>,
        texts: MutableList<String>,
        classes: MutableList<String>,
        inputs: MutableList<String>,
        maxNodes: Int = MAX_INSPECTED_NODES,
        maxDepth: Int = MAX_INSPECTED_DEPTH,
        recycleRoot: Boolean = false,
        skipInvisible: Boolean = false,
        skipSubtree: AccessibilityNodeInfo? = null,
        feedNodes: MutableList<FeedNode>? = null
    ) {
        if (root == null) return
        val bounds = Rect()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var visited = 0
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE

        while (queue.isNotEmpty() && visited < maxNodes) {
            val (node, depth) = queue.removeFirst()
            visited++
            val isRootNode = node === root

            if (skipSubtree != null && depth > 0 && node == skipSubtree) {
                if (shouldRecycle && (!isRootNode || recycleRoot)) {
                    @Suppress("DEPRECATION")
                    runCatching { node.recycle() }
                }
                continue
            }

            if (skipInvisible && depth > 0) {
                val visibleToUser = runCatching { node.isVisibleToUser }.getOrDefault(true)
                if (!visibleToUser) {
                    if (shouldRecycle && (!isRootNode || recycleRoot)) {
                        @Suppress("DEPRECATION")
                        runCatching { node.recycle() }
                    }
                    continue
                }
            }

            val isSensitiveField = runCatching { node.isPassword }.getOrDefault(false)
            val resId = node.viewIdResourceName?.takeIf { it.isNotBlank() }
            if (resId != null) viewIds.add(resId)
            val cls = node.className?.toString()?.takeIf { it.isNotBlank() }
            if (cls != null) classes.add(cls)

            if (!isSensitiveField) {
                val txt = node.text?.toString()?.takeIf { it.isNotBlank() }
                val desc = node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                if (txt != null) texts.add(txt)
                if (desc != null) texts.add(desc)
                if (feedNodes != null) {
                    node.getBoundsInScreen(bounds)
                    // Unlabelled nodes are kept because the video itself usually has no text.
                    feedNodes.add(FeedNode((desc ?: txt).orEmpty(), bounds.left, bounds.top, bounds.right, bounds.bottom, node.isScrollable, isFeedReelViewId(resId)))
                    if (txt != null && desc != null && txt != desc) {
                        feedNodes.add(FeedNode(txt, bounds.left, bounds.top, bounds.right, bounds.bottom))
                    }
                }

                val idLower = resId?.lowercase().orEmpty()
                val clsLower = cls?.lowercase().orEmpty()
                val isDedicatedAddressOrSearchId = idLower.contains("url") ||
                    idLower.contains("omnibox") ||
                    idLower.contains("address") ||
                    idLower.contains("search") ||
                    idLower.contains("query") ||
                    idLower.contains("location_bar")
                val looksLikeRichWebEditor = !isDedicatedAddressOrSearchId &&
                    (idLower.contains("editor") || idLower.contains("compose") || idLower.contains("comment") ||
                        (txt?.length ?: 0) > 140 || clsLower == "android.view.view")
                val isUrlOrSearchNode = isDedicatedAddressOrSearchId ||
                    (!looksLikeRichWebEditor && (node.isEditable || clsLower.endsWith("edittext")))
                if (isUrlOrSearchNode && txt != null) {
                    inputs.add(txt)
                }
            }

            if (depth < maxDepth) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = node.getChild(i) ?: continue
                    queue.add(child to depth + 1)
                }
            }
            if (shouldRecycle && (!isRootNode || recycleRoot)) {
                @Suppress("DEPRECATION")
                runCatching { node.recycle() }
            }
        }
        if (shouldRecycle) {
            while (queue.isNotEmpty()) {
                val (leftover, _) = queue.removeFirst()
                if (leftover !== root || recycleRoot) {
                    @Suppress("DEPRECATION")
                    runCatching { leftover.recycle() }
                }
            }
        }
    }

    private fun isSystemOverlayOrInputPackage(pkg: String): Boolean {
        val nowElapsed = SystemClock.elapsedRealtime()
        if (cachedImePackages.isEmpty() || nowElapsed - lastImeRefreshElapsedMs > 60_000L) {
            lastImeRefreshElapsedMs = nowElapsed
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            val imes = runCatching { imm?.enabledInputMethodList?.map { it.packageName }?.toSet() }.getOrNull()
            if (!imes.isNullOrEmpty()) {
                cachedImePackages = imes
            }
        }
        return pkg == "com.android.systemui" ||
            pkg == "com.samsung.android.app.cocktailbarservice" ||
            pkg == "com.samsung.android.app.aodservice" ||
            pkg.contains("biometrics") ||
            pkg in cachedImePackages ||
            pkg.contains("inputmethod") ||
            pkg.contains("gboard") ||
            pkg.contains("honeyboard") ||
            pkg.contains("swiftkey") ||
            pkg == "com.google.android.inputmethod.latin"
    }

    private fun updateSharedLiveForeground(pkg: String, name: String, nowElapsed: Long) {
        liveForegroundPackage = pkg
        liveForegroundName = name
        liveForegroundUpdatedElapsedMs = nowElapsed
    }

    private fun scheduleIdlePresencePush(idleName: String) {
        pendingIdlePresenceJob?.cancel()
        val initialPrefs = container.preferences
        if (!ChildTelemetryGate.shouldStreamTelemetry(
                role = initialPrefs.getRole(),
                isChildPaired = initialPrefs.isChildPaired(),
                isChildSetupComplete = initialPrefs.isChildSetupComplete(),
                isProtectionEnabled = initialPrefs.isProtectionEnabled()
            )
        ) {
            return
        }
        pendingIdlePresenceJob = serviceScope.launch {
            delay(550L)
            val prefs = container.preferences
            if (!ChildTelemetryGate.shouldStreamTelemetry(
                    role = prefs.getRole(),
                    isChildPaired = prefs.isChildPaired(),
                    isChildSetupComplete = prefs.isChildSetupComplete(),
                    isProtectionEnabled = prefs.isProtectionEnabled()
                )
            ) {
                return@launch
            }
            val childId = prefs.getOrCreateChildDeviceId()
            if (lastLivePresencePackage.isNotEmpty() || lastLivePresenceName != idleName) {
                lastLivePresencePackage = ""
                lastLivePresenceName = idleName
                container.presenceManager.updateChildLiveTelemetry(
                    childDeviceId = childId,
                    batteryLevel = -1,
                    isCharging = false,
                    activeAppPackage = "",
                    activeAppName = idleName
                )
            }
        }
    }

    private fun publishForegroundAppToPresence(
        rawPkg: String,
        protectionPaused: Boolean,
        nowElapsed: Long
    ) {
        val prefs = container.preferences
        if (protectionPaused || !ChildTelemetryGate.shouldStreamTelemetry(
                role = prefs.getRole(),
                isChildPaired = prefs.isChildPaired(),
                isChildSetupComplete = prefs.isChildSetupComplete(),
                isProtectionEnabled = prefs.isProtectionEnabled()
            )
        ) {
            pendingIdlePresenceJob?.cancel()
            clearLiveForeground()
            lastLivePresencePackage = ""
            lastLivePresenceName = ""
            return
        }
        val childId = prefs.getOrCreateChildDeviceId()
        if (childId.isBlank()) return

        val lower = rawPkg.lowercase()
        val isLauncher = lower.contains("launcher") || lower == "com.miui.home"
        if (isLauncher) {
            val idleName = "Idle"
            updateSharedLiveForeground("", idleName, nowElapsed)
            scheduleIdlePresencePush(idleName)
            return
        }
        if (container.usageStatsCollector.isInfrastructurePackage(rawPkg)) {
            return
        }

        pendingIdlePresenceJob?.cancel()
        pendingIdlePresenceJob = null

        val canonical = SocialAppCatalog.canonicalPackageFor(rawPkg)
        val label = container.usageStatsCollector.resolveAppLabel(canonical)
        updateSharedLiveForeground(canonical, label, nowElapsed)

        if (lastLivePresencePackage != canonical || lastLivePresenceName != label) {
            lastLivePresencePackage = canonical
            lastLivePresenceName = label
            container.presenceManager.updateChildLiveTelemetry(
                childDeviceId = childId,
                batteryLevel = -1,
                isCharging = false,
                activeAppPackage = canonical,
                activeAppName = label
            )
        }
    }

    private fun onPolicyUpdatedNow() {
        mainHandler.post {
            if (!container.preferences.isLocalProtectionDevice() || !container.preferences.isProtectionEnabled()) {
                clearTransientStudyPauseState()
                return@post
            }
            val fgPkg = currentForegroundPackage.ifBlank { refreshForegroundPackageFromWindows().orEmpty() }
            if (fgPkg.isBlank() || fgPkg == packageName || isSystemOverlayOrInputPackage(fgPkg)) {
                return@post
            }
            checkForegroundAppLockedOrBlockedAsync(fgPkg)
            if (SocialAppCatalog.canonicalPackageFor(fgPkg) == ChildDevicePolicy.YOUTUBE_PACKAGE) {
                checkYouTubeStudyModeAsync(fgPkg, fromPlayOrTap = false)
            } else if (BrowserGuardDetector.isBrowserOrSearchPackage(fgPkg)) {
                val root = runCatching { rootInActiveWindow }.getOrNull()
                try {
                    val rootPkg = root?.packageName?.toString()?.takeIf { it.isNotBlank() } ?: fgPkg
                    if (BrowserGuardDetector.isBrowserOrSearchPackage(rootPkg)) {
                        val uiContext = extractWindowHierarchyUiContext(root)
                        if (uiContext.textsAndDescriptions.isNotEmpty() || uiContext.inputOrUrlTexts.isNotEmpty()) {
                            checkBrowserGuardAsync(rootPkg, uiContext, isActivelyTyping = false)
                        }
                    }
                } finally {
                    if (root != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        @Suppress("DEPRECATION")
                        runCatching { root.recycle() }
                    }
                }
            }
        }
    }

    override fun onInterrupt() {
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        abandonPendingAudioFocus()
        if (container.policyEnforcementCoordinator.overlayLockManager.currentMode() !=
            com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
        ) {
            studySessionState.clearTransientState()
        }
        pendingTamperRescanRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingTamperRescanRunnable = null
        pendingReelsRescanRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingReelsRescanRunnable = null
        pendingYouTubeStudyRescanRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingYouTubeStudyRescanRunnable = null
        timeLimitWatchJob?.cancel()
        reelsPolicyWatchJob?.cancel()
        foregroundWatchJob?.cancel()
        youtubeStudyPlaybackWatchJob?.cancel()
        personalUsageCounterJob?.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        personalUsageCounter?.hide()
        super.onDestroy()
    }

    companion object {
        private const val MAX_INSPECTED_NODES = 140
        private val SHORTS_TAP_TARGET_IDS = listOf(
            "reel_watch_player", "reel_player_page_container", "reel_player_overlay_container",
            "reel_player_overlay", "shorts_video_player", "shorts_watch_player"
        )

        @Volatile
        private var activeInstance: GuardianAccessibilityService? = null

        private val SALAH_PURE_SHORT_FORM_APPS = setOf(
            com.example.app.domain.model.SocialApp.TIKTOK,
            com.example.app.domain.model.SocialApp.LIKEE,
            com.example.app.domain.model.SocialApp.SNACKVIDEO,
            com.example.app.domain.model.SocialApp.MOJ
        )

        @Volatile
        private var liveForegroundPackage: String = ""

        @Volatile
        private var liveForegroundName: String = ""

        @Volatile
        private var liveForegroundUpdatedElapsedMs: Long = 0L

        private val sessionResetSeq = java.util.concurrent.atomic.AtomicLong(0L)

        fun notifyPolicyUpdated() {
            activeInstance?.onPolicyUpdatedNow()
        }

        private val sharedStudySessionState = YouTubeStudySessionState()

        fun resetSessionState() {
            clearLiveForeground()
            sharedStudySessionState.resetAll()
            sessionResetSeq.incrementAndGet()
        }

        fun clearLiveForeground(resetToIdle: Boolean = true) {
            liveForegroundPackage = ""
            if (resetToIdle) {
                liveForegroundName = "Idle"
                liveForegroundUpdatedElapsedMs = SystemClock.elapsedRealtime()
            } else {
                liveForegroundName = ""
                liveForegroundUpdatedElapsedMs = 0L
            }
        }

        fun getLiveForegroundAppIfRecent(maxAgeMs: Long = 120_000L): Pair<String, String>? {
            val updatedAt = liveForegroundUpdatedElapsedMs
            if (updatedAt <= 0L) return null
            if (SystemClock.elapsedRealtime() - updatedAt > maxAgeMs) return null
            val name = liveForegroundName.takeIf { it.isNotBlank() } ?: return null
            return liveForegroundPackage to name
        }
        private const val MAX_INSPECTED_DEPTH = 12
        private const val CONTENT_SCAN_THROTTLE_MS = 220L
        private const val BROWSER_SCAN_THROTTLE_MS = 180L
        private const val SETTINGS_SCAN_THROTTLE_MS = 120L
        private const val POWER_MENU_SCAN_THROTTLE_MS = 150L
        private const val FOREGROUND_BLOCK_CHECK_MS = 500L
        private const val MINDFUL_BREAK_DURATION_MS = 5 * 60_000L
        private const val TAMPER_UNLOCK_DURATION_MS = 3 * 60_000L
        private const val STORE_SOFT_BLOCK_INTERVAL_MS = 700L
        private const val TAMPER_ALERT_COOLDOWN_MS = 15_000L
        private const val BROWSER_ALERT_COOLDOWN_MS = 60_000L
        private val COMMENT_HEADER_COUNT_REGEX = Regex("""^(?:comments?|মন্তব্য)\s+[\d০-৯.,]+[kmb]?(?:\s|$).*""")

        fun isServiceEnabled(context: Context): Boolean {
            val expectedComponent = ComponentName(context, GuardianAccessibilityService::class.java)
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            val enabledServices = am?.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK
            ).orEmpty()
            val foundViaManager = enabledServices.any { info ->
                val svcInfo = info.resolveInfo?.serviceInfo ?: return@any false
                svcInfo.packageName == expectedComponent.packageName &&
                    svcInfo.name == expectedComponent.className
            }
            if (foundViaManager) return true

            if (Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1) {
                return false
            }
            val rawSetting = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val flattened = expectedComponent.flattenToString()
            val shortFlattened = expectedComponent.flattenToShortString()
            return rawSetting.split(':').any {
                it.equals(flattened, ignoreCase = true) ||
                    it.equals(shortFlattened, ignoreCase = true)
            }
        }
    }
}

package com.example.app.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import com.example.app.GuardianApplication
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ChildTelemetryGate
import com.example.app.domain.model.DailyAppTimeLimit
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.SocialApp
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.domain.model.YouTubeStudySessionState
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GuardianAccessibilityService : AccessibilityService() {

    internal val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    internal val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var seenSessionResetSeq: Long = sessionResetSeq.get()

    internal val studyGuard = StudyVideoGuard(this)
    internal val browserGuard = BrowserGuard(this)
    internal val reelsGuard = ReelsGuard(this)
    internal val tamperGuard = TamperGuard(this)
    internal val mediaControl = MediaControl(this)
    internal val screenReader = ScreenReader(this)

    private val foregroundPackage = MutableStateFlow("")
    internal var currentForegroundPackage: String
        get() = foregroundPackage.value
        set(value) {
            if (foregroundPackage.value != value) {
                val next = value.ifBlank { packageName }
                if (!isPlayerBesideApp(next)) reelsGuard.reelsDetector.clearContextIfPackageChanged(next)
                val isStudyOverlayActive = container.policyEnforcementCoordinator.overlayLockManager.currentMode() ==
                    com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                if (value.isNotBlank() &&
                    SocialAppCatalog.canonicalPackageFor(next) != ChildDevicePolicy.YOUTUBE_PACKAGE
                ) {
                    val ytStillActiveInMiniScreen = studyGuard.isYouTubeWindowVisible() ||
                        (studyGuard.readYouTubeMediaSessionInfo()?.isPlaying == true)
                    if (!ytStillActiveInMiniScreen) {
                        studyGuard.clearTransientStudyPauseState()
                    }
                } else if (value.isBlank() && !isStudyOverlayActive) {
                    studyGuard.clearTransientStudyPauseState()
                }
                foregroundPackage.value = value
            }
        }

    private var timeLimitWatchJob: Job? = null
    private var besideAppWatchJob: Job? = null
    private var foregroundWatchJob: Job? = null
    private var personalUsageCounterJob: Job? = null
    private var personalUsageCounter: PersonalUsageCounter? = null

    @Volatile
    private var lastBrowserScanElapsedMs: Long = 0L

    @Volatile
    private var lastReelsScanElapsedMs: Long = 0L

    @Volatile
    private var lastForegroundBlockCheckElapsedMs: Long = 0L

    @Volatile
    private var cachedImePackages: Set<String> = emptySet()

    @Volatile
    private var lastImeRefreshElapsedMs: Long = 0L

    @Volatile
    private var lastBootGuardCheckElapsedMs: Long = 0L

    private var pendingIdlePresenceJob: Job? = null

    @Volatile
    private var lastLivePresencePackage: String = ""

    @Volatile
    private var lastLivePresenceName: String = ""

    @Volatile
    private var lastReelsLimitCheckElapsedMs: Long = 0L

    internal val container by lazy { (application as GuardianApplication).container }

    /**
     * YouTube publishes the captions of Shorts only when it was started while an accessibility service
     * was on. One that is still running from before is closed once it is off the screen, so that it
     * starts afresh. From Android 14 on the system ignores this.
     */
    private fun restartYouTubeInBackground() {
        if (!youTubeIsOlderThanService || !container.preferences.isLocalProtectionDevice()) return
        if (isPackageInForegroundOrWindow(ChildDevicePolicy.YOUTUBE_PACKAGE)) return
        youTubeIsOlderThanService = false
        runCatching {
            getSystemService(android.app.ActivityManager::class.java)
                ?.killBackgroundProcesses(ChildDevicePolicy.YOUTUBE_PACKAGE)
        }
    }

    private var lastCaptionRequestElapsedMs = 0L

    /**
     * YouTube decides once, from the event types the running services ask for, whether it publishes
     * plain text such as titles. Asking anew makes the system tell it to look again.
     */
    internal fun askAppsToPublishCaptions() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastCaptionRequestElapsedMs < CAPTION_REQUEST_INTERVAL_MS) return
        lastCaptionRequestElapsedMs = now
        fun listenToFocus(on: Boolean) = runCatching {
            serviceInfo = serviceInfo?.apply {
                val focus = AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED
                eventTypes = if (on) eventTypes or focus else eventTypes and focus.inv()
            }
        }
        mainHandler.post {
            listenToFocus(false)
            mainHandler.postDelayed({ listenToFocus(true) }, 150L)
        }
    }

    private var youTubeIsOlderThanService = false
    private var lastScrollScreen: ScreenUiContext? = null
    private var lastScrollScreenPackage = ""
    private var lastScrollScreenElapsedMs = 0L
    private var lastScrollReadStartedElapsedMs = 0L

    private fun learnDeviceSystemApps() {
        serviceScope.launch(Dispatchers.IO) { AntiTamperDetector.deviceApps = DeviceSystemApps.find(applicationContext) }
    }

    /** The phone's language may have changed, and with it the names of the settings pages. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        learnDeviceSystemApps()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        serviceInfo = serviceInfo?.apply {
            flags = flags or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        }
        container.policyEnforcementCoordinator.overlayLockManager.playbackSilencer.evictBehindPopup =
            mediaControl::evictBehindPopup
        learnDeviceSystemApps()
        container.policyEnforcementCoordinator.overlayLockManager.updateTopEdgeBlocker()
        youTubeIsOlderThanService = true
        restartYouTubeInBackground()
        startAppTimeLimitWatch()
        tamperGuard.startLockedAppPolicyWatch()
        reelsGuard.startReelsPolicyWatch()
        startForegroundEnforcementWatch()
        studyGuard.startYouTubeStudyPlaybackWatch()
        studyGuard.startListeningForPlayback()
        if (personalUsageCounterJob?.isActive != true) {
            val counter = PersonalUsageCounter(this, container)
            personalUsageCounter = counter
            personalUsageCounterJob = serviceScope.launch {
                counter.observe(foregroundPackage, reelsGuard::isReelsTrackingPackage)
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
        } else if (prefs.getRole() == AppRole.PARENT && prefs.getParentId().isNotBlank()) {
            container.presenceManager.startParentPresence(prefs.getParentId())
        }
    }

    internal data class ActivePolicySnapshot(
        val policy: com.example.app.domain.model.ChildDevicePolicy,
        val role: AppRole,
        val usageDao: com.example.app.data.local.DailyUsageDao
    )

    internal suspend fun loadActiveLocalPolicySnapshot(): ActivePolicySnapshot? {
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
                mediaControl.stopMediaAndExitToHome(targetPackage = pkg, sendBackFirst = false)
                return@post
            }
            mediaControl.stopMediaAndExitToHome(targetPackage = pkg, sendBackFirst = true)
            lockMgr.showAppBlocked(
                appName = appName,
                targetPackage = canonicalPkg,
                studyModeActive = studyModeActive,
                onReturnHome = { mediaControl.stopMediaAndExitToHome(targetPackage = pkg, sendBackFirst = false) },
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
                    container.policyEnforcementCoordinator.grantShortOverrideBypass(pkg)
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
            var lastDualPkg = ""
            var lastDualU0Ms = 0L
            var lastDualElapsedMs = 0L
            var lastDualDateKey = ""
            fun resetDualTick() {
                lastDualPkg = ""
                lastDualU0Ms = 0L
                lastDualElapsedMs = 0L
                lastDualDateKey = ""
            }
            while (true) {
                delay(1_500L)
                if (power?.isInteractive == false || keyguard?.isKeyguardLocked == true) {
                    resetDualTick()
                    continue
                }
                val lockMgr = container.policyEnforcementCoordinator.overlayLockManager
                if (lockMgr.isMandatoryLockActive()) {
                    resetDualTick()
                    withContext(Dispatchers.Main) { tamperGuard.leaveSettingsIfOpenWhileLocked() }
                    continue
                }
                val snapshot = loadActiveLocalPolicySnapshot()
                if (snapshot == null) {
                    resetDualTick()
                    continue
                }
                val fgPkg = withContext(Dispatchers.Main) {
                    refreshForegroundPackageFromWindows() ?: currentForegroundPackage
                }
                if (fgPkg.isBlank() ||
                    fgPkg == packageName ||
                    AntiTamperDetector.isLauncherPackage(fgPkg) ||
                    AntiTamperDetector.isTamperSurfacePackage(fgPkg) ||
                    container.usageStatsCollector.isInfrastructurePackage(fgPkg)
                ) {
                    resetDualTick()
                    continue
                }
                val policy = snapshot.policy
                val now = System.currentTimeMillis()
                val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
                if (isPhoneLockedNow(policy, now, scheduleState.isBedtimeLocked)) {
                    resetDualTick()
                    container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeeded(policy)
                    continue
                }
                val canonicalPkg = SocialAppCatalog.canonicalPackageFor(fgPkg)
                val nowElapsed = SystemClock.elapsedRealtime()
                val dateKey = AppPreferences.todayDateKey(now)
                if (container.usageStatsCollector.hasUsageAccessPermission() && !lockMgr.isShowing()) {
                    val screenSnapshot = container.usageStatsCollector.collectTodayScreenTime(now)
                    val u0PkgMs = screenSnapshot.rawU0PackageUsageMs[canonicalPkg] ?: 0L
                    if (lastDualPkg == canonicalPkg && lastDualDateKey == dateKey && lastDualElapsedMs > 0L) {
                        val sliceMs = (nowElapsed - lastDualElapsedMs).coerceIn(0L, 4_000L)
                        val u0Delta = (u0PkgMs - lastDualU0Ms).coerceAtLeast(0L)
                        // Dual Messenger / secondary user windows emit Accessibility events here
                        // while Android User-0 UsageStats stays blind to them.
                        if (sliceMs > 0L && canonicalPkg !in screenSnapshot.u0ActivePackages && u0Delta == 0L) {
                            prefs.addDualAppUsageSlice(dateKey, canonicalPkg, sliceMs)
                        }
                    }
                    lastDualPkg = canonicalPkg
                    lastDualU0Ms = u0PkgMs
                    lastDualElapsedMs = nowElapsed
                    lastDualDateKey = dateKey
                } else {
                    resetDualTick()
                }
                if (prefs.isContentOverrideActive(fgPkg)) continue
                val blockedSet = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, now)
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
                if (reelsGuard.isReelsTrackingPackage(fgPkg)) {
                    val today = snapshot.usageDao.getByDate(AppPreferences.todayDateKey(now))
                    val totalCount = today?.dailyReelsCount ?: 0
                    val perAppMap = today?.perAppReelsMap().orEmpty()
                    if (policy.isReelsLimitExceededForApp(fgPkg, totalCount, perAppMap, now) &&
                        reelsGuard.confirmShortFormScreen(fgPkg, SystemClock.elapsedRealtime())
                    ) {
                        val (effectiveLimit, effectiveCount) = policy.resolvedReelsLimitAndCount(
                            fgPkg,
                            totalCount,
                            perAppMap,
                            now
                        )
                        reelsGuard.enforceReelsLimitExceeded(policy.childDeviceId, effectiveLimit, effectiveCount, fgPkg)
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
        besideAppWatchJob?.cancel()
        besideAppWatchJob = serviceScope.launch {
            val screen = getSystemService(android.os.PowerManager::class.java)
            while (true) {
                delay(8_000L)
                if (screen?.isInteractive != false) runCatching { enforceTimeLimitBesideFrontApp() }
            }
        }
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
                        watch.limit.appliesAt(now) && !prefs.isContentOverrideActive(canonical) && collector.hasUsageAccessPermission()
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

    /** The other half of a split screen and a video in a mini window are not the front app, but use their time too. */
    private suspend fun enforceTimeLimitBesideFrontApp() {
        val prefs = container.preferences
        val collector = container.usageStatsCollector
        if (!prefs.isLocalProtectionDevice() || !prefs.isChildSetupComplete() || !prefs.isProtectionEnabled()) return
        val policy = container.policyDao.getPolicy()?.toDomain() ?: return
        if (policy.perAppTimeLimitsMinutes.isEmpty() || !collector.hasUsageAccessPermission()) return
        val now = System.currentTimeMillis()
        val front = SocialAppCatalog.canonicalPackageFor(currentForegroundPackage)
        val screenTime = collector.collectTodayScreenTime(now)
        for (pkg in screenTime.onScreenPackages) {
            if (pkg == front || prefs.isContentOverrideActive(pkg)) continue
            val limit = policy.dailyAppTimeLimit(pkg) ?: continue
            if (!limit.appliesAt(now) || limit.remainingMs(screenTime.packageUsageMs[pkg] ?: 0L) > 0L) continue
            showAppTimeLimit(AppTimeWatch(policy.childDeviceId, pkg, limit), pkg, AppPreferences.todayDateKey(now))
            return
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
            if (fgCanonical != canonical && !isPackageInForegroundOrWindow(watch.packageName) && !mediaControl.isMiniWindowOpen()) {
                return@withContext
            }
            val expectedKey = "$canonical:${watch.limit.minutes}:$dateKey"
            val alreadyShowingThisTimeLock = lockManager.isOverlayAttached() &&
                lockManager.currentMode() == com.example.app.service.monitor.LockOverlayMode.APP_TIME_LIMIT_REACHED &&
                lockManager.currentTargetKey() == expectedKey
            if (!alreadyShowingThisTimeLock) {
                mediaControl.stopMediaAndExitToHome(targetPackage = canonical, sendBackFirst = true)
            }
            lockManager.showAppTimeLimitReached(
                appName = appName,
                packageName = canonical,
                limitMinutes = watch.limit.minutes,
                dateKey = dateKey,
                onReturnHome = { mediaControl.stopMediaAndExitToHome(targetPackage = watch.packageName, sendBackFirst = false) },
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
                onParentOverride = { coordinator.grantShortOverrideBypass(canonical) }
            )
        }
    }

    /** When the screen was last read for each kind of change, per app. */
    private val changeHandledAtMs = HashMap<Pair<Int, String>, Long>()

    /**
     * A change is answered by reading the screen as it is now, so that also answers every change
     * reported before the reading began. A busy app or a slow phone makes them queue up, and going
     * through each one delayed the reaction to a new video by up to forty seconds.
     */
    private fun isAlreadyAnswered(event: AccessibilityEvent): Boolean {
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) return false
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isNotEmpty() && !reelsGuard.isReelsTrackingPackage(pkg) && !AntiTamperDetector.isLauncherPackage(pkg)) {
            return false
        }
        val key = type to pkg
        val now = SystemClock.uptimeMillis()
        // Up to a moment late is normal, and then nothing is skipped.
        if (now - event.eventTime > OUTDATED_EVENT_MS && event.eventTime < (changeHandledAtMs[key] ?: 0L)) return true
        changeHandledAtMs[key] = now
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        // Only subscribed to so that apps publish their captions. The event itself is not used.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) return
        if (isAlreadyAnswered(event)) return
        val latestResetSeq = sessionResetSeq.get()
        if (seenSessionResetSeq != latestResetSeq) {
            seenSessionResetSeq = latestResetSeq
            reelsGuard.reelsDetector.resetForTest()
            reelsGuard.feedReelTracker.reset()
            studyGuard.studySessionState.resetAll()
            studyGuard.clearTransientStudyPauseState()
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
            if (focusedPkg != null && !prefs.isContentOverrideActive(focusedPkg) && reelsGuard.isReelsTrackingPackage(focusedPkg)) {
                reelsGuard.scheduleDelayedReelsRescan(focusedPkg, 180L)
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
            val confirmationText = screenReader.extractEventTexts(event) + if (isPowerMenuRoot) {
                screenReader.extractWindowHierarchyUiContext(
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
                tamperGuard.triggerAntiTamperPrompt(eventPkg, "app uninstall", nowElapsed)
                return
            }
            tamperGuard.detectLockedAppSystemUninstallConfirmation(eventPkg, confirmationText)?.let { hit ->
                tamperGuard.triggerAntiTamperPrompt(eventPkg, hit.actionLabel, nowElapsed)
                return
            }
        }

        if (!isChildMonitoringRole) {
            tamperGuard.handleParentTamperOnlyEvent(event, eventPkg, nowElapsed)
            return
        }

        val protectionPaused = !prefs.isProtectionEnabled()

        if (protectionPaused) {
            pendingIdlePresenceJob?.cancel()
            pendingIdlePresenceJob = null
            reelsGuard.trailingReelSyncJob?.cancel()
            reelsGuard.trailingReelSyncJob = null
            reelsGuard.pendingReelsRescanRunnable?.let { mainHandler.removeCallbacks(it) }
            reelsGuard.pendingReelsRescanRunnable = null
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

        if (!protectionPaused && mandatoryLocked) tamperGuard.handleLockEscape(event, eventPkg, nowElapsed)

        if (AntiTamperDetector.isPowerMenuPackage(eventPkg)) {
            if (!protectionPaused) {
                if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED &&
                    eventPkg == "com.android.systemui"
                ) {
                    mediaControl.handlePipControlInteractionAsync(nowElapsed)
                }
                tamperGuard.handlePowerMenuGuardEvent(event, eventPkg, nowElapsed)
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
            val recentlyDismissedStudy = studyGuard.studySessionState.lastDismissedElapsedMs > 0L &&
                (nowElapsed - studyGuard.studySessionState.lastDismissedElapsedMs) < 1_500L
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
                    studyGuard.clearTransientStudyPauseState()
                } else if (currentOverlayMode != null &&
                    !currentOverlayMode.isMandatoryLock() &&
                    currentOverlayMode != com.example.app.service.monitor.LockOverlayMode.TAMPER_PIN_PROMPT
                ) {
                    container.policyEnforcementCoordinator.overlayLockManager.hideOverlay()
                }
                currentForegroundPackage = ""
                tamperGuard.lastShieldGuardContextElapsedMs = 0L
                tamperGuard.clearLockedAppContext()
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
                if (youTubeIsOlderThanService) mainHandler.postDelayed(::restartYouTubeInBackground, 1_500L)
                val isLauncher = AntiTamperDetector.isLauncherPackage(eventPkg)
                val isTamperSurface = AntiTamperDetector.isTamperSurfacePackage(eventPkg)
                if (isTamperSurface) {
                    tamperGuard.lastSettingsScanElapsedMs = 0L
                }
                if (protectionPaused) {
                    if (isTamperSurface) {
                        val uiContext = screenReader.extractCombinedUiContext(
                            event = event,
                            includeAllWindows = !isLauncher,
                            isTamperSurface = true,
                            targetTamperPackage = eventPkg
                        )
                        tamperGuard.trackShieldGuardSettingsContext(eventPkg, uiContext, nowElapsed)
                        tamperGuard.checkAntiTamper(eventPkg, uiContext, nowElapsed)
                        tamperGuard.scheduleDelayedTamperRescan(eventPkg)
                    } else {
                        tamperGuard.lastShieldGuardContextElapsedMs = 0L
                        tamperGuard.clearLockedAppContext()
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
                        tamperGuard.lastShieldGuardContextElapsedMs = 0L
                        tamperGuard.clearLockedAppContext()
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
                                !reelsGuard.isReelsTrackingPackage(eventPkg) ||
                                    (lockedTargetPackage.contains('.') && lockedTargetPackage != canonicalEventPkg)
                            else -> false
                        }
                        if (shouldDismissStaleOverlay) {
                            lockMgr.hideOverlay()
                        }
                    } else if (isLauncher) {
                        // The blocked page is gone with the browser; opening the browser again blocks it again.
                        val lockMgr = container.policyEnforcementCoordinator.overlayLockManager
                        if (lockMgr.currentMode() == com.example.app.service.monitor.LockOverlayMode.BROWSER_BLOCKED &&
                            !isBrowserWindowVisible()
                        ) {
                            lockMgr.hideOverlay()
                        }
                    }
                }
                val isBrowser = BrowserGuardDetector.isBrowserOrSearchPackage(eventPkg)
                val isReelsPkg = reelsGuard.isReelsTrackingPackage(eventPkg)
                if (isReelsPkg) {
                    lastReelsScanElapsedMs = 0L
                }
                val reelsUiContext = if (isReelsPkg) {
                    screenReader.extractReelsUiContextForEvent(eventPkg, event)
                } else {
                    null
                }
                val uiContext = if (reelsUiContext != null && !isTamperSurface && !isBrowser) {
                    reelsUiContext
                } else {
                    screenReader.extractCombinedUiContext(
                        event = event,
                        includeAllWindows = !(isTamperSurface && isLauncher),
                        isBrowserContext = isBrowser,
                        isTamperSurface = isTamperSurface,
                        targetTamperPackage = if (isTamperSurface) eventPkg else ""
                    )
                }
                tamperGuard.trackShieldGuardSettingsContext(eventPkg, uiContext, nowElapsed)
                handleWindowOrContentCheck(eventPkg, uiContext, nowElapsed, reelsUiContext ?: uiContext)
                if (isTamperSurface && !isLauncher) {
                    tamperGuard.scheduleDelayedTamperRescan(eventPkg)
                } else if (isReelsPkg) {
                    if (!prefs.isContentOverrideActive(eventPkg)) reelsGuard.scheduleDelayedReelsRescan(eventPkg, 280L)
                    if (SocialAppCatalog.canonicalPackageFor(eventPkg) == ChildDevicePolicy.YOUTUBE_PACKAGE) {
                        studyGuard.scheduleDelayedYouTubeStudyRescan(eventPkg, 320L, replaceExisting = false)
                    }
                }
            }

            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                val activePkg = currentForegroundPackage.ifBlank { eventPkg }
                val checkPkg = if (AntiTamperDetector.isLauncherPackage(eventPkg)) eventPkg else activePkg
                if (AntiTamperDetector.isLauncherPackage(checkPkg)) {
                    val stealthActive = prefs.getChildHideAppMode() != com.example.app.domain.model.HideAppMode.VISIBLE
                    val longPressedTexts = screenReader.extractClickedNodeTexts(event)
                    if (AntiTamperDetector.isLauncherProtectedIconLongPress(
                            packageName = checkPkg,
                            clickedTexts = longPressedTexts,
                            isSetupComplete = prefs.isTamperGuardSetupActive(),
                            isTamperBypassActive = prefs.isTamperBypassActive(),
                            includeStealthAlias = stealthActive
                        )
                    ) {
                        tamperGuard.lastShieldGuardContextElapsedMs = nowElapsed
                        tamperGuard.clearLockedAppContext()
                    } else if (longPressedTexts.isNotEmpty()) {
                        tamperGuard.lastShieldGuardContextElapsedMs = 0L
                        tamperGuard.trackLauncherLongPress(checkPkg, longPressedTexts, nowElapsed)
                    }
                }
            }

            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                val activePkg = currentForegroundPackage.ifBlank { eventPkg }
                if (AntiTamperDetector.isTamperSurfacePackage(eventPkg) ||
                    AntiTamperDetector.isTamperSurfacePackage(activePkg)
                ) {
                    if (nowElapsed - tamperGuard.lastSettingsScanElapsedMs < SETTINGS_SCAN_THROTTLE_MS) return
                    tamperGuard.lastSettingsScanElapsedMs = nowElapsed
                    val checkPkg = if (AntiTamperDetector.isTamperSurfacePackage(eventPkg)) eventPkg else activePkg
                    val isLauncher = AntiTamperDetector.isLauncherPackage(checkPkg)
                    val uiContext = screenReader.extractCombinedUiContext(
                        event = event,
                        includeAllWindows = !isLauncher,
                        isTamperSurface = true,
                        targetTamperPackage = checkPkg
                    )
                    tamperGuard.trackShieldGuardSettingsContext(checkPkg, uiContext, nowElapsed)
                    tamperGuard.checkAntiTamper(checkPkg, uiContext, nowElapsed)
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
                    val clickedTexts = screenReader.extractClickedNodeTexts(event)
                    val removalCheckPkg = when {
                        AntiTamperDetector.isSettingsOrInstallerPackage(eventPkg) -> eventPkg
                        AntiTamperDetector.isPlayStorePackage(eventPkg) -> eventPkg
                        AntiTamperDetector.isLauncherPackage(eventPkg) -> eventPkg
                        else -> activePkg
                    }
                    val uiContext = screenReader.extractCombinedUiContext(
                        event = event,
                        includeAllWindows = !AntiTamperDetector.isLauncherPackage(removalCheckPkg),
                        isTamperSurface = true,
                        targetTamperPackage = removalCheckPkg
                    )
                    tamperGuard.trackShieldGuardSettingsContext(removalCheckPkg, uiContext, nowElapsed)
                    val allowChildRemovalTrigger = prefs.isTamperBypassActive() ||
                        !prefs.isTamperGuardSetupActive()
                    if (allowChildRemovalTrigger) {
                        if (AntiTamperDetector.isPostPinRemovalConfirmation(
                                packageName = removalCheckPkg,
                                clickedTexts = clickedTexts,
                                screenTexts = uiContext.textsAndDescriptions,
                                isTamperBypassActive = true,
                                lastShieldGuardContextElapsedMs = tamperGuard.lastShieldGuardContextElapsedMs,
                                nowElapsedMs = nowElapsed,
                                includeStealthAlias = stealthActive
                            )
                        ) {
                            tamperGuard.triggerChildRemovalUnlink(prefs, nowElapsed)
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
                        if (!tamperGuard.stopProtectedRowClick(eventPkg, clickedTexts, uiContext, nowElapsed)) {
                            tamperGuard.checkAntiTamper(checkPkg, uiContext, nowElapsed)
                        }
                    } else if (
                        AntiTamperDetector.isLauncherTamperActionClick(
                            packageName = eventPkg,
                            clickedTexts = clickedTexts,
                            isSetupComplete = prefs.isTamperGuardSetupActive(),
                            isTamperBypassActive = prefs.isTamperBypassActive(),
                            lastShieldGuardContextElapsedMs = tamperGuard.lastShieldGuardContextElapsedMs,
                            nowElapsedMs = nowElapsed,
                            includeStealthAlias = stealthActive
                        )
                    ) {
                        tamperGuard.triggerAntiTamperPrompt(
                            pkg = eventPkg,
                            actionLabel = "app uninstall",
                            nowElapsed = nowElapsed
                        )
                    } else if (!tamperGuard.stopLockedAppLauncherClick(eventPkg, clickedTexts, nowElapsed)) {
                        tamperGuard.checkAntiTamper(eventPkg, uiContext, nowElapsed)
                    }
                } else if (!protectionPaused && BrowserGuardDetector.isBrowserOrSearchPackage(activePkg)) {
                    if (nowElapsed - lastBrowserScanElapsedMs >= BROWSER_SCAN_THROTTLE_MS) {
                        lastBrowserScanElapsedMs = nowElapsed
                        val uiContext = screenReader.extractCombinedUiContext(event, includeAllWindows = true, isBrowserContext = true)
                        browserGuard.checkBrowserGuardAsync(activePkg, uiContext)
                    }
                } else if (!protectionPaused) {
                    if (SocialAppCatalog.isShortFormCapablePackage(eventPkg)) {
                        // Catch taps on PiP mini-window Next/Pause/Play controls for blocked or limit-exceeded apps
                        mediaControl.handlePipControlInteractionAsync(nowElapsed, eventPkg)
                    }
                    val clickTargetPkg = when {
                        reelsGuard.isReelsTrackingPackage(eventPkg) -> eventPkg
                        reelsGuard.isReelsTrackingPackage(activePkg) -> activePkg
                        else -> ""
                    }
                    if (clickTargetPkg.isNotBlank() && !prefs.isContentOverrideActive(clickTargetPkg)) {
                        reelsGuard.scheduleDelayedReelsRescan(clickTargetPkg, 320L)
                    }
                    if (SocialAppCatalog.canonicalPackageFor(eventPkg) == ChildDevicePolicy.YOUTUBE_PACKAGE &&
                        container.policyEnforcementCoordinator.overlayLockManager.currentMode() !=
                        com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                    ) {
                        if (studyGuard.isLikelyYouTubePlayTap(event)) {
                            studyGuard.checkYouTubeStudyModeAsync(eventPkg, fromPlayOrTap = true)
                        } else {
                            studyGuard.scheduleDelayedYouTubeStudyRescan(eventPkg, 520L)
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
                        val uiContext = screenReader.extractCombinedUiContext(event, includeAllWindows = true, isBrowserContext = true)
                        browserGuard.checkBrowserGuardAsync(targetPkg, uiContext, isActivelyTyping = true)
                    }
                } else if (AntiTamperDetector.isPlayStorePackage(activePkg) ||
                    AntiTamperDetector.isPlayStorePackage(eventPkg)
                ) {
                    if (nowElapsed - tamperGuard.lastSettingsScanElapsedMs >= SETTINGS_SCAN_THROTTLE_MS) {
                        tamperGuard.lastSettingsScanElapsedMs = nowElapsed
                        val targetPkg = if (AntiTamperDetector.isPlayStorePackage(eventPkg)) eventPkg else activePkg
                        val uiContext = screenReader.extractCombinedUiContext(
                            event = event,
                            includeAllWindows = true,
                            isTamperSurface = true,
                            targetTamperPackage = targetPkg
                        )
                        tamperGuard.checkAntiBypass(targetPkg, uiContext, nowElapsed)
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
                    if (nowElapsed - tamperGuard.lastSettingsScanElapsedMs < SETTINGS_SCAN_THROTTLE_MS) {
                        return
                    }
                    tamperGuard.lastSettingsScanElapsedMs = nowElapsed
                    val checkPkg = if (
                        AntiTamperDetector.isSettingsOrInstallerPackage(eventPkg) ||
                        AntiTamperDetector.isPlayStorePackage(eventPkg) ||
                        AntiTamperDetector.isLauncherPackage(eventPkg)
                    ) {
                        eventPkg
                    } else {
                        activePkg
                    }
                    val uiContext = screenReader.extractCombinedUiContext(
                        event = event,
                        includeAllWindows = !AntiTamperDetector.isLauncherPackage(checkPkg),
                        isTamperSurface = true,
                        targetTamperPackage = checkPkg
                    )
                    tamperGuard.trackShieldGuardSettingsContext(checkPkg, uiContext, nowElapsed)
                    tamperGuard.checkAntiTamper(checkPkg, uiContext, nowElapsed)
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
                val reelsTargetPkg = if (reelsGuard.isReelsTrackingPackage(eventPkg)) eventPkg else activePkg
                if (BrowserGuardDetector.isBrowserOrSearchPackage(browserTargetPkg)) {
                    if (nowElapsed - lastBrowserScanElapsedMs >= BROWSER_SCAN_THROTTLE_MS) {
                        lastBrowserScanElapsedMs = nowElapsed
                        val uiContext = screenReader.extractCombinedUiContext(event, includeAllWindows = true, isBrowserContext = true)
                        browserGuard.checkBrowserGuardAsync(browserTargetPkg, uiContext)
                    }
                } else if (reelsGuard.isReelsTrackingPackage(reelsTargetPkg)) {
                    if ((currentForegroundPackage.isBlank() ||
                            SocialAppCatalog.canonicalPackageFor(currentForegroundPackage) != SocialAppCatalog.canonicalPackageFor(reelsTargetPkg)) &&
                        isFocusedApplicationWindow(reelsTargetPkg)
                    ) {
                        currentForegroundPackage = reelsTargetPkg
                    }
                    if (nowElapsed - lastReelsScanElapsedMs >= CONTENT_SCAN_THROTTLE_MS) {
                        lastReelsScanElapsedMs = nowElapsed
                        val feedNodes = ArrayList<FeedNode>()
                        val uiContext = screenReader.extractReelsUiContextForEvent(reelsTargetPkg, event, feedNodes)
                        // A busy app can take seconds to answer. Leave it as long a break afterwards, or the
                        // events that queued up meanwhile would each read the whole screen again.
                        val readMs = SystemClock.elapsedRealtime() - nowElapsed
                        if (readMs > CONTENT_SCAN_THROTTLE_MS) {
                            lastReelsScanElapsedMs = nowElapsed + readMs + minOf(readMs, SLOW_SCAN_BREAK_MAX_MS) -
                                CONTENT_SCAN_THROTTLE_MS
                        }
                        reelsGuard.trackFeedReel(reelsTargetPkg, uiContext, feedNodes, nowElapsed)
                        val wasRecentlyShort = reelsGuard.reelsDetector.isRecentlyInShortFormContext(reelsTargetPkg, nowElapsed)
                        if (reelsGuard.reelsDetector.isExplicitNonReelsContext(reelsTargetPkg, uiContext)) {
                            reelsGuard.dismissReelsLimitOverlayIfFor(reelsTargetPkg)
                        }
                        if (reelsGuard.reelsDetector.checkContentAdvanceAndShouldCount(
                                packageName = reelsTargetPkg,
                                uiContext = uiContext,
                                nowElapsedMs = nowElapsed
                            )
                        ) {
                            val (isFirst, sig) = reelsGuard.reelsDetector.consumeLastCountedShortInfo()
                            reelsGuard.recordReelWatchedAndEnforce(reelsTargetPkg, nowElapsed, fromFirstReel = isFirst, shortSig = sig)
                        } else {
                            val isNowShort = reelsGuard.reelsDetector.isRecentlyInShortFormContext(reelsTargetPkg, nowElapsed)
                            if (isNowShort && (!wasRecentlyShort || nowElapsed - lastReelsLimitCheckElapsedMs >= 350L)) {
                                lastReelsLimitCheckElapsedMs = nowElapsed
                                reelsGuard.checkReelsLimitReachedAsync(reelsTargetPkg)
                            }
                        }
                        if (SocialAppCatalog.canonicalPackageFor(reelsTargetPkg) == ChildDevicePolicy.YOUTUBE_PACKAGE &&
                            container.policyEnforcementCoordinator.overlayLockManager.currentMode() !=
                            com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                        ) {
                            if (nowElapsed - studyGuard.lastStudyCheckElapsedMs >= 350L) {
                                studyGuard.lastStudyCheckElapsedMs = nowElapsed
                                studyGuard.checkYouTubeStudyModeAsync(reelsTargetPkg, fromPlayOrTap = false)
                            } else {
                                studyGuard.scheduleDelayedYouTubeStudyRescan(reelsTargetPkg, 220L, replaceExisting = false)
                            }
                        }
                    } else if (!prefs.isContentOverrideActive(reelsTargetPkg) &&
                        !reelsGuard.reelsDetector.isRecentlyInShortFormContext(reelsTargetPkg, nowElapsed)
                    ) {
                        reelsGuard.scheduleDelayedReelsRescan(reelsTargetPkg, 240L)
                    } else if (lastReelsScanElapsedMs > nowElapsed) {
                        studyGuard.scheduleDelayedYouTubeStudyRescan(reelsTargetPkg, 220L, replaceExisting = false)
                    }
                }
            }

            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                if (protectionPaused) return
                val activePkg = eventPkg
                if (!reelsGuard.isReelsTrackingPackage(activePkg)) return
                if ((currentForegroundPackage.isBlank() ||
                        SocialAppCatalog.canonicalPackageFor(currentForegroundPackage) != SocialAppCatalog.canonicalPackageFor(activePkg)) &&
                    isFocusedApplicationWindow(activePkg)
                ) {
                    currentForegroundPackage = activePkg
                }
                val personalUse = prefs.isPersonalUse()
                // Reading a large screen can take longer than the time to the next event. Once they
                // queue up, the screen that was just read is used again instead of falling further behind.
                val eventAgeMs = (SystemClock.uptimeMillis() - event.eventTime).coerceIn(0L, 5_000L)
                val uiContext = lastScrollScreen?.takeIf {
                    eventAgeMs > SCROLL_BACKLOG_MS && lastScrollScreenPackage == activePkg &&
                        (nowElapsed - lastScrollScreenElapsedMs < SCROLL_SCREEN_REUSE_MS ||
                            nowElapsed - eventAgeMs < lastScrollReadStartedElapsedMs)
                } ?: run {
                    val feedNodes = ArrayList<FeedNode>()
                    screenReader.extractReelsUiContextForEvent(activePkg, event, feedNodes).also {
                        reelsGuard.trackFeedReel(activePkg, it, feedNodes, nowElapsed)
                        lastScrollScreen = it
                        lastScrollScreenPackage = activePkg
                        lastScrollReadStartedElapsedMs = nowElapsed
                        lastScrollScreenElapsedMs = SystemClock.elapsedRealtime()
                    }
                }
                val scrollDeltaX = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) event.scrollDeltaX else 0
                val scrollDeltaY = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) event.scrollDeltaY else 0
                val shouldCount = reelsGuard.reelsDetector.shouldCountReelScroll(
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
                    requireVerticalMovement = personalUse,
                    eventTimeMs = nowElapsed - eventAgeMs
                )
                val overtaken = reelsGuard.reelsDetector.takeOvertakenScroll()
                if (overtaken) {
                    val (_, sig) = reelsGuard.reelsDetector.consumeLastCountedShortInfo()
                    reelsGuard.recordReelWatchedAndEnforce(activePkg, nowElapsed, countedLate = true, shortSig = sig)
                }
                if (shouldCount) {
                    reelsGuard.onReelScrolled(activePkg, nowElapsed)
                } else if (reelsGuard.reelsDetector.isRecentlyInShortFormContext(activePkg, nowElapsed) &&
                    nowElapsed - lastReelsLimitCheckElapsedMs >= 350L
                ) {
                    lastReelsLimitCheckElapsedMs = nowElapsed
                    reelsGuard.checkReelsLimitReachedAsync(activePkg)
                }
                if (SocialAppCatalog.canonicalPackageFor(activePkg) == ChildDevicePolicy.YOUTUBE_PACKAGE &&
                    reelsGuard.reelsDetector.isRecentlyInShortFormContext(activePkg, nowElapsed)
                ) {
                    studyGuard.scheduleDelayedYouTubeStudyRescan(activePkg, 160L)
                }
            }

            else -> Unit
        }
    }

    internal fun refreshForegroundPackageFromWindows(): String? {
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        var focusedPkg: String? = null
        runCatching {
            windows?.forEach { win ->
                if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION || !win.isFocused) return@forEach
                if (mediaControl.isMiniFloatingPipWindow(win)) return@forEach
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

    internal fun isFocusedApplicationWindow(targetPkg: String): Boolean {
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
                if (mediaControl.isMiniFloatingPipWindow(win)) return@forEach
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

    private fun handleWindowOrContentCheck(
        pkg: String,
        uiContext: ScreenUiContext,
        nowElapsed: Long,
        reelsUiContext: ScreenUiContext = uiContext
    ) {
        val isSettingsOrPlay = AntiTamperDetector.isSettingsOrInstallerPackage(pkg) ||
            AntiTamperDetector.isPlayStorePackage(pkg)
        if (isSettingsOrPlay) {
            tamperGuard.checkAntiTamper(pkg, uiContext, nowElapsed)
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
            if (isPhoneLockedNow(policy, now, scheduleState.isBedtimeLocked)) {
                container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeeded(policy)
                return@launch
            }

            val blockedSet = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, now)
            val canonicalPkg = SocialAppCatalog.canonicalPackageFor(pkg)
            if ((pkg in blockedSet || canonicalPkg in blockedSet) && !container.preferences.isContentOverrideActive(pkg)) {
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
                    tamperGuard.triggerAntiTamperPrompt(pkg, bypass.actionLabel, nowElapsed)
                    return@launch
                }
            }

            if (enforceExceededTimeLimitIfNeeded(policy, pkg, now)) return@launch

            if (BrowserGuardDetector.isBrowserOrSearchPackage(pkg) &&
                !container.preferences.isContentOverrideActive(pkg)
            ) {
                browserGuard.evaluateBrowserPolicyAndBlock(pkg, uiContext, policy, currentReels, perAppCounts, now)
            }

            if (reelsGuard.isReelsTrackingPackage(pkg) && !container.preferences.isContentOverrideActive(pkg)) {
                val confirmedNow = reelsGuard.reelsDetector.updateConfirmedContext(
                    packageName = pkg,
                    uiContext = reelsUiContext,
                    nowElapsedMs = nowElapsed
                )
                val explicitNonReels = !confirmedNow &&
                    reelsGuard.reelsDetector.isExplicitNonReelsContext(pkg, reelsUiContext)
                if (explicitNonReels) {
                    mainHandler.post { reelsGuard.dismissReelsLimitOverlayIfFor(pkg) }
                }
                val emptyReelsContext = reelsUiContext.viewIds.isEmpty() && reelsUiContext.textsAndDescriptions.isEmpty()
                val inShortForm = confirmedNow ||
                    (emptyReelsContext && reelsGuard.reelsDetector.isRecentlyInShortFormContext(pkg, nowElapsed))
                if (inShortForm && policy.isReelsLimitExceededForApp(pkg, currentReels, perAppCounts, now)) {
                    val (effectiveLimit, effectiveCount) = policy.resolvedReelsLimitAndCount(
                        pkg,
                        currentReels,
                        perAppCounts,
                        now
                    )
                    reelsGuard.enforceReelsLimitExceeded(policy.childDeviceId, effectiveLimit, effectiveCount, pkg)
                    return@launch
                }
                val onShortVideos = inShortForm || SocialAppCatalog.findByPackage(pkg) in SALAH_PURE_SHORT_FORM_APPS
                val activeSalah = policy.activeSalahPause(now)
                if (activeSalah != null && onShortVideos) {
                    reelsGuard.enforceSalahFocusPause(pkg, activeSalah, now)
                    return@launch
                }
                // The break is from short videos only; the feed and long videos of the same app stay open.
                if (onShortVideos && policy.isMindfulBreakActive(now)) {
                    reelsGuard.enforceMindfulBreak(policy.mindfulBreakUntilMs)
                    return@launch
                }
                if (SocialAppCatalog.canonicalPackageFor(pkg) == ChildDevicePolicy.YOUTUBE_PACKAGE &&
                    policy.isYoutubeStudyFilterActive() &&
                    container.policyEnforcementCoordinator.overlayLockManager.currentMode() !=
                    com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                ) {
                    studyGuard.evaluateYouTubeStudyMode(pkg, fromPlayOrTap = false)
                }
            } else if (!container.preferences.isContentOverrideActive(pkg) &&
                container.usageStatsCollector.isInstalledGame(pkg)
            ) {
                val activeSalah = policy.activeSalahPause(now)
                if (activeSalah != null) {
                    reelsGuard.enforceSalahFocusPause(pkg, activeSalah, now)
                    return@launch
                }
            }
        }
    }

    /** False for the minutes after the lock was opened with the PIN; the other limits apply then as usual. */
    private fun isPhoneLockedNow(policy: ChildDevicePolicy, now: Long, bedtime: Boolean): Boolean =
        policy.isAnyDeviceLockActive(now, bedtime) &&
            !container.preferences.isLocalEmergencyUnlockActive(policy.isDeviceLocked, policy.lockUpdatedAt, now)

    private fun checkForegroundAppLockedOrBlockedAsync(pkg: String) {
        if (pkg.isBlank() || pkg == packageName) return
        val appObj = application as? GuardianApplication ?: return
        val prefs = appObj.container.preferences
        if (!prefs.isProtectionEnabled() || prefs.isContentOverrideActive(pkg)) return
        serviceScope.launch {
            val snapshot = loadActiveLocalPolicySnapshot() ?: return@launch
            val policy = snapshot.policy
            val now = System.currentTimeMillis()
            val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
            if (isPhoneLockedNow(policy, now, scheduleState.isBedtimeLocked)) {
                container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeeded(policy)
                return@launch
            }
            val blockedSet = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, now)
            val canonicalPkg = SocialAppCatalog.canonicalPackageFor(pkg)
            if ((pkg in blockedSet || canonicalPkg in blockedSet) && !container.preferences.isContentOverrideActive(pkg)) {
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
                        tamperGuard.triggerAntiTamperPrompt(pkg, bypass.actionLabel, SystemClock.elapsedRealtime())
                        return@launch
                    }
                }
                if (enforceExceededTimeLimitIfNeeded(policy, pkg, now)) return@launch
                val trackingReels = reelsGuard.isReelsTrackingPackage(pkg)
                val today = if (trackingReels) snapshot.usageDao.getByDate(AppPreferences.todayDateKey(now)) else null
                val totalReels = today?.dailyReelsCount ?: 0
                val perAppMap = today?.perAppReelsMap().orEmpty()
                val reelsExceeded = trackingReels &&
                    !container.preferences.isContentOverrideActive(pkg) &&
                    policy.isReelsLimitExceededForApp(pkg, totalReels, perAppMap, now)
                val inShortFormContext = trackingReels && if (reelsExceeded) {
                    reelsGuard.confirmShortFormScreen(pkg, SystemClock.elapsedRealtime())
                } else {
                    reelsGuard.reelsDetector.isRecentlyInShortFormContext(pkg, SystemClock.elapsedRealtime())
                }
                val isPureShortForm = SocialAppCatalog.findByPackage(pkg) in SALAH_PURE_SHORT_FORM_APPS
                if ((inShortFormContext || isPureShortForm) &&
                    !container.preferences.isContentOverrideActive(pkg)
                ) {
                    if (inShortFormContext && reelsExceeded) {
                        val (effectiveLimit, effectiveCount) = policy.resolvedReelsLimitAndCount(
                            pkg,
                            totalReels,
                            perAppMap,
                            now
                        )
                        reelsGuard.enforceReelsLimitExceeded(policy.childDeviceId, effectiveLimit, effectiveCount, pkg)
                        return@launch
                    }
                    val activeSalah = policy.activeSalahPause(now)
                    if (activeSalah != null) {
                        reelsGuard.enforceSalahFocusPause(pkg, activeSalah, now)
                        return@launch
                    }
                    if (policy.isMindfulBreakActive(now)) {
                        reelsGuard.enforceMindfulBreak(policy.mindfulBreakUntilMs)
                        return@launch
                    }
                } else if (reelsExceeded) {
                    mainHandler.post { reelsGuard.scheduleDelayedReelsRescan(pkg, 300L) }
                } else if (!container.preferences.isContentOverrideActive(pkg) &&
                    container.usageStatsCollector.isInstalledGame(pkg)
                ) {
                    val activeSalah = policy.activeSalahPause(now)
                    if (activeSalah != null) {
                        reelsGuard.enforceSalahFocusPause(pkg, activeSalah, now)
                        return@launch
                    }
                }
            }
            mediaControl.evictBlockedPipIfOpen(policy, now)
        }
    }

    private suspend fun enforceExceededTimeLimitIfNeeded(
        policy: com.example.app.domain.model.ChildDevicePolicy,
        pkg: String,
        now: Long
    ): Boolean {
        val prefs = container.preferences
        if (!prefs.isProtectionEnabled() || prefs.isContentOverrideActive(pkg)) return false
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

    private fun isBrowserWindowVisible(): Boolean = runCatching { windows }.getOrNull().orEmpty().any { window ->
        val root = runCatching { window.root }.getOrNull() ?: return@any false
        BrowserGuardDetector.isBrowserOrSearchPackage(root.packageName?.toString().orEmpty()).also {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }
    }

    internal fun isPackageInForegroundOrWindow(targetPkg: String): Boolean {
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

    /** Split screen or a pop-up window: touching the other app does not close the player next to it. */
    private fun isPlayerBesideApp(nextPkg: String): Boolean {
        val player = reelsGuard.reelsDetector.playerPackage()
        if (player.isBlank() || reelsGuard.isReelsTrackingPackage(nextPkg)) return false
        val screen = resources.displayMetrics.let { it.widthPixels.toLong() * it.heightPixels }
        val bounds = android.graphics.Rect()
        val appWindows = runCatching { windows }.getOrNull().orEmpty()
        val divided = appWindows.any { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER }
        return appWindows.any { win ->
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION || mediaControl.isMiniFloatingPipWindow(win)) return@any false
            win.getBoundsInScreen(bounds)
            if (!divided && bounds.width().toLong() * bounds.height() > screen * 8 / 10) return@any false
            val root = runCatching { win.root }.getOrNull() ?: return@any false
            val pkg = root.packageName?.toString().orEmpty()
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
            SocialAppCatalog.canonicalPackageFor(pkg) == player
        }
    }

    internal fun isKeyboardVisible(): Boolean =
        runCatching { windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } }.getOrDefault(false)

    /** Reopens [pkg] on its first screen, dropping whatever page it was on. */
    internal fun openAppFresh(pkg: String): Boolean = runCatching {
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return false
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        true
    }.getOrDefault(false)

    internal fun isSystemOverlayOrInputPackage(pkg: String): Boolean {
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
            // Game Booster draws its buttons over the app that is really open.
            pkg == "com.samsung.android.game.gametools" ||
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
                studyGuard.clearTransientStudyPauseState()
                return@post
            }
            val fgPkg = currentForegroundPackage.ifBlank { refreshForegroundPackageFromWindows().orEmpty() }
            if (fgPkg.isBlank() || fgPkg == packageName || isSystemOverlayOrInputPackage(fgPkg)) {
                return@post
            }
            checkForegroundAppLockedOrBlockedAsync(fgPkg)
            if (SocialAppCatalog.canonicalPackageFor(fgPkg) == ChildDevicePolicy.YOUTUBE_PACKAGE) {
                studyGuard.checkYouTubeStudyModeAsync(fgPkg, fromPlayOrTap = false)
            } else if (BrowserGuardDetector.isBrowserOrSearchPackage(fgPkg)) {
                val root = runCatching { rootInActiveWindow }.getOrNull()
                try {
                    val rootPkg = root?.packageName?.toString()?.takeIf { it.isNotBlank() } ?: fgPkg
                    if (BrowserGuardDetector.isBrowserOrSearchPackage(rootPkg)) {
                        val uiContext = screenReader.extractWindowHierarchyUiContext(root)
                        if (uiContext.textsAndDescriptions.isNotEmpty() || uiContext.inputOrUrlTexts.isNotEmpty()) {
                            browserGuard.checkBrowserGuardAsync(rootPkg, uiContext, isActivelyTyping = false)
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
        mediaControl.abandonPendingAudioFocus()
        if (activeInstance == null) {
            container.policyEnforcementCoordinator.overlayLockManager.playbackSilencer.evictBehindPopup = null
        }
        if (container.policyEnforcementCoordinator.overlayLockManager.currentMode() !=
            com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
        ) {
            studyGuard.studySessionState.clearTransientState()
        }
        tamperGuard.pendingTamperRescanRunnable?.let { mainHandler.removeCallbacks(it) }
        tamperGuard.pendingTamperRescanRunnable = null
        reelsGuard.stopSettling()
        reelsGuard.pendingReelsRescanRunnable?.let { mainHandler.removeCallbacks(it) }
        reelsGuard.pendingReelsRescanRunnable = null
        studyGuard.pendingYouTubeStudyRescanRunnable?.let { mainHandler.removeCallbacks(it) }
        studyGuard.pendingYouTubeStudyRescanRunnable = null
        besideAppWatchJob?.cancel()
        timeLimitWatchJob?.cancel()
        reelsGuard.reelsPolicyWatchJob?.cancel()
        foregroundWatchJob?.cancel()
        studyGuard.youtubeStudyPlaybackWatchJob?.cancel()
        studyGuard.stopListeningForPlayback()
        personalUsageCounterJob?.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        personalUsageCounter?.hide()
        super.onDestroy()
    }

    companion object {
        internal const val MAX_INSPECTED_NODES = 140
        internal val SHORTS_TAP_TARGET_IDS = listOf(
            "reel_watch_player", "reel_player_page_container", "reel_player_overlay_container",
            "reel_player_overlay", "shorts_video_player", "shorts_watch_player"
        )

        @Volatile
        private var activeInstance: GuardianAccessibilityService? = null

        /** For windows that only an accessibility service can put above the status bar. */
        internal fun windowContext(): android.content.Context? = activeInstance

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

        internal val sharedStudySessionState = YouTubeStudySessionState()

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
        internal const val MAX_INSPECTED_DEPTH = 12
        private const val CONTENT_SCAN_THROTTLE_MS = 220L
        private const val SLOW_SCAN_BREAK_MAX_MS = 1_500L
        private const val SCROLL_BACKLOG_MS = 250L
        private const val OUTDATED_EVENT_MS = 500L
        private const val CAPTION_REQUEST_INTERVAL_MS = 10_000L
        private const val SCROLL_SCREEN_REUSE_MS = 400L
        private const val BROWSER_SCAN_THROTTLE_MS = 180L
        internal const val SETTINGS_SCAN_THROTTLE_MS = 120L
        internal const val POWER_MENU_SCAN_THROTTLE_MS = 150L
        internal const val POWER_MENU_CLOSE_CHECK_MS = 400L
        internal const val POWER_MENU_CLOSE_TRIES = 4
        private const val FOREGROUND_BLOCK_CHECK_MS = 500L
        internal const val MINDFUL_BREAK_DURATION_MS = 5 * 60_000L
        internal const val TAMPER_UNLOCK_DURATION_MS = 3 * 60_000L
        internal const val STORE_SOFT_BLOCK_INTERVAL_MS = 700L
        internal const val TAMPER_ALERT_COOLDOWN_MS = 15_000L
        internal const val BROWSER_ALERT_COOLDOWN_MS = 60_000L
        internal val COMMENT_HEADER_COUNT_REGEX = Regex("""^(?:comments?|মন্তব্য)\s+[\d০-৯.,]+[kmb]?(?:\s|$).*""")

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

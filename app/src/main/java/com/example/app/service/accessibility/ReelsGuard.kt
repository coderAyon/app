package com.example.app.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.SystemClock
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ChildTelemetryGate
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.domain.model.SocialApp
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.MINDFUL_BREAK_DURATION_MS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Counts watched Reels and applies the Reels limit, the doomscroll break and the prayer pause. */
internal class ReelsGuard(private val service: GuardianAccessibilityService) {

    internal val reelsDetector = ReelsDetector()
    private val reelsCountMutex = Mutex()
    internal val feedReelTracker = FeedReelTracker()
    private var pendingFeedReelRunnable: Runnable? = null

    private var settleReelRunnable: Runnable? = null

    @Volatile
    internal var pendingReelsRescanRunnable: Runnable? = null

    internal var reelsPolicyWatchJob: Job? = null

    internal fun isReelsTrackingPackage(pkg: String): Boolean =
        SocialAppCatalog.isShortFormCapablePackage(pkg) &&
            !BrowserGuardDetector.isBrowserOrSearchPackage(pkg) &&
            !service.container.usageStatsCollector.isInstalledGame(pkg)

    @Volatile
    private var lastReelsLimitAlertDate: String = ""

    @Volatile
    private var lastReelRemoteSyncElapsedMs: Long = 0L

    @Volatile
    internal var trailingReelSyncJob: Job? = null

    private val reelsAlertLock = Any()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal fun startReelsPolicyWatch() {
        reelsPolicyWatchJob?.cancel()
        reelsPolicyWatchJob = service.serviceScope.launch {
            val prefs = service.container.preferences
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
                val db = service.container.database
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
                if (!policy.isEffectiveProtectionOn()) {
                    return@collectLatest
                }
                val totalCount = todayUsage?.dailyReelsCount ?: 0
                val perAppMap = todayUsage?.perAppReelsMap().orEmpty()
                val targetPkg = withContext(Dispatchers.Main) {
                    service.currentForegroundPackage.ifBlank {
                        service.refreshForegroundPackageFromWindows().orEmpty()
                    }
                }
                if (targetPkg.isBlank() || !isReelsTrackingPackage(targetPkg) || prefs.isContentOverrideActive(targetPkg)) return@collectLatest
                if (!withContext(Dispatchers.Main) { service.isPackageInForegroundOrWindow(targetPkg) }) return@collectLatest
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

    internal suspend fun confirmShortFormScreen(targetPkg: String, nowElapsed: Long): Boolean {
        val screenResult = withContext(Dispatchers.Main) {
            if (!service.isPackageInForegroundOrWindow(targetPkg)) return@withContext false
            val root = runCatching { service.rootInActiveWindow }.getOrNull()
            val uiContext = try {
                service.screenReader.extractReelsUiContext(targetPkg = targetPkg, root = root)
            } finally {
                if (root != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    @Suppress("DEPRECATION")
                    runCatching { root.recycle() }
                }
            }
            val confirmed = reelsDetector.updateConfirmedContext(targetPkg, uiContext, nowElapsed)
            when {
                confirmed -> true
                reelsDetector.isExplicitNonReelsContext(targetPkg, uiContext) -> false
                uiContext.viewIds.isEmpty() && uiContext.textsAndDescriptions.isEmpty() ->
                    reelsDetector.isRecentlyInShortFormContext(targetPkg, nowElapsed)
                else -> false
            }
        }
        return screenResult
    }

    internal fun scheduleDelayedReelsRescan(pkg: String, delayMs: Long, remainingPasses: Int = 2) {
        if (pkg.isBlank() || !isReelsTrackingPackage(pkg)) return
        pendingReelsRescanRunnable?.let { service.mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingReelsRescanRunnable = null
            val prefs = service.container.preferences
            val mandatoryLocked = service.container.policyEnforcementCoordinator.overlayLockManager.isMandatoryLockActive()
            val protectionPaused = !prefs.isProtectionEnabled() || prefs.isContentOverrideActive(pkg) || mandatoryLocked
            if (protectionPaused || !prefs.isLocalProtectionDevice() || !prefs.isChildSetupComplete()) {
                return@Runnable
            }
            if (!service.isPackageInForegroundOrWindow(pkg)) return@Runnable
            val root = runCatching { service.rootInActiveWindow }.getOrNull()
            val uiContext = try {
                service.screenReader.extractReelsUiContext(targetPkg = pkg, root = root)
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
            )
            if (reelsDetector.isExplicitNonReelsContext(pkg, uiContext)) {
                dismissReelsLimitOverlayIfFor(pkg)
                return@Runnable
            }
            val stickyActive = inShortForm || reelsDetector.isRecentlyInShortFormContext(pkg, nowElapsed)
            if (inShortForm) {
                if (reelsDetector.checkContentAdvanceAndShouldCount(pkg, uiContext, nowElapsed)) {
                    val (isFirst, sig) = reelsDetector.consumeLastCountedShortInfo()
                    recordReelWatchedAndEnforce(pkg, nowElapsed, fromFirstReel = isFirst, shortSig = sig)
                    return@Runnable
                }
                checkReelsLimitReachedAsync(pkg)
                val remainingFirstDwell = reelsDetector.remainingFirstReelDwellMs(pkg, nowElapsed)
                if (remainingFirstDwell > 0L) {
                    scheduleDelayedReelsRescan(pkg, remainingFirstDwell + 80L, remainingPasses = 1)
                }
            } else if (stickyActive) {
                checkReelsLimitReachedAsync(pkg)
            } else if (remainingPasses > 1) {
                scheduleDelayedReelsRescan(pkg, 600L, remainingPasses - 1)
            }
        }
        pendingReelsRescanRunnable = task
        service.mainHandler.postDelayed(task, delayMs)
    }

    @Volatile
    private var lastReelsLimitShownElapsedMs = 0L

    internal fun dismissReelsLimitOverlayIfFor(pkg: String) {
        // Ignore the brief non-Reels flash caused by sendBackFirst=true right before GLOBAL_ACTION_HOME.
        if (SystemClock.elapsedRealtime() - lastReelsLimitShownElapsedMs < 1_500L) return
        val lockMgr = service.container.policyEnforcementCoordinator.overlayLockManager
        if (lockMgr.currentMode() != com.example.app.service.monitor.LockOverlayMode.REELS_LIMIT_REACHED) return
        val canonicalPkg = SocialAppCatalog.canonicalPackageFor(pkg)
        val targetKey = lockMgr.currentTargetKey().substringBefore(':')
        if (targetKey.isBlank() || targetKey == canonicalPkg) {
            lockMgr.hideOverlay()
        }
    }

    /** Counts a Reel that plays between normal posts in the Facebook or Instagram feed. */
    internal fun trackFeedReel(pkg: String, uiContext: ScreenUiContext, nodes: List<FeedNode>, nowElapsed: Long) {
        val app = SocialAppCatalog.findByPackage(pkg) ?: return
        if (app != SocialApp.FACEBOOK && app != SocialApp.INSTAGRAM) return
        pendingFeedReelRunnable?.let { service.mainHandler.removeCallbacks(it) }
        pendingFeedReelRunnable = null
        if (service.container.policyEnforcementCoordinator.overlayLockManager.isShowing()) return
        val screen = ScreenSize.of(service)
        // The full-screen player already counts its own pages.
        val reel = if (reelsDetector.isShortFormFeed(app, uiContext)) null
        else FeedReelFinder.find(nodes, screen.width, screen.height, app)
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
                    val prefs = service.container.preferences
                    if (!prefs.isProtectionEnabled() || !service.isFocusedApplicationWindow(pkg)) return@Runnable
                    val root = runCatching { service.rootInActiveWindow }.getOrNull()
                    val latest = ArrayList<FeedNode>()
                    val latestContext = try {
                        service.screenReader.extractReelsUiContext(targetPkg = pkg, root = root, feedNodes = latest)
                    } finally {
                        if (root != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            @Suppress("DEPRECATION")
                            runCatching { root.recycle() }
                        }
                    }
                    trackFeedReel(pkg, latestContext, latest, SystemClock.elapsedRealtime())
                }
                pendingFeedReelRunnable = task
                service.mainHandler.postDelayed(task, FeedReelTracker.DWELL_MS / 2)
            }
        }
    }

    internal fun enforceSalahFocusPause(
        pkg: String,
        salahPause: com.example.app.domain.model.ActivePrayerPause,
        nowMs: Long
    ) {
        val minsLeft = (((salahPause.endsAtMillis - nowMs).coerceAtLeast(60_000L)) / 60_000L).coerceAtLeast(1L)
        val appName = service.container.usageStatsCollector.resolveAppLabel(pkg)
        service.mainHandler.post {
            val prefs = service.container.preferences
            val lockManager = service.container.policyEnforcementCoordinator.overlayLockManager
            if (!prefs.isProtectionEnabled() || prefs.isContentOverrideActive(pkg) || lockManager.isMandatoryLockActive()) {
                return@post
            }
            if (!service.isPackageInForegroundOrWindow(pkg)) return@post
            if (lockManager.isShowing()) return@post
            service.mediaControl.stopMediaAndExitToHome(targetPackage = pkg, sendBackFirst = true)
            lockManager.showAppBlocked(
                appName = "$appName (${salahPause.prayer.label} · ${minsLeft}m left)",
                targetPackage = SocialAppCatalog.canonicalPackageFor(pkg),
                studyModeActive = false,
                onReturnHome = {
                    service.mediaControl.stopMediaAndExitToHome(targetPackage = pkg, sendBackFirst = false, bypassCooldown = true)
                },
                onRequestBonusReels = { _, _ -> },
                onParentOverride = {
                    service.container.policyEnforcementCoordinator.grantShortOverrideBypass(pkg)
                }
            )
        }
    }

    internal fun checkReelsLimitReachedAsync(sourcePkg: String = "") {
        service.serviceScope.launch {
            val snapshot = service.loadActiveLocalPolicySnapshot() ?: return@launch
            val policy = snapshot.policy
            val now = System.currentTimeMillis()
            val canonicalSource = sourcePkg.takeIf { it.isNotBlank() }
                ?.let(SocialAppCatalog::canonicalPackageFor)
                .orEmpty()
            val canonicalFg = service.currentForegroundPackage.takeIf { it.isNotBlank() }
                ?.let(SocialAppCatalog::canonicalPackageFor)
                .orEmpty()
            if (canonicalSource.isNotBlank() &&
                canonicalFg.isNotBlank() &&
                canonicalFg != canonicalSource &&
                !service.isPackageInForegroundOrWindow(sourcePkg)
            ) {
                return@launch
            }

            val today = snapshot.usageDao.getByDate(AppPreferences.todayDateKey(now))
            val totalCount = today?.dailyReelsCount ?: 0
            val perAppMap = today?.perAppReelsMap().orEmpty()
            val checkPkg = sourcePkg.ifBlank { service.currentForegroundPackage }
            if (service.container.preferences.isContentOverrideActive(checkPkg)) return@launch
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

    /** Counts a page move once the page rests on another Reel; a page that springs back is not counted. */
    internal fun onReelScrolled(sourcePkg: String, nowElapsed: Long) {
        if (SocialAppCatalog.canonicalPackageFor(sourcePkg) == ChildDevicePolicy.YOUTUBE_PACKAGE) {
            service.studyGuard.studySessionState.cancelInFlightScan()
        }
        settleReelRunnable?.let { service.mainHandler.removeCallbacks(it) }
        val task = object : Runnable {
            override fun run() {
                val uiContext = if (service.isPackageInForegroundOrWindow(sourcePkg)) readReelsScreen(sourcePkg) else null
                val now = SystemClock.elapsedRealtime()
                if (reelsDetector.settleScroll(uiContext, now) == ReelsDetector.Settle.COUNT) {
                    val (_, sig) = reelsDetector.consumeLastCountedShortInfo()
                    recordReelWatchedAndEnforce(sourcePkg, now, countedLate = true, shortSig = sig)
                }
                if (reelsDetector.hasUnsettledScroll()) {
                    service.mainHandler.postDelayed(this, ReelsDetector.SETTLE_POLL_MS)
                } else {
                    settleReelRunnable = null
                }
            }
        }
        settleReelRunnable = task
        service.mainHandler.postDelayed(task, ReelsDetector.SETTLE_POLL_MS)
    }

    private fun readReelsScreen(pkg: String): ScreenUiContext {
        val root = runCatching { service.rootInActiveWindow }.getOrNull()
        return try {
            service.screenReader.extractReelsUiContext(targetPkg = pkg, root = root)
        } finally {
            if (root != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }
    }

    internal fun stopSettling() {
        settleReelRunnable?.let { service.mainHandler.removeCallbacks(it) }
        settleReelRunnable = null
    }

    internal fun recordReelWatchedAndEnforce(
        sourcePkg: String,
        nowElapsed: Long,
        countedLate: Boolean = false,
        fromFirstReel: Boolean = false,
        shortSig: String = ""
    ) {
        if (SocialAppCatalog.canonicalPackageFor(sourcePkg) == ChildDevicePolicy.YOUTUBE_PACKAGE) {
            service.studyGuard.studySessionState.onShortAdvanced(if (countedLate) 0L else nowElapsed)
        }
        val prefs = service.container.preferences
        val role = prefs.getRole()
        val database = service.container.database
        val policyDao = database.policyDao()
        val usageDao = database.dailyUsageDao()
        service.serviceScope.launch {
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
                if (fromFirstReel && shortSig.isNotBlank() && prefs.wasShortCountedRecently(canonicalPkg, shortSig, now)) {
                    return@withLock
                }
                val existingUsage = usageDao.getByDate(dateKey)
                if (prefs.getRole() != role || !prefs.isProtectionEnabled()) return@withLock
                val overrideActive = prefs.isContentOverrideActive(canonicalPkg)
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
                if (shortSig.isNotBlank()) prefs.markShortCounted(canonicalPkg, shortSig, now)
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
                    val appLabel = service.container.usageStatsCollector.resolveAppLabel(canonicalPkg)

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
                        if (shouldSendLimitAlert && service.container.preferences.isLocalProtectionDevice()) {
                            val isCustom = policy.customReelsLimitForPackage(canonicalPkg) != null
                            service.container.firebaseRepository.pushSecurityAlert(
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
                        if (service.container.preferences.isLocalProtectionDevice()) {
                            service.container.firebaseRepository.pushSecurityAlert(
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
                        role = service.container.preferences.getRole(),
                        isChildPaired = service.container.preferences.isChildPaired(),
                        isChildSetupComplete = service.container.preferences.isChildSetupComplete(),
                        isProtectionEnabled = service.container.preferences.isProtectionEnabled(),
                        policyProtectionEnabled = policy?.protectionEnabled
                    )
                ) {
                    if (forceRemoteSync || nowElapsed - lastReelRemoteSyncElapsedMs >= 1_000L) {
                        lastReelRemoteSyncElapsedMs = nowElapsed
                        trailingReelSyncJob?.cancel()
                        val activeAppName = service.container.usageStatsCollector.resolveAppLabel(canonicalPkg)
                        service.container.firebaseRepository.pushChildTelemetry(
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
        trailingReelSyncJob = service.serviceScope.launch {
            delay(1_500L)
            val policy = service.container.policyDao.getPolicy()?.toDomain()
            if (!ChildTelemetryGate.shouldStreamTelemetry(
                    role = service.container.preferences.getRole(),
                    isChildPaired = service.container.preferences.getRole() == AppRole.CHILD && service.container.preferences.isChildPaired(),
                    isChildSetupComplete = service.container.preferences.isChildSetupComplete(),
                    isProtectionEnabled = service.container.preferences.isProtectionEnabled(),
                    policyProtectionEnabled = policy?.protectionEnabled
                )
            ) {
                return@launch
            }
            val latest = service.container.dailyUsageDao.getByDate(dateKey) ?: return@launch
            lastReelRemoteSyncElapsedMs = SystemClock.elapsedRealtime()
            val appName = service.container.usageStatsCollector.resolveAppLabel(activePackage)
            service.container.firebaseRepository.pushChildTelemetry(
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

    internal fun enforceReelsLimitExceeded(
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
        service.mainHandler.post {
            val prefs = service.container.preferences
            val lockManager = service.container.policyEnforcementCoordinator.overlayLockManager
            if (!prefs.isProtectionEnabled() ||
                prefs.isContentOverrideActive(canonicalPkg) ||
                lockManager.isMandatoryLockActive()
            ) {
                return@post
            }
            val alreadyShowingThisReelsLock = lockManager.isShowing() &&
                lockManager.currentMode() == com.example.app.service.monitor.LockOverlayMode.REELS_LIMIT_REACHED &&
                lockManager.currentTargetKey() == expectedKey
            val canActivelyEvict = canonicalPkg.isNotBlank() && service.isPackageInForegroundOrWindow(canonicalPkg)
            if (!canActivelyEvict && !alreadyShowingThisReelsLock) {
                return@post
            }
            if (alreadyShowingThisReelsLock) {
                return@post
            }
            if (canActivelyEvict) {
                if (canonicalPkg.isNotBlank()) reelsDetector.clearShortFormContext(canonicalPkg)
                service.mediaControl.stopMediaAndExitToHome(targetPackage = canonicalPkg, sendBackFirst = true)
            }
            lastReelsLimitShownElapsedMs = SystemClock.elapsedRealtime()
            lockManager.showReelsLimitReached(
                reelsLimit = reelsLimit,
                dailyCount = currentCount,
                targetPackage = canonicalPkg,
                onReturnHome = {
                    service.mediaControl.lastEvictionElapsedMs = 0L
                    service.mediaControl.stopMediaAndExitToHome(
                        targetPackage = canonicalPkg,
                        sendBackFirst = false,
                        bypassCooldown = true
                    )
                },
                onRequestBonusReels = { customAmount, customReason ->
                    service.container.policyEnforcementCoordinator.requestCustomExtension(
                        childDeviceId = childDeviceId,
                        requestType = com.example.app.domain.model.BonusRequestType.REELS_EXTENSION,
                        requestedReels = customAmount,
                        requestedMinutes = 0,
                        reason = customReason.ifBlank { "Completed $currentCount/$reelsLimit Reels" },
                        targetPackage = canonicalPkg
                    )
                },
                onParentOverride = {
                    service.container.policyEnforcementCoordinator.grantShortOverrideBypass(canonicalPkg)
                }
            )
        }
    }

    // The break that was ended with the PIN. A policy read just before that would start it again.
    @Volatile
    private var endedBreakUntilMs = 0L

    internal fun enforceMindfulBreak(untilMs: Long) {
        service.mainHandler.post {
            if (untilMs <= endedBreakUntilMs) return@post
            if (!service.container.preferences.isProtectionEnabled() ||
                service.container.preferences.isContentOverrideActive(service.currentForegroundPackage) ||
                service.container.policyEnforcementCoordinator.overlayLockManager.isMandatoryLockActive()
            ) {
                return@post
            }
            if (service.container.policyEnforcementCoordinator.overlayLockManager.currentMode() ==
                com.example.app.service.monitor.LockOverlayMode.MINDFUL_BREAK
            ) {
                return@post
            }
            // Leaving a playing Short straight to Home would continue it in a floating window.
            service.mediaControl.stopMediaAndExitToHome(
                targetPackage = SocialAppCatalog.canonicalPackageFor(service.currentForegroundPackage),
                sendBackFirst = true,
                bypassCooldown = true
            )
            service.container.policyEnforcementCoordinator.overlayLockManager.showMindfulBreak(
                untilMs = untilMs,
                onReturnHome = { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) },
                onParentOverride = {
                    endedBreakUntilMs = untilMs
                    service.container.policyEnforcementCoordinator.endMindfulBreak()
                }
            )
        }
    }
}

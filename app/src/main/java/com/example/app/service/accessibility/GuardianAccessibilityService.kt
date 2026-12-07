package com.example.app.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.example.app.GuardianApplication
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.domain.model.SocialAppCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class GuardianAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val reelsDetector = ReelsDetector()

    @Volatile
    private var currentForegroundPackage: String = ""

    @Volatile
    private var lastTamperActionElapsedMs: Long = 0L

    @Volatile
    private var lastContentScanElapsedMs: Long = 0L

    @Volatile
    private var lastReelsLimitAlertDate: String = ""

    private val container by lazy { (application as GuardianApplication).container }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo?.apply {
            flags = flags or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val prefs = container.preferences
        if (prefs.getRole() != AppRole.CHILD || !prefs.isChildPaired()) return

        val eventPkg = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return
        if (eventPkg == packageName || isSystemOverlayOrInputPackage(eventPkg)) return

        val nowElapsed = SystemClock.elapsedRealtime()

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                currentForegroundPackage = eventPkg
                val uiContext = extractUiContext(rootInActiveWindow)
                handleWindowOrContentCheck(eventPkg, uiContext, nowElapsed)
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                if (nowElapsed - lastContentScanElapsedMs < CONTENT_SCAN_THROTTLE_MS) return
                lastContentScanElapsedMs = nowElapsed
                val activePkg = currentForegroundPackage.ifBlank { eventPkg }
                if (AntiTamperDetector.isSettingsOrInstallerPackage(activePkg)) {
                    val uiContext = extractUiContext(rootInActiveWindow)
                    checkAntiTamper(activePkg, uiContext, nowElapsed)
                } else if (SocialAppCatalog.isSocialPackage(activePkg)) {
                    val uiContext = extractUiContext(rootInActiveWindow)
                    if (reelsDetector.updateConfirmedContext(activePkg, uiContext, nowElapsed)) {
                        checkReelsLimitReachedAsync()
                    }
                }
            }

            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                val activePkg = if (SocialAppCatalog.isSocialPackage(eventPkg)) {
                    eventPkg
                } else {
                    currentForegroundPackage
                }
                if (!SocialAppCatalog.isSocialPackage(activePkg)) return

                val uiContext = extractUiContext(rootInActiveWindow)
                val shouldCount = reelsDetector.shouldCountReelScroll(
                    packageName = activePkg,
                    uiContext = uiContext,
                    eventClassName = event.className?.toString(),
                    fromIndex = event.fromIndex,
                    toIndex = event.toIndex,
                    scrollX = event.scrollX,
                    scrollY = event.scrollY,
                    nowElapsedMs = nowElapsed
                )
                if (shouldCount) {
                    recordReelWatchedAndEnforce(nowElapsed)
                }
            }

            else -> Unit
        }
    }

    private fun handleWindowOrContentCheck(
        pkg: String,
        uiContext: ScreenUiContext,
        nowElapsed: Long
    ) {
        if (AntiTamperDetector.isSettingsOrInstallerPackage(pkg)) {
            checkAntiTamper(pkg, uiContext, nowElapsed)
            return
        }

        serviceScope.launch {
            val policy = container.policyDao.getPolicy()?.toDomain() ?: return@launch
            val now = System.currentTimeMillis()
            val todayKey = AppPreferences.todayDateKey(now)
            val todayUsage = container.dailyUsageDao.getByDate(todayKey)
            val currentReels = todayUsage?.dailyReelsCount ?: 0

            val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
            if (policy.isAnyDeviceLockActive(now, scheduleState.isBedtimeLocked)) {
                container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeeded(policy)
                return@launch
            }

            val blockedSet = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive)
            if (pkg in blockedSet && !container.preferences.isTamperBypassActive(now)) {
                val appName = container.usageStatsCollector.resolveAppLabel(pkg)
                mainHandler.post {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    container.policyEnforcementCoordinator.overlayLockManager.showAppBlocked(
                        appName = appName,
                        studyModeActive = policy.studyModeEnabled || scheduleState.isStudyModeActive,
                        onReturnHome = { performGlobalAction(GLOBAL_ACTION_HOME) },
                        onRequestBonusReels = {
                            container.policyEnforcementCoordinator.requestBonusReels(
                                childDeviceId = policy.childDeviceId,
                                requestedReels = 15,
                                reason = "Requested access to $appName"
                            )
                        },
                        onParentOverride = {
                            container.policyEnforcementCoordinator.grantShortOverrideBypass()
                        }
                    )
                }
                return@launch
            }

            if (SocialAppCatalog.isSocialPackage(pkg) && !container.preferences.isTamperBypassActive(now)) {
                if (policy.isMindfulBreakActive(now)) {
                    enforceMindfulBreak(policy.mindfulBreakUntilMs)
                    return@launch
                }
                val inShortForm = reelsDetector.updateConfirmedContext(pkg, uiContext, nowElapsed)
                if (inShortForm && currentReels >= policy.reelsLimit) {
                    enforceReelsLimitExceeded(policy.childDeviceId, policy.reelsLimit, currentReels)
                }
            }
        }
    }

    private fun checkAntiTamper(
        pkg: String,
        uiContext: ScreenUiContext,
        nowElapsed: Long
    ) {
        val prefs = container.preferences
        val isTamper = AntiTamperDetector.isTamperAttempt(
            packageName = pkg,
            screenTexts = uiContext.textsAndDescriptions,
            isSetupComplete = prefs.isChildSetupComplete(),
            isTamperBypassActive = prefs.isTamperBypassActive()
        )
        if (!isTamper) return
        if (nowElapsed - lastTamperActionElapsedMs < 1_000L) return
        lastTamperActionElapsedMs = nowElapsed

        mainHandler.post {
            performGlobalAction(GLOBAL_ACTION_HOME)
            Toast.makeText(
                applicationContext,
                "ShieldGuard protection is locked by Parent PIN.",
                Toast.LENGTH_SHORT
            ).show()
        }

        val childId = prefs.getOrCreateChildDeviceId()
        serviceScope.launch {
            container.firebaseRepository.pushSecurityAlert(
                childDeviceId = childId,
                alert = SecurityAlert(
                    type = SecurityAlertType.TAMPER_ATTEMPT,
                    title = "Settings Tamper Blocked",
                    detail = "Blocked attempt to open ShieldGuard protection settings ($pkg)",
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    private fun checkReelsLimitReachedAsync() {
        serviceScope.launch {
            val policy = container.policyDao.getPolicy()?.toDomain() ?: return@launch
            val now = System.currentTimeMillis()
            if (container.preferences.isTamperBypassActive(now)) return@launch

            if (policy.isMindfulBreakActive(now)) {
                enforceMindfulBreak(policy.mindfulBreakUntilMs)
                return@launch
            }

            val today = container.dailyUsageDao.getByDate(AppPreferences.todayDateKey(now))
            val count = today?.dailyReelsCount ?: 0
            if (count >= policy.reelsLimit) {
                enforceReelsLimitExceeded(policy.childDeviceId, policy.reelsLimit, count)
            }
        }
    }

    private fun recordReelWatchedAndEnforce(nowElapsed: Long) {
        serviceScope.launch {
            val now = System.currentTimeMillis()
            val dateKey = AppPreferences.todayDateKey(now)
            var updated = container.dailyUsageDao.incrementReelsCount(dateKey, now)
            val policy = container.policyDao.getPolicy()?.toDomain()
            val childId = container.preferences.getOrCreateChildDeviceId()

            if (policy != null && !container.preferences.isTamperBypassActive(now)) {
                if (policy.doomscrollGuardEnabled &&
                    reelsDetector.checkAndTriggerDoomscrollBurst(nowElapsed)
                ) {
                    val breakUntil = now + MINDFUL_BREAK_DURATION_MS
                    container.policyDao.updateMindfulBreak(breakUntil, now)
                    updated = container.dailyUsageDao.incrementDoomscrollBursts(dateKey, now)
                    enforceMindfulBreak(breakUntil)
                    if (container.preferences.isChildPaired()) {
                        container.firebaseRepository.pushSecurityAlert(
                            childDeviceId = childId,
                            alert = SecurityAlert(
                                type = SecurityAlertType.DOOMSCROLL_BURST,
                                title = "Doomscrolling Cool-Down",
                                detail = "Triggered 5-min Mindful Break after 20+ rapid Reels in 10 min",
                                timestamp = now
                            )
                        )
                    }
                } else if (updated.dailyReelsCount >= policy.reelsLimit) {
                    enforceReelsLimitExceeded(policy.childDeviceId, policy.reelsLimit, updated.dailyReelsCount)
                    if (lastReelsLimitAlertDate != dateKey && container.preferences.isChildPaired()) {
                        lastReelsLimitAlertDate = dateKey
                        container.firebaseRepository.pushSecurityAlert(
                            childDeviceId = childId,
                            alert = SecurityAlert(
                                type = SecurityAlertType.REELS_LIMIT_REACHED,
                                title = "Daily Reels Limit Reached",
                                detail = "Reached daily allowance of ${policy.reelsLimit} Reels",
                                timestamp = now
                            )
                        )
                    }
                }
            }

            if (container.preferences.isChildPaired()) {
                val networkStats = container.appNetworkUsageDao.getByDate(dateKey).map { it.toDomain() }
                val activeAppName = container.usageStatsCollector.resolveAppLabel(currentForegroundPackage)
                container.firebaseRepository.pushChildTelemetry(
                    childDeviceId = childId,
                    dateKey = dateKey,
                    dailyUsage = updated,
                    reelsLimit = policy?.reelsLimit ?: 100,
                    networkStats = networkStats,
                    batteryLevel = -1,
                    isCharging = false,
                    activeAppPackage = currentForegroundPackage,
                    activeAppName = activeAppName
                )
            }
        }
    }

    private fun enforceReelsLimitExceeded(childDeviceId: String, reelsLimit: Int, currentCount: Int) {
        mainHandler.post {
            performGlobalAction(GLOBAL_ACTION_HOME)
            container.policyEnforcementCoordinator.overlayLockManager.showReelsLimitReached(
                reelsLimit = reelsLimit,
                dailyCount = currentCount,
                onReturnHome = { performGlobalAction(GLOBAL_ACTION_HOME) },
                onRequestBonusReels = {
                    container.policyEnforcementCoordinator.requestBonusReels(
                        childDeviceId = childDeviceId,
                        requestedReels = 15,
                        reason = "Completed $currentCount/$reelsLimit Reels"
                    )
                },
                onParentOverride = {
                    container.policyEnforcementCoordinator.grantShortOverrideBypass()
                }
            )
        }
    }

    private fun enforceMindfulBreak(untilMs: Long) {
        mainHandler.post {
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

    private fun extractUiContext(root: AccessibilityNodeInfo?): ScreenUiContext {
        if (root == null) return ScreenUiContext(emptyList(), emptyList(), emptyList())
        val viewIds = ArrayList<String>(32)
        val texts = ArrayList<String>(48)
        val classes = ArrayList<String>(24)

        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_INSPECTED_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++

            node.viewIdResourceName?.takeIf { it.isNotBlank() }?.let { viewIds.add(it) }
            node.text?.toString()?.takeIf { it.isNotBlank() }?.let { texts.add(it) }
            node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { texts.add(it) }
            node.className?.toString()?.takeIf { it.isNotBlank() }?.let { classes.add(it) }

            if (depth < MAX_INSPECTED_DEPTH) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = node.getChild(i) ?: continue
                    queue.add(child to depth + 1)
                }
            }
        }
        return ScreenUiContext(viewIds, texts, classes)
    }

    private fun isSystemOverlayOrInputPackage(pkg: String): Boolean {
        return pkg == "com.android.systemui" ||
            pkg.contains("inputmethod") ||
            pkg.contains("gboard") ||
            pkg == "com.google.android.inputmethod.latin"
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val MAX_INSPECTED_NODES = 140
        private const val MAX_INSPECTED_DEPTH = 12
        private const val CONTENT_SCAN_THROTTLE_MS = 450L
        private const val MINDFUL_BREAK_DURATION_MS = 5 * 60_000L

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

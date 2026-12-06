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
                        checkReelsLimitReachedAsync(activePkg)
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
                    recordReelWatchedAndEnforce()
                }
            }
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
            val todayKey = AppPreferences.todayDateKey()
            val todayUsage = container.dailyUsageDao.getByDate(todayKey)
            val currentReels = todayUsage?.dailyReelsCount ?: 0

            if (policy.isRemoteLockActive()) {
                container.policyEnforcementCoordinator.ensureDeviceLockOverlayIfNeeded(policy)
                return@launch
            }

            val blockedSet = policy.effectiveBlockedPackages()
            if (pkg in blockedSet && !container.preferences.isTamperBypassActive()) {
                val appName = container.usageStatsCollector.resolveAppLabel(pkg)
                mainHandler.post {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    container.policyEnforcementCoordinator.overlayLockManager.showAppBlocked(
                        appName = appName,
                        studyModeActive = policy.studyModeEnabled,
                        onReturnHome = { performGlobalAction(GLOBAL_ACTION_HOME) },
                        onParentOverride = {
                            container.policyEnforcementCoordinator.grantShortOverrideBypass()
                        }
                    )
                }
                return@launch
            }

            if (SocialAppCatalog.isSocialPackage(pkg)) {
                val inShortForm = reelsDetector.updateConfirmedContext(pkg, uiContext, nowElapsed)
                if (inShortForm && currentReels >= policy.reelsLimit && !container.preferences.isTamperBypassActive()) {
                    enforceReelsLimitExceeded(policy.reelsLimit, currentReels)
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
            container.firebaseRepository.pushTamperAlert(
                childDeviceId = childId,
                packageName = pkg,
                detail = "Attempted to open protected ShieldGuard system setting"
            )
        }
    }

    private fun checkReelsLimitReachedAsync(pkg: String) {
        serviceScope.launch {
            val policy = container.policyDao.getPolicy()?.toDomain() ?: return@launch
            val today = container.dailyUsageDao.getByDate(AppPreferences.todayDateKey())
            val count = today?.dailyReelsCount ?: 0
            if (count >= policy.reelsLimit && !container.preferences.isTamperBypassActive()) {
                enforceReelsLimitExceeded(policy.reelsLimit, count)
            }
        }
    }

    private fun recordReelWatchedAndEnforce() {
        serviceScope.launch {
            val now = System.currentTimeMillis()
            val dateKey = AppPreferences.todayDateKey(now)
            val updated = container.dailyUsageDao.incrementReelsCount(dateKey, now)
            val policy = container.policyDao.getPolicy()?.toDomain()

            if (policy != null &&
                updated.dailyReelsCount >= policy.reelsLimit &&
                !container.preferences.isTamperBypassActive()
            ) {
                enforceReelsLimitExceeded(policy.reelsLimit, updated.dailyReelsCount)
            }

            if (container.preferences.isChildPaired()) {
                val childId = container.preferences.getOrCreateChildDeviceId()
                val networkStats = container.appNetworkUsageDao.getByDate(dateKey).map { it.toDomain() }
                val activeAppName = container.usageStatsCollector.resolveAppLabel(currentForegroundPackage)
                container.firebaseRepository.pushChildTelemetry(
                    childDeviceId = childId,
                    dateKey = dateKey,
                    dailyUsage = updated,
                    networkStats = networkStats,
                    batteryLevel = -1,
                    isCharging = false,
                    activeAppPackage = currentForegroundPackage,
                    activeAppName = activeAppName
                )
            }
        }
    }

    private fun enforceReelsLimitExceeded(reelsLimit: Int, currentCount: Int) {
        mainHandler.post {
            performGlobalAction(GLOBAL_ACTION_HOME)
            container.policyEnforcementCoordinator.overlayLockManager.showReelsLimitReached(
                reelsLimit = reelsLimit,
                dailyCount = currentCount,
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

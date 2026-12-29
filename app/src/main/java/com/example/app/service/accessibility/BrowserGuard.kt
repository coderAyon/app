package com.example.app.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Browser
import android.widget.Toast
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.BROWSER_ALERT_COOLDOWN_MS
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Leaves blocked websites and adult searches without closing the browser. */
internal class BrowserGuard(private val service: GuardianAccessibilityService) {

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

    private val lastBrowserAlertAt = ConcurrentHashMap<String, Long>()

    internal fun checkBrowserGuardAsync(
        pkg: String,
        uiContext: ScreenUiContext,
        isActivelyTyping: Boolean = false
    ) {
        service.serviceScope.launch {
            val prefs = service.container.preferences
            val policy = service.container.policyDao.getPolicy()?.toDomain() ?: return@launch
            val currentRole = prefs.getRole()
            val expectedParentId = if (currentRole == AppRole.PERSONAL) "personal" else prefs.getChildParentId()
            if (!prefs.isLocalProtectionDevice() || policy.parentId != expectedParentId || !policy.protectionEnabled) return@launch
            val now = System.currentTimeMillis()
            if (service.container.preferences.isContentOverrideActive(pkg)) return@launch
            val todayUsage = service.container.dailyUsageDao.getByDate(AppPreferences.todayDateKey(now))
            val currentReels = todayUsage?.dailyReelsCount ?: 0
            val perAppCounts = todayUsage?.perAppReelsMap().orEmpty()
            evaluateBrowserPolicyAndBlock(pkg, uiContext, policy, currentReels, perAppCounts, now, isActivelyTyping)
        }
    }

    internal suspend fun evaluateBrowserPolicyAndBlock(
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
                (isActivelyTyping || withContext(Dispatchers.Main) { service.isKeyboardVisible() })
            ) {
                return
            }
            if (!decision.matchedTarget.startsWith("search:", ignoreCase = true)) {
                com.example.app.service.vpn.SmartControlVpnService.blockAdultHostDynamically(decision.matchedTarget)
            }
            service.mainHandler.post {
                if (!service.container.preferences.isProtectionEnabled() ||
                    service.container.preferences.isContentOverrideActive(pkg) ||
                    !service.isPackageInForegroundOrWindow(pkg)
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
                            service.applicationContext,
                            "Blocked by Safe Browsing. Search for something else.",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        showAdultBrowserFallbackOverlay(pkg, decision.matchedTarget)
                    }
                }
            }
        } else {
            service.mainHandler.post {
                if (!service.container.preferences.isProtectionEnabled() ||
                    service.container.preferences.isContentOverrideActive(pkg) ||
                    service.container.policyEnforcementCoordinator.overlayLockManager.isShowing() ||
                    !service.isPackageInForegroundOrWindow(pkg)
                ) {
                    return@post
                }
                service.mediaControl.stopActiveMediaPlayback()
                service.container.policyEnforcementCoordinator.overlayLockManager.showBrowserBlocked(
                    blockedTarget = decision.matchedTarget,
                    isAdultContent = decision.isAdultContent,
                    isStudyFiltered = decision.isStudyFiltered,
                    navigateHome = false,
                    onReturnHome = {
                        lastDismissedBrowserTarget = decision.matchedTarget
                        browserDismissSettleUntilElapsedMs = SystemClock.elapsedRealtime() + 2_500L
                        if (!leaveBlockedBrowserPage(pkg)) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                    },
                    onParentOverride = {
                        service.container.policyEnforcementCoordinator.grantShortOverrideBypass(pkg)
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
        if (shouldSendAlert && service.container.preferences.isLocalProtectionDevice()) {
            val childId = service.container.preferences.getOrCreateChildDeviceId()
            val browser = service.container.usageStatsCollector.resolveAppLabel(pkg)
            val surface = if (decision.isIncognitoDetected) "$browser (private mode)" else browser
            service.container.firebaseRepository.pushSecurityAlert(
                childDeviceId = childId,
                alert = SecurityAlert(
                    type = SecurityAlertType.WEBSITE_BLOCKED,
                    title = when {
                        decision.isAdultContent -> "Adult Content Search Blocked"
                        decision.isStudyFiltered -> "Browser Study Mode Blocked"
                        else -> "Restricted Website Blocked"
                    },
                    detail = "Blocked $sanitizedTarget in $surface",
                    timestamp = now
                )
            )
        }
    }

    private fun showAdultBrowserFallbackOverlay(pkg: String, matchedTarget: String) {
        val lockManager = service.container.policyEnforcementCoordinator.overlayLockManager
        if (!lockManager.isShowing() || lockManager.currentMode() != com.example.app.service.monitor.LockOverlayMode.BROWSER_BLOCKED) {
            lockManager.showBrowserBlocked(
                blockedTarget = matchedTarget,
                isAdultContent = true,
                navigateHome = false,
                onReturnHome = {
                    lastDismissedBrowserTarget = matchedTarget
                    browserDismissSettleUntilElapsedMs = SystemClock.elapsedRealtime() + 900L
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                },
                onParentOverride = {
                    service.container.policyEnforcementCoordinator.grantShortOverrideBypass(pkg)
                }
            )
        }
    }

    /** Swaps a blocked page for a clean start page inside the same app. */
    private fun leaveBlockedBrowserPage(pkg: String): Boolean {
        if (pkg == "com.google.android.googlequicksearchbox") return service.openAppFresh(pkg)
        return runCatching {
            service.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(BrowserGuardDetector.SAFE_START_URL)).apply {
                    setPackage(pkg)
                    // Browsers reuse one tab per calling app, so repeated blocks do not pile up tabs.
                    putExtra(Browser.EXTRA_APPLICATION_ID, service.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        }.getOrDefault(false) || service.openAppFresh(pkg)
    }
}

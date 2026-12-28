package com.example.app.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.POWER_MENU_CLOSE_CHECK_MS
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.POWER_MENU_CLOSE_TRIES
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.POWER_MENU_SCAN_THROTTLE_MS
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.SETTINGS_SCAN_THROTTLE_MS
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.STORE_SOFT_BLOCK_INTERVAL_MS
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.TAMPER_ALERT_COOLDOWN_MS
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.TAMPER_UNLOCK_DURATION_MS
import com.example.app.service.admin.DeviceAdminHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Protects the app's own settings, the power menu and the Play Store against attempts to get around it. */
internal class TamperGuard(private val service: GuardianAccessibilityService) {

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
    internal var pendingTamperRescanRunnable: Runnable? = null

    @Volatile
    internal var lastShieldGuardContextElapsedMs: Long = 0L

    @Volatile
    internal var lastSettingsScanElapsedMs: Long = 0L

    @Volatile
    private var lastPowerMenuScanElapsedMs: Long = 0L

    @Volatile
    private var lastPowerMenuActionElapsedMs: Long = 0L

    internal fun trackShieldGuardSettingsContext(
        pkg: String,
        uiContext: ScreenUiContext,
        nowElapsed: Long
    ) {
        val stealthActive = service.container.preferences.getChildHideAppMode() != com.example.app.domain.model.HideAppMode.VISIBLE
        when (AntiTamperDetector.evaluateProtectedContextUpdate(pkg, uiContext.textsAndDescriptions, stealthActive)) {
            AntiTamperDetector.ProtectedContextUpdate.ARM -> lastShieldGuardContextElapsedMs = nowElapsed
            AntiTamperDetector.ProtectedContextUpdate.CLEAR -> lastShieldGuardContextElapsedMs = 0L
            AntiTamperDetector.ProtectedContextUpdate.KEEP -> Unit
        }
    }

    internal fun handleParentTamperOnlyEvent(
        event: AccessibilityEvent,
        eventPkg: String,
        nowElapsed: Long
    ) {
        if (eventPkg == service.packageName) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                service.currentForegroundPackage = eventPkg
            }
            return
        }
        if (service.isSystemOverlayOrInputPackage(eventPkg)) return
        val prefs = service.container.preferences
        val isTamperOverlayShowing = service.container.policyEnforcementCoordinator.overlayLockManager.currentMode() ==
            com.example.app.service.monitor.LockOverlayMode.TAMPER_PIN_PROMPT
        if (isTamperOverlayShowing) {
            val activeTamperSurface = !prefs.isTamperBypassActive() &&
                AntiTamperDetector.isTamperSurfacePackage(eventPkg) &&
                !AntiTamperDetector.isLauncherPackage(eventPkg)
            if (!activeTamperSurface) return
        }

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                service.currentForegroundPackage = eventPkg
                if (AntiTamperDetector.isTamperSurfacePackage(eventPkg)) {
                    lastSettingsScanElapsedMs = 0L
                    val uiContext = service.screenReader.extractCombinedUiContext(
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
                val activePkg = service.currentForegroundPackage.ifBlank { eventPkg }
                val checkPkg = if (AntiTamperDetector.isLauncherPackage(eventPkg)) eventPkg else activePkg
                if (AntiTamperDetector.isLauncherPackage(checkPkg)) {
                    val stealthActive = prefs.getChildHideAppMode() != com.example.app.domain.model.HideAppMode.VISIBLE
                    val longPressedTexts = service.screenReader.extractClickedNodeTexts(event)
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
                val activePkg = service.currentForegroundPackage.ifBlank { eventPkg }
                if (AntiTamperDetector.isTamperSurfacePackage(eventPkg) ||
                    AntiTamperDetector.isTamperSurfacePackage(activePkg)
                ) {
                    if (nowElapsed - lastSettingsScanElapsedMs < SETTINGS_SCAN_THROTTLE_MS) return
                    lastSettingsScanElapsedMs = nowElapsed
                    val checkPkg = if (AntiTamperDetector.isTamperSurfacePackage(eventPkg)) eventPkg else activePkg
                    val uiContext = service.screenReader.extractCombinedUiContext(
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
                val activePkg = service.currentForegroundPackage.ifBlank { eventPkg }
                if (AntiTamperDetector.isTamperSurfacePackage(eventPkg) ||
                    AntiTamperDetector.isTamperSurfacePackage(activePkg)
                ) {
                    val stealthActive = prefs.getChildHideAppMode() != com.example.app.domain.model.HideAppMode.VISIBLE
                    val clickedTexts = service.screenReader.extractClickedNodeTexts(event)
                    val checkPkg = if (AntiTamperDetector.isTamperSurfacePackage(eventPkg)) eventPkg else activePkg
                    val uiContext = service.screenReader.extractCombinedUiContext(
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
                val activePkg = service.currentForegroundPackage.ifBlank { eventPkg }
                if (AntiTamperDetector.isTamperSurfacePackage(eventPkg) ||
                    AntiTamperDetector.isTamperSurfacePackage(activePkg)
                ) {
                    if (nowElapsed - lastSettingsScanElapsedMs < SETTINGS_SCAN_THROTTLE_MS) return
                    lastSettingsScanElapsedMs = nowElapsed
                    val checkPkg = if (AntiTamperDetector.isTamperSurfacePackage(eventPkg)) eventPkg else activePkg
                    val uiContext = service.screenReader.extractCombinedUiContext(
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

    internal fun checkAntiTamper(
        pkg: String,
        uiContext: ScreenUiContext,
        nowElapsed: Long
    ) {
        val prefs = service.container.preferences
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

    internal fun checkAntiBypass(
        pkg: String,
        uiContext: ScreenUiContext,
        nowElapsed: Long
    ) {
        val prefs = service.container.preferences
        if (!prefs.isLocalProtectionDevice() ||
            !prefs.isChildSetupComplete() ||
            !prefs.isProtectionEnabled() ||
            !prefs.isAntiBypassGuardEnabled() ||
            prefs.isTamperBypassActive()
        ) {
            return
        }
        val appLabel = service.container.usageStatsCollector.resolveAppLabel(pkg)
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
        if (!cleared && service.isKeyboardVisible()) return
        storeSoftBlockStreak = if (nowElapsed - lastStoreSoftBlockElapsedMs < 6_000L) storeSoftBlockStreak + 1 else 1
        lastStoreSoftBlockElapsedMs = nowElapsed
        if (!cleared) {
            val restarted = storeSoftBlockStreak >= 3 && service.openAppFresh("com.android.vending")
            if (restarted) storeSoftBlockStreak = 0 else service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        }
        Toast.makeText(
            service.applicationContext,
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
        val root = service.rootInActiveWindow ?: return false
        if (!AntiTamperDetector.isPlayStorePackage(root.packageName?.toString())) return false
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!field.isEditable || !AntiBypassDetector.isBypassAppSearchOrTitle(field.text?.toString().orEmpty())) return false
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
        }
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    internal fun scheduleDelayedTamperRescan(targetPkg: String) {
        if (!AntiTamperDetector.isSettingsOrInstallerPackage(targetPkg) &&
            !AntiTamperDetector.isPlayStorePackage(targetPkg)
        ) {
            return
        }
        pendingTamperRescanRunnable?.let { service.mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingTamperRescanRunnable = null
            val activeRoot = service.rootInActiveWindow ?: return@Runnable
            val rootPkg = activeRoot.packageName?.toString()?.takeIf { it.isNotBlank() } ?: targetPkg
            if (!AntiTamperDetector.isTamperSurfacePackage(rootPkg)) return@Runnable
            val nowElapsed = SystemClock.elapsedRealtime()
            val uiContext = service.screenReader.extractWindowHierarchyUiContext(
                activeRoot = activeRoot,
                isTamperSurface = true,
                includeAllWindows = !AntiTamperDetector.isLauncherPackage(rootPkg),
                targetTamperPackage = rootPkg
            )
            trackShieldGuardSettingsContext(rootPkg, uiContext, nowElapsed)
            checkAntiTamper(rootPkg, uiContext, nowElapsed)
        }
        pendingTamperRescanRunnable = task
        service.mainHandler.postDelayed(task, 140L)
    }

    internal fun triggerAntiTamperPrompt(
        pkg: String,
        actionLabel: String,
        nowElapsed: Long
    ) {
        val prefs = service.container.preferences
        if (nowElapsed - lastTamperActionElapsedMs < 900L) return
        lastTamperActionElapsedMs = nowElapsed

        service.mainHandler.post {
            // Dismiss any system confirmation modal ("Delete app data?" / "Uninstall?") immediately.
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)

            val overlayMgr = service.container.policyEnforcementCoordinator.overlayLockManager
            val hasOverlay = Settings.canDrawOverlays(service.applicationContext)
            if (hasOverlay) {
                val pinLabel = if (prefs.isPersonalUse()) "Personal PIN" else "Parent PIN"
                overlayMgr.showTamperPinPrompt(
                    actionLabel = actionLabel,
                    pinLabel = pinLabel,
                    onReturnHome = {
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                    },
                    onPinVerified = {
                        prefs.grantTamperBypass(TAMPER_UNLOCK_DURATION_MS)
                        lastShieldGuardContextElapsedMs = SystemClock.elapsedRealtime()
                        Toast.makeText(
                            service.applicationContext,
                            "$pinLabel verified — unlocked for 3 minutes",
                            Toast.LENGTH_LONG
                        ).show()
                        com.example.app.service.monitor.TamperPinActivity
                            .continueUninstall(service.applicationContext, actionLabel)
                    }
                )
            }

            // Guarantee PIN lock via full-screen Activity whenever Overlay permission is missing
            // or Android 12+ HIDE_NON_SYSTEM_OVERLAY_WINDOWS / OEM blockers keep Settings in front.
            service.mainHandler.postDelayed({
                if (prefs.isTamperBypassActive()) return@postDelayed
                val overlayVisible = hasOverlay &&
                    overlayMgr.currentMode() == com.example.app.service.monitor.LockOverlayMode.TAMPER_PIN_PROMPT &&
                    overlayMgr.isOverlayAttached()
                val fgPkg = service.currentForegroundPackage
                val sensitiveScreenStillForeground =
                    AntiTamperDetector.isSettingsOrInstallerPackage(fgPkg) ||
                        AntiTamperDetector.isPlayStorePackage(fgPkg) ||
                        (prefs.isProtectionEnabled() &&
                            prefs.isAntiBypassGuardEnabled() &&
                            AntiBypassDetector.isBypassAppPackage(
                                fgPkg,
                                service.container.usageStatsCollector.resolveAppLabel(fgPkg)
                            ))
                if (!overlayVisible || sensitiveScreenStillForeground) {
                    overlayMgr.hideOverlay()
                    com.example.app.service.monitor.TamperPinActivity.launch(service.applicationContext, actionLabel)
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
        val prefs = service.container.preferences
        if (prefs.getRole() != AppRole.CHILD || !prefs.isChildPaired()) return
        if (nowElapsed - lastTamperAlertElapsedMs < TAMPER_ALERT_COOLDOWN_MS) return
        lastTamperAlertElapsedMs = nowElapsed

        val childId = prefs.getOrCreateChildDeviceId()
        service.serviceScope.launch {
            service.container.firebaseRepository.pushSecurityAlert(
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

    internal fun triggerChildRemovalUnlink(
        prefs: AppPreferences,
        nowElapsed: Long
    ) {
        if (prefs.getRole() != AppRole.CHILD || !prefs.isChildPaired()) return
        if (nowElapsed - lastChildRemovalUnlinkElapsedMs < 8_000L) return
        lastChildRemovalUnlinkElapsedMs = nowElapsed
        service.serviceScope.launch(Dispatchers.IO) {
            service.container.childUnlinkManager.unlinkLocally(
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
        service.serviceScope.launch(Dispatchers.IO) {
            service.container.firebaseRepository.unlinkAllDevicesForParent(
                parentId = parentId,
                presenceManager = service.container.presenceManager
            )
        }
    }

    private fun isPowerMenuOpen(event: AccessibilityEvent?, pkg: String): Boolean {
        val prefs = service.container.preferences
        val uiContext = service.screenReader.extractPowerMenuOnlyContext(event, pkg)
        return AntiTamperDetector.isPowerMenuTamperAttempt(
            packageName = pkg,
            screenTexts = uiContext.textsAndDescriptions,
            viewIds = uiContext.viewIds,
            classNames = uiContext.classNames,
            isSetupComplete = prefs.isChildSetupComplete(),
            isTamperBypassActive = prefs.isTamperBypassActive(),
            blockPowerMenuEnabled = prefs.isBlockPowerMenuEnabled()
        )
    }

    /** A menu that is still opening ignores Back, so it is pressed again while the menu stays on screen. */
    private fun closePowerMenuIfStillOpen(pkg: String, triesLeft: Int) {
        if (triesLeft <= 0) return
        service.mainHandler.postDelayed({
            if (service.container.preferences.isProtectionEnabled() && isPowerMenuOpen(null, pkg)) {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                closePowerMenuIfStillOpen(pkg, triesLeft - 1)
            }
        }, POWER_MENU_CLOSE_CHECK_MS)
    }

    internal fun handlePowerMenuGuardEvent(
        event: AccessibilityEvent,
        pkg: String,
        nowElapsed: Long
    ) {
        val prefs = service.container.preferences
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

        if (!isPowerMenuOpen(event, pkg)) return
        if (nowElapsed - lastPowerMenuActionElapsedMs < 1_200L) return
        lastPowerMenuActionElapsedMs = nowElapsed

        service.mainHandler.post {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            closePowerMenuIfStillOpen(pkg, POWER_MENU_CLOSE_TRIES)
            if (service.container.policyEnforcementCoordinator.overlayLockManager.isMandatoryLockActive()) {
                return@post
            }
            val km = service.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            val lockedOnKeyguard = km?.isKeyguardLocked == true
            if (!lockedOnKeyguard && Settings.canDrawOverlays(service.applicationContext)) {
                val pinLabel = if (prefs.isPersonalUse()) "Personal PIN" else "Parent PIN"
                service.container.policyEnforcementCoordinator.overlayLockManager.showTamperPinPrompt(
                    actionLabel = "power off / restart menu",
                    pinLabel = pinLabel,
                    onReturnHome = {
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                    },
                    onPinVerified = {
                        prefs.grantTamperBypass(TAMPER_UNLOCK_DURATION_MS)
                        lastShieldGuardContextElapsedMs = SystemClock.elapsedRealtime()
                        Toast.makeText(
                            service.applicationContext,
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
        service.serviceScope.launch {
            service.container.firebaseRepository.pushSecurityAlert(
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
}

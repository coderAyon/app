package com.example.app.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.POWER_MENU_CLOSE_CHECK_MS
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.POWER_MENU_CLOSE_TRIES
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.POWER_MENU_SCAN_THROTTLE_MS
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.SETTINGS_SCAN_THROTTLE_MS
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.STORE_SOFT_BLOCK_INTERVAL_MS
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.TAMPER_ALERT_COOLDOWN_MS
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.TAMPER_UNLOCK_DURATION_MS
import com.example.app.service.admin.DeviceAdminHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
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
    internal var lastLockedAppTarget: LockedAppTarget? = null

    @Volatile
    internal var lastLockedAppContextElapsedMs: Long = 0L

    @Volatile
    private var cachedLocalPolicy: ChildDevicePolicy? = null

    @Volatile
    private var cachedLockedTargetMap: Map<String, LockedAppTarget> = emptyMap()

    @Volatile
    private var cachedLockedTargetsReadElapsedMs: Long = 0L

    private var lockedAppPolicyJob: Job? = null

    internal fun startLockedAppPolicyWatch() {
        if (lockedAppPolicyJob?.isActive == true) return
        lockedAppPolicyJob = service.serviceScope.launch(Dispatchers.IO) {
            service.container.database.policyDao().observePolicy().collectLatest { entity ->
                val domain = entity?.toDomain()
                cachedLocalPolicy = domain
                cachedLockedTargetsReadElapsedMs = 0L
                if (domain == null) {
                    clearLockedAppContext()
                }
            }
        }
    }

    internal fun clearLockedAppContext() {
        lastLockedAppTarget = null
        lastLockedAppContextElapsedMs = 0L
    }

    private fun isLockedAppGuardActive(prefs: AppPreferences): Boolean =
        prefs.isLocalProtectionDevice() &&
            prefs.isChildSetupComplete() &&
            prefs.isProtectionEnabled() &&
            prefs.isTamperGuardSetupActive() &&
            !prefs.isTamperBypassActive()

    private fun currentLockedAppTargets(prefs: AppPreferences = service.container.preferences): List<LockedAppTarget> {
        if (!prefs.isLocalProtectionDevice() ||
            !prefs.isChildSetupComplete() ||
            !prefs.isProtectionEnabled()
        ) {
            return emptyList()
        }
        val policy = cachedLocalPolicy ?: return emptyList()
        val expectedParentId = if (prefs.isPersonalUse()) "personal" else prefs.getChildParentId()
        if (policy.parentId != expectedParentId || !policy.isEffectiveProtectionOn()) return emptyList()
        val now = System.currentTimeMillis()
        val studyActive = ScheduleEvaluator.evaluate(policy.schedules, now).isStudyModeActive
        val lockedPackages = SocialAppCatalog.expandWithAliases(policy.blockedPackages) +
            if (policy.studyModeEnabled || studyActive) {
                SocialAppCatalog.expandWithAliases(policy.studyModeBlockedPackages)
            } else {
                emptySet()
            }
        val filtered = lockedPackages.filter { it.isNotBlank() && it != service.packageName }.toSet()
        if (filtered.isEmpty()) return emptyList()

        val nowElapsed = SystemClock.elapsedRealtime()
        val currentMap = cachedLockedTargetMap
        if (currentMap.keys == filtered && nowElapsed - cachedLockedTargetsReadElapsedMs < APP_LABELS_MAX_AGE_MS) {
            return currentMap.values.toList()
        }
        val pm = service.packageManager
        val rebuilt = LinkedHashMap<String, LockedAppTarget>(filtered.size)
        for (pkg in filtered) {
            val labels = LinkedHashSet<String>()
            runCatching {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                val label = pm.getApplicationLabel(appInfo).toString().trim()
                if (label.isNotEmpty()) labels.add(label)
            }
            SocialAppCatalog.findByPackage(pkg)?.displayName?.trim()?.takeIf { it.isNotEmpty() }?.let {
                labels.add(it)
            }
            // Only keep catalog labels or installed labels; avoid matching random uninstalled package fragments.
            if (labels.isEmpty()) continue
            LockedAppTamperDetector.buildTarget(pkg, labels)?.let { rebuilt[pkg] = it }
        }
        cachedLockedTargetMap = rebuilt
        cachedLockedTargetsReadElapsedMs = nowElapsed
        return rebuilt.values.toList()
    }

    internal fun trackLauncherLongPress(pkg: String, clickedTexts: List<String>, nowElapsed: Long) {
        val prefs = service.container.preferences
        val locked = LockedAppTamperDetector.isLauncherLongPress(
            packageName = pkg,
            clickedTexts = clickedTexts,
            targets = currentLockedAppTargets(prefs),
            isGuardActive = isLockedAppGuardActive(prefs)
        )
        if (locked != null) {
            lastLockedAppTarget = locked
            lastLockedAppContextElapsedMs = nowElapsed
        } else if (clickedTexts.isNotEmpty()) {
            clearLockedAppContext()
        }
    }

    internal fun stopLockedAppLauncherClick(pkg: String, clickedTexts: List<String>, nowElapsed: Long): Boolean {
        val prefs = service.container.preferences
        val hit = LockedAppTamperDetector.detectLauncherActionClick(
            packageName = pkg,
            clickedTexts = clickedTexts,
            targets = currentLockedAppTargets(prefs),
            isGuardActive = isLockedAppGuardActive(prefs),
            stickyTarget = lastLockedAppTarget,
            stickyElapsedMs = lastLockedAppContextElapsedMs,
            nowElapsedMs = nowElapsed
        ) ?: return false
        triggerAntiTamperPrompt(pkg, hit.actionLabel, nowElapsed)
        return true
    }

    internal fun detectLockedAppSystemUninstallConfirmation(
        pkg: String,
        screenTexts: List<String>
    ): LockedAppTamperHit? {
        val prefs = service.container.preferences
        return LockedAppTamperDetector.detectSystemUninstallConfirmation(
            packageName = pkg,
            screenTexts = screenTexts,
            targets = currentLockedAppTargets(prefs),
            isGuardActive = isLockedAppGuardActive(prefs)
        )
    }

    @Volatile
    internal var lastSettingsScanElapsedMs: Long = 0L

    @Volatile
    private var lastPowerMenuScanElapsedMs: Long = 0L

    @Volatile
    private var lastPowerMenuActionElapsedMs: Long = 0L

    @Volatile
    private var lastLockEscapeCheckElapsedMs: Long = 0L

    /**
     * The lock screen is an overlay: the notification shade opens above it, and Android hides it while
     * pages such as App info are open. So during a lock the shade is closed and Settings is left at once.
     */
    internal fun handleLockEscape(event: AccessibilityEvent, eventPkg: String, nowElapsed: Long) {
        if (eventPkg == service.packageName) return
        val km = service.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km?.isKeyguardLocked == true) return
        if (AntiTamperDetector.isEscapeFromLock(eventPkg)) {
            leaveSettingsWhileLocked(LOCK_ESCAPE_TRIES)
            pushTamperAlert(
                title = "Tried to Open Settings While Locked",
                detail = "Closed Settings because the phone is locked",
                nowElapsed = nowElapsed
            )
            return
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            service.mainHandler.postDelayed({
                if (service.container.policyEnforcementCoordinator.overlayLockManager.isMandatoryLockActive()) {
                    leaveSettingsIfOpenWhileLocked()
                }
            }, LOCK_ESCAPE_CHECK_MS)
        }
        if (eventPkg != "com.android.systemui") return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            nowElapsed - lastLockEscapeCheckElapsedMs < LOCK_ESCAPE_CHECK_MS
        ) return
        lastLockEscapeCheckElapsedMs = nowElapsed
        if (isNotificationShadeOpen()) closeNotificationShade()
    }

    /** Also called by the regular check, for a page that opened without sending an event. */
    internal fun leaveSettingsIfOpenWhileLocked() {
        if (isLockScreenEscaped()) leaveSettingsWhileLocked(LOCK_ESCAPE_TRIES)
    }

    private fun isLockScreenEscaped(): Boolean =
        AntiTamperDetector.isEscapeFromLock(openAppPackage()) ||
            AntiTamperDetector.isLockScreenCoveredBy(
                activePackage = runCatching { service.rootInActiveWindow?.packageName?.toString() }.getOrNull(),
                ownPackage = service.packageName
            )

    private fun leaveSettingsWhileLocked(triesLeft: Int) {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        if (triesLeft <= 1) return
        service.mainHandler.postDelayed({
            val stillLocked = service.container.policyEnforcementCoordinator.overlayLockManager.isMandatoryLockActive()
            if (stillLocked && isLockScreenEscaped()) {
                leaveSettingsWhileLocked(triesLeft - 1)
            }
        }, LOCK_ESCAPE_CHECK_MS)
    }

    /** The app in front below our own lock screen. */
    private fun openAppPackage(): String? = runCatching {
        service.windows.orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .firstNotNullOfOrNull { window ->
                window.root?.packageName?.toString()?.takeIf { it.isNotBlank() && it != service.packageName }
            }
    }.getOrNull()

    private fun isNotificationShadeOpen(): Boolean = runCatching {
        val half = service.resources.displayMetrics.heightPixels / 2
        val bounds = Rect()
        service.windows.orEmpty().any { window ->
            if (window.type != AccessibilityWindowInfo.TYPE_SYSTEM) return@any false
            window.getBoundsInScreen(bounds)
            if (bounds.height() < half) return@any false
            val root = window.root ?: return@any false
            if (root.packageName?.toString()?.contains("systemui") != true) return@any false
            // Each brand builds its control center differently, so any large panel counts. The older way
            // of closing it would close the power menu too, so that one is left out.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return@any true
            val isKnownPanel = NOTIFICATION_SHADE_VIEW_IDS.any { id ->
                root.findAccessibilityNodeInfosByViewId("com.android.systemui:id/$id").orEmpty()
                    .any { it.isVisibleToUser }
            }
            if (isKnownPanel) return@any true
            val panel = service.screenReader.extractPowerMenuOnlyContext(null, "com.android.systemui")
            !AntiTamperDetector.isPowerMenuLayout(panel.viewIds, panel.classNames) &&
                !AntiTamperDetector.isPowerMenuTamperAttempt(
                    packageName = "com.android.systemui",
                    screenTexts = panel.textsAndDescriptions,
                    viewIds = panel.viewIds,
                    classNames = panel.classNames,
                    isSetupComplete = true,
                    isTamperBypassActive = false,
                    blockPowerMenuEnabled = true
                )
        }
    }.getOrDefault(false)

    private fun closeNotificationShade() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        } else {
            @Suppress("DEPRECATION", "MissingPermission")
            runCatching { service.sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)) }
        }
    }

    /** Asks for the PIN as soon as our own row or a locked app row is tapped in Settings/Play Store. True when it did. */
    internal fun stopProtectedRowClick(pkg: String, clickedTexts: List<String>, uiContext: ScreenUiContext, nowElapsed: Long): Boolean {
        val prefs = service.container.preferences
        if (AntiTamperDetector.isProtectedSettingsRowClick(
                packageName = pkg,
                clickedTexts = clickedTexts,
                isSetupComplete = prefs.isTamperGuardSetupActive(),
                isTamperBypassActive = prefs.isTamperBypassActive()
            )
        ) {
            val label = AntiTamperDetector.describeTamperAction(uiContext.textsAndDescriptions)
            triggerAntiTamperPrompt(
                pkg = pkg,
                actionLabel = if (label == "accessibility protection") label else "app uninstall",
                nowElapsed = nowElapsed
            )
            return true
        }
        val lockedHit = LockedAppTamperDetector.detectProtectedRowClick(
            packageName = pkg,
            clickedTexts = clickedTexts,
            screenTexts = uiContext.textsAndDescriptions,
            targets = currentLockedAppTargets(prefs),
            isGuardActive = isLockedAppGuardActive(prefs)
        ) ?: return false
        lastLockedAppTarget = lockedHit.target
        lastLockedAppContextElapsedMs = nowElapsed
        triggerAntiTamperPrompt(pkg = pkg, actionLabel = lockedHit.actionLabel, nowElapsed = nowElapsed)
        return true
    }

    internal fun trackShieldGuardSettingsContext(
        pkg: String,
        uiContext: ScreenUiContext,
        nowElapsed: Long
    ) {
        val prefs = service.container.preferences
        val stealthActive = prefs.getChildHideAppMode() != com.example.app.domain.model.HideAppMode.VISIBLE
        when (AntiTamperDetector.evaluateProtectedContextUpdate(pkg, uiContext.textsAndDescriptions, stealthActive)) {
            AntiTamperDetector.ProtectedContextUpdate.ARM -> lastShieldGuardContextElapsedMs = nowElapsed
            AntiTamperDetector.ProtectedContextUpdate.CLEAR -> lastShieldGuardContextElapsedMs = 0L
            AntiTamperDetector.ProtectedContextUpdate.KEEP -> Unit
        }
        val (lockedAction, matchedTarget) = LockedAppTamperDetector.evaluateContextUpdate(
            packageName = pkg,
            screenTexts = uiContext.textsAndDescriptions,
            targets = currentLockedAppTargets(prefs),
            viewIds = uiContext.viewIds,
            classNames = uiContext.classNames
        )
        when (lockedAction) {
            LockedAppContextAction.ARM -> {
                lastLockedAppTarget = matchedTarget
                lastLockedAppContextElapsedMs = nowElapsed
            }
            LockedAppContextAction.CLEAR -> clearLockedAppContext()
            LockedAppContextAction.KEEP -> Unit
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
                    } else if (!stopProtectedRowClick(eventPkg, clickedTexts, uiContext, nowElapsed)) {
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
            restrictDateTime = prefs.isProtectionEnabled() && (isChildRole || prefs.isPersonalUse()),
            includeStealthAlias = stealthActive,
            viewIds = uiContext.viewIds,
            classNames = uiContext.classNames,
            isPhoneInEnglish = service.resources.configuration.locale0() == "en" &&
                uiContext.textsAndDescriptions.count { text -> text.any { it.isLetter() && it.code > 0x24F } } < 3,
            namesOtherApp = { namesOtherApp(uiContext.textsAndDescriptions) }
        )
        if (isTamper) {
            val actionLabel = AntiTamperDetector.describeTamperAction(uiContext.textsAndDescriptions)
            triggerAntiTamperPrompt(pkg, actionLabel, nowElapsed)
            return
        }
        val lockedHit = LockedAppTamperDetector.detectTamperAttempt(
            packageName = pkg,
            screenTexts = uiContext.textsAndDescriptions,
            targets = currentLockedAppTargets(prefs),
            isGuardActive = isLockedAppGuardActive(prefs),
            stickyTarget = lastLockedAppTarget,
            stickyElapsedMs = lastLockedAppContextElapsedMs,
            nowElapsedMs = nowElapsed,
            viewIds = uiContext.viewIds,
            classNames = uiContext.classNames
        )
        if (lockedHit != null) {
            lastLockedAppTarget = lockedHit.target
            lastLockedAppContextElapsedMs = nowElapsed
            triggerAntiTamperPrompt(pkg, lockedHit.actionLabel, nowElapsed)
            return
        }
        checkAntiBypass(pkg, uiContext, nowElapsed)
    }

    private fun android.content.res.Configuration.locale0(): String =
        androidx.core.os.ConfigurationCompat.getLocales(this)[0]?.language.orEmpty()

    @Volatile
    private var otherAppLabels: Set<String> = emptySet()

    @Volatile
    private var otherAppLabelsReadElapsedMs: Long = 0L

    private fun namesOtherApp(texts: List<String>): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (otherAppLabels.isEmpty() || now - otherAppLabelsReadElapsedMs > APP_LABELS_MAX_AGE_MS) {
            val pm = service.packageManager
            otherAppLabels = runCatching {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .filter { it.activityInfo?.packageName != service.packageName }
                    .mapNotNull { it.activityInfo?.applicationInfo?.loadLabel(pm)?.toString()?.trim() }
                    .filter { it.isNotEmpty() }
                    .toSet()
            }.getOrDefault(emptySet())
            otherAppLabelsReadElapsedMs = now
        }
        return texts.any { it.trim() in otherAppLabels }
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
        val lockedTargets = if (AntiTamperDetector.isPlayStorePackage(pkg)) {
            currentLockedAppTargets(prefs)
        } else {
            emptyList()
        }
        val appLabel = service.container.usageStatsCollector.resolveAppLabel(pkg)
        val bypass = AntiBypassDetector.evaluate(
            packageName = pkg,
            uiContext = uiContext,
            antiBypassGuardEnabled = true,
            isSetupComplete = true,
            isTamperBypassActive = false,
            appLabel = appLabel,
            lockedTargets = lockedTargets
        )
        if (!bypass.blocked) return
        if (AntiTamperDetector.isPlayStorePackage(pkg)) {
            softBlockPlayStorePage(bypass, nowElapsed, lockedTargets)
        } else {
            triggerAntiTamperPrompt(pkg, bypass.actionLabel, nowElapsed)
        }
    }

    /**
     * Takes the user off a VPN / cloner page or locked app search in Play Store: clears the search
     * text, else steps back one page, else restarts the store on its home page.
     */
    private fun softBlockPlayStorePage(
        bypass: BypassAttemptDecision,
        nowElapsed: Long,
        lockedTargets: List<LockedAppTarget> = emptyList()
    ) {
        if (nowElapsed - lastStoreSoftBlockElapsedMs < STORE_SOFT_BLOCK_INTERVAL_MS) return
        val cleared = clearBypassStoreQuery(lockedTargets)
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
            bypass.toastMessage.ifBlank { "VPN and app cloners are blocked. Search for something else." },
            Toast.LENGTH_SHORT
        ).show()
        pushTamperAlert(
            title = "Play Store: ${bypass.actionLabel.replaceFirstChar { it.uppercase() }}",
            detail = bypass.detail,
            nowElapsed = nowElapsed
        )
    }

    private fun clearBypassStoreQuery(lockedTargets: List<LockedAppTarget> = emptyList()): Boolean {
        val root = service.rootInActiveWindow ?: return false
        if (!AntiTamperDetector.isPlayStorePackage(root.packageName?.toString())) return false
        val field = findEditableStoreInput(root) ?: return false
        val queryText = field.text?.toString().orEmpty()
        val isBlockedQuery = AntiBypassDetector.isBypassAppSearchOrTitle(queryText) ||
            AntiBypassDetector.matchesLockedPlayStoreQuery(queryText, lockedTargets)
        if (!isBlockedQuery) return false
        val args = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
        }
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findEditableStoreInput(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }?.let { return it }
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 48) {
            val node = queue.removeFirst()
            visited++
            if (node.isEditable && !node.text.isNullOrBlank()) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let(queue::add)
            }
        }
        return null
    }

    /**
     * Reads the page again and keeps doing so while Settings stays in front: a slow phone fills the page
     * long after it opened, and the events for that can all fall into the scan pause.
     */
    internal fun scheduleDelayedTamperRescan(targetPkg: String, delayMs: Long = 140L, emptyTries: Int = 0) {
        if (!AntiTamperDetector.isSettingsOrInstallerPackage(targetPkg) &&
            !AntiTamperDetector.isPlayStorePackage(targetPkg)
        ) {
            return
        }
        pendingTamperRescanRunnable?.let { service.mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingTamperRescanRunnable = null
            val activeRoot = service.rootInActiveWindow
            if (activeRoot == null) {
                if (emptyTries < SETTINGS_EMPTY_TRIES) {
                    scheduleDelayedTamperRescan(targetPkg, SETTINGS_WATCH_MS, emptyTries + 1)
                }
                return@Runnable
            }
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
            if (AntiTamperDetector.isSettingsOrInstallerPackage(rootPkg) ||
                AntiTamperDetector.isPlayStorePackage(rootPkg)
            ) {
                scheduleDelayedTamperRescan(rootPkg, SETTINGS_WATCH_MS)
            }
        }
        pendingTamperRescanRunnable = task
        service.mainHandler.postDelayed(task, delayMs)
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
            if (actionLabel == "date & time settings") {
                // Let Settings pop DateTimeSettingsActivity off its task stack before leaving for Home.
                service.mainHandler.postDelayed({
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                }, 110L)
            } else {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }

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
            detail = "Blocked $actionLabel until the ${pinName()} is entered",
            nowElapsed = nowElapsed
        )
    }

    private fun pinName(): String = if (service.container.preferences.isPersonalUse()) "Personal PIN" else "Parent PIN"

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
        val childId = prefs.getOrCreateChildDeviceId()
        val parentId = prefs.getChildParentId()
        // Signal the Parent immediately over the already-open RTDB WebSocket before touching VPN or local state.
        service.container.presenceManager.markRemovalConfirmed(childId)
        service.serviceScope.launch(Dispatchers.IO) {
            val remoteResult = kotlinx.coroutines.withTimeoutOrNull(1_800L) {
                service.container.firebaseRepository.unlinkChildDevice(
                    childDeviceId = childId,
                    reason = com.example.app.data.remote.FirebaseRepository.REASON_CHILD_UNINSTALL,
                    knownParentId = parentId
                )
            }
            service.container.childUnlinkManager.unlinkLocally(
                deleteRemoteDocument = remoteResult?.isSuccess != true,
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
        // Notify every paired child over the open RTDB WebSocket immediately before Firestore writes finish.
        service.container.presenceManager.markParentRemovalConfirmed(parentId)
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
                    detail = "Blocked the power menu until the ${pinName()} is entered",
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    private companion object {
        const val SETTINGS_WATCH_MS = 900L
        const val APP_LABELS_MAX_AGE_MS = 10 * 60_000L
        const val SETTINGS_EMPTY_TRIES = 15
        const val LOCK_ESCAPE_TRIES = 6
        const val LOCK_ESCAPE_CHECK_MS = 200L
        val NOTIFICATION_SHADE_VIEW_IDS = listOf(
            "notification_stack_scroller",
            "quick_settings_panel",
            "quick_qs_panel",
            "qs_frame",
            "control_center",
            "settings_button"
        )
    }
}

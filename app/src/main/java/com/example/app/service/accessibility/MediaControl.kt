package com.example.app.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.service.monitor.LockOverlayMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Stops playback, leaves apps and closes floating picture-in-picture windows. */
internal class MediaControl(private val service: GuardianAccessibilityService) {

    @Volatile
    internal var lastEvictionElapsedMs: Long = 0L

    @Volatile
    private var lastEvictedPkg: String = ""

    @Volatile
    private var lastPipDismissElapsedMs: Long = 0L

    internal val audioFocusLock = Any()

    @Volatile
    internal var activeAudioFocusRequest: Any? = null

    @Volatile
    internal var activeAudioFocusListener: AudioManager.OnAudioFocusChangeListener? = null

    @Volatile
    private var lastPipEvictElapsedMs: Long = 0L

    @Volatile
    private var lastPopupEvictElapsedMs: Long = 0L

    internal var abandonAudioFocusRunnable: Runnable? = null

    internal fun abandonPendingAudioFocus() {
        val am = service.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val reqToAbandon: Any?
        val listenerToAbandon: AudioManager.OnAudioFocusChangeListener?
        synchronized(audioFocusLock) {
            abandonAudioFocusRunnable?.let { service.mainHandler.removeCallbacks(it) }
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

    internal fun stopActiveMediaPlayback() {
        val am = service.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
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
        service.mainHandler.postDelayed(abandonRunnable, 900L)
    }

    internal fun stopMediaAndExitToHome(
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
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            }
            service.serviceScope.launch {
                // A video that is still playing when Home is pressed moves into a floating window.
                delay(if (sendBackFirst) 85L else 140L)
                service.mainHandler.post {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                }
                if (targetPackage.isNotBlank()) {
                    delay(200L)
                    service.mainHandler.post { dismissPipWindowsForPackages(setOf(targetPackage)) }
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            executeExit()
        } else {
            service.mainHandler.post { executeExit() }
        }
    }

    internal fun handlePipControlInteractionAsync(nowElapsed: Long, explicitPkg: String = "") {
        service.serviceScope.launch {
            val policy = service.container.policyDao.getPolicy()?.toDomain() ?: return@launch
            if (!policy.protectionEnabled) return@launch
            val now = System.currentTimeMillis()
            val today = service.container.dailyUsageDao.getByDate(AppPreferences.todayDateKey(now))
            val totalReels = today?.dailyReelsCount ?: 0
            val perAppMap = today?.perAppReelsMap().orEmpty()
            val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
            val blockedSet = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, now)

            service.mainHandler.post {
                val offendingPkg = findOffendingPipPackage(blockedSet, policy, totalReels, perAppMap, explicitPkg)
                if (offendingPkg.isNotBlank() && !service.container.preferences.isContentOverrideActive(offendingPkg)) {
                    stopActiveMediaPlayback()
                    dismissPipWindowsForPackages(setOf(offendingPkg))
                    if (offendingPkg in blockedSet && !service.container.policyEnforcementCoordinator.overlayLockManager.isShowing()) {
                        val appName = service.container.usageStatsCollector.resolveAppLabel(offendingPkg)
                        service.container.policyEnforcementCoordinator.overlayLockManager.showAppBlocked(
                            appName = appName,
                            targetPackage = offendingPkg,
                            studyModeActive = policy.studyModeEnabled || scheduleState.isStudyModeActive,
                            onReturnHome = { stopMediaAndExitToHome(offendingPkg, sendBackFirst = false) },
                            onRequestBonusReels = { customAmount, customReason ->
                                service.container.policyEnforcementCoordinator.requestCustomExtension(
                                    childDeviceId = policy.childDeviceId,
                                    requestType = com.example.app.domain.model.BonusRequestType.APP_ACCESS_MINUTES,
                                    requestedReels = 0,
                                    requestedMinutes = customAmount,
                                    reason = customReason.ifBlank { "Requested +$customAmount min access to $appName" },
                                    targetPackage = offendingPkg
                                )
                            },
                            onParentOverride = { service.container.policyEnforcementCoordinator.grantShortOverrideBypass(offendingPkg) }
                        )
                    } else if (nowElapsed > 0L &&
                        explicitPkg.isNotBlank() &&
                        !service.container.policyEnforcementCoordinator.overlayLockManager.isShowing()
                    ) {
                        val (effLimit, effCount) = policy.resolvedReelsLimitAndCount(
                            offendingPkg,
                            totalReels,
                            perAppMap,
                            now
                        )
                        service.reelsGuard.enforceReelsLimitExceeded(policy.childDeviceId, effLimit, effCount, offendingPkg)
                    }
                }
            }
        }
    }

    internal suspend fun evictBlockedPipIfOpen(policy: com.example.app.domain.model.ChildDevicePolicy, now: Long) {
        val today = service.container.dailyUsageDao.getByDate(AppPreferences.todayDateKey(now))
        val totalReels = today?.dailyReelsCount ?: 0
        val perAppMap = today?.perAppReelsMap().orEmpty()
        val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, now)
        val blockedSet = policy.effectiveBlockedPackages(scheduleState.isStudyModeActive, now)

        service.mainHandler.post {
            val offendingPkg = findOffendingPipPackage(blockedSet, policy, totalReels, perAppMap)
            if (offendingPkg.isNotBlank() && !service.container.preferences.isContentOverrideActive(offendingPkg)) {
                val nowElapsed = SystemClock.elapsedRealtime()
                if (nowElapsed - lastPipEvictElapsedMs >= 2_000L) {
                    lastPipEvictElapsedMs = nowElapsed
                    stopActiveMediaPlayback()
                }
                dismissPipWindowsForPackages(setOf(offendingPkg))
            }
        }
    }

    /**
     * Called again and again while a lock popup is open. An app reopened from Recents or a
     * notification, or one that slipped into a floating window, must not keep playing behind it.
     */
    internal fun evictBehindPopup(mode: LockOverlayMode, targetKey: String, stillPlaying: Boolean) {
        val lockMgr = service.container.policyEnforcementCoordinator.overlayLockManager
        if (!lockMgr.isOverlayAttached()) {
            lockMgr.stopPlaybackSilencer()
            return
        }
        val blocksOneApp = mode == LockOverlayMode.REELS_LIMIT_REACHED ||
            mode == LockOverlayMode.APP_BLOCKED ||
            mode == LockOverlayMode.APP_TIME_LIMIT_REACHED
        if (!blocksOneApp && mode != LockOverlayMode.MINDFUL_BREAK) return
        val target = targetKey.substringBefore(':').takeIf { blocksOneApp && it.contains('.') }.orEmpty()
        fun isBlocked(pkg: String): Boolean {
            val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
            return if (target.isNotBlank()) canonical == target else SocialAppCatalog.isShortFormCapablePackage(canonical)
        }
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        // Android leaves windows that the popup covers completely out of this list. Sound is then
        // the only sign that a video app was opened behind it.
        var openBehind = stillPlaying
        for (win in runCatching { service.windows }.getOrNull().orEmpty()) {
            if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val floating = isMiniFloatingPipWindow(win)
            val root = win.root ?: continue
            val pkg = root.packageName?.toString().orEmpty()
            if (floating) {
                // The system answers for a floating window itself, without naming the app in it.
                if (pkg.isBlank() || pkg == "com.android.systemui" || isBlocked(pkg)) dismissFloatingWindow(root)
            } else if (pkg != service.packageName && isBlocked(pkg)) {
                openBehind = true
            }
            if (shouldRecycle) {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }
        val now = SystemClock.elapsedRealtime()
        if (openBehind && now - lastPopupEvictElapsedMs >= 900L) {
            lastPopupEvictElapsedMs = now
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        }
    }

    private fun dismissFloatingWindow(root: AccessibilityNodeInfo): Boolean =
        runCatching { root.performAction(AccessibilityNodeInfo.ACTION_DISMISS) }.getOrDefault(false)

    internal fun isMiniWindowOpen(): Boolean =
        runCatching { service.windows }.getOrNull().orEmpty().any { isMiniFloatingPipWindow(it) }

    internal fun isMiniFloatingPipWindow(win: AccessibilityWindowInfo): Boolean {
        if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return win.isInPictureInPictureMode
        }
        if (win.isFocused || win.isActive) return false
        val bounds = Rect()
        win.getBoundsInScreen(bounds)
        val screen = ScreenSize.of(service)
        val sw = screen.width
        val sh = screen.height
        val isCompactPipSize = bounds.width() in (sw * 0.18f).toInt()..(sw * 0.65f).toInt() &&
            bounds.height() in (sh * 0.08f).toInt()..(sh * 0.36f).toInt()
        val isNotSystemBar = !(bounds.top == 0 && bounds.height() < (sh * 0.12f).toInt()) &&
            !(bounds.bottom >= (sh * 0.92f).toInt() && bounds.width() >= (sw * 0.80f).toInt())
        return isCompactPipSize && isNotSystemBar
    }

    /** YouTube's long videos have a limit of their own. A Short is always taller than wide. */
    private fun showsLongVideo(win: AccessibilityWindowInfo, canonicalPkg: String): Boolean {
        if (canonicalPkg != com.example.app.domain.model.ChildDevicePolicy.YOUTUBE_PACKAGE) return false
        val bounds = Rect()
        win.getBoundsInScreen(bounds)
        return bounds.width() > bounds.height()
    }

    private fun findOffendingPipPackage(
        blockedSet: Set<String>,
        policy: com.example.app.domain.model.ChildDevicePolicy,
        totalReels: Int,
        perAppMap: Map<String, Int>,
        fallbackPkg: String = ""
    ): String {
        val appWindows = runCatching { service.windows }.getOrNull().orEmpty()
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
            if (winPkg.isBlank() || winPkg == service.packageName) continue
            val canonical = SocialAppCatalog.canonicalPackageFor(winPkg)
            val isBlocked = winPkg in blockedSet || canonical in blockedSet
            val isReelsExhausted = SocialAppCatalog.isShortFormCapablePackage(canonical) &&
                !showsLongVideo(win, canonical) &&
                policy.isReelsLimitExceededForApp(canonical, totalReels, perAppMap)
            if (isBlocked || isReelsExhausted) {
                found = canonical
                break
            }
        }
        val miniWindow = appWindows.firstOrNull { isMiniFloatingPipWindow(it) }
        if (found.isBlank() && fallbackPkg.isNotBlank() && miniWindow != null) {
            val canonical = SocialAppCatalog.canonicalPackageFor(fallbackPkg)
            val isBlocked = fallbackPkg in blockedSet || canonical in blockedSet
            val isReelsExhausted = SocialAppCatalog.isShortFormCapablePackage(canonical) &&
                !showsLongVideo(miniWindow, canonical) &&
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

        val appWindows = runCatching { service.windows }.getOrNull().orEmpty()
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
                dismissFloatingWindow(root) || clickPipCloseNodeInTree(root, requirePipNamespace = false)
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
}

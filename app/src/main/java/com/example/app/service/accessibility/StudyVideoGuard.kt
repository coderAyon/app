package com.example.app.service.accessibility

import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ContentVerdict
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.domain.model.StudyAudioStealOutcome
import com.example.app.domain.model.StudyContentClassifier
import com.example.app.domain.model.StudySessionOutcome
import com.example.app.domain.model.StudyTitleModel
import com.example.app.domain.model.YouTubeStudySessionState
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.COMMENT_HEADER_COUNT_REGEX
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.SHORTS_TAP_TARGET_IDS
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.sharedStudySessionState
import com.example.app.service.monitor.ShieldNotificationHiderService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pauses YouTube videos that are not study content and keeps them paused while the popup is open.
 *
 * The short bypass after unlocking a limit or a blocked app does not apply here: Study Mode stays on
 * until it is switched off, and a single video can be unlocked from its own popup.
 */
internal class StudyVideoGuard(private val service: GuardianAccessibilityService) {

    private val studyChecks = LatestOnly()

    @Volatile
    internal var lastStudyCheckElapsedMs: Long = 0L

    @Volatile
    internal var pendingYouTubeStudyRescanRunnable: Runnable? = null

    // The last scan of the YouTube screen that could actually identify the video.
    @Volatile
    private var lastStudyVerdictElapsedMs: Long = 0L

    @Volatile
    private var lastSearchOrTypingElapsedMs: Long = 0L

    @Volatile
    private var lastOwnPauseTapElapsedMs: Long = -10_000L

    private val studyPauseRetry = StudyPauseRetry()
    private val studyPauseWatch = Runnable { continueStudyPause() }

    internal val studySessionState: YouTubeStudySessionState
        get() = sharedStudySessionState

    internal fun clearTransientStudyPauseState() {
        service.mainHandler.removeCallbacks(studyPauseWatch)
        pendingYouTubeStudyRescanRunnable?.let { service.mainHandler.removeCallbacks(it) }
        pendingYouTubeStudyRescanRunnable = null
        studySessionState.clearTransientState()
        lastStudyCheckElapsedMs = 0L
        lastSearchOrTypingElapsedMs = 0L
        service.mediaControl.abandonPendingAudioFocus()
        val lockManager = service.container.policyEnforcementCoordinator.overlayLockManager
        if (lockManager.currentMode() == com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED) {
            lockManager.hideOverlay()
        }
    }

    internal var youtubeStudyPlaybackWatchJob: Job? = null

    /**
     * A page that has finished loading sends no more events, so without this a video that starts
     * after its title appeared would only be looked at again seconds later.
     */
    private val playbackStarted by lazy {
        @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
        object : AudioManager.AudioPlaybackCallback() {
            private var active = 0

            override fun onPlaybackConfigChanged(configs: MutableList<android.media.AudioPlaybackConfiguration>?) {
                val now = configs.orEmpty().count {
                    it.audioAttributes.usage in setOf(AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_UNKNOWN)
                }
                val started = now > active
                active = now
                if (started && isYouTubeWindowVisible()) {
                    scheduleDelayedYouTubeStudyRescan(ChildDevicePolicy.YOUTUBE_PACKAGE, 60L)
                }
            }
        }
    }

    internal fun startListeningForPlayback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            service.getSystemService(AudioManager::class.java)
                ?.registerAudioPlaybackCallback(playbackStarted, service.mainHandler)
        }
    }

    internal fun stopListeningForPlayback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            service.getSystemService(AudioManager::class.java)?.unregisterAudioPlaybackCallback(playbackStarted)
        }
    }

    internal fun scheduleDelayedYouTubeStudyRescan(
        pkg: String,
        delayMs: Long,
        replaceExisting: Boolean = true
    ) {
        if (SocialAppCatalog.canonicalPackageFor(pkg) != ChildDevicePolicy.YOUTUBE_PACKAGE) return
        if (!replaceExisting && pendingYouTubeStudyRescanRunnable != null) return
        pendingYouTubeStudyRescanRunnable?.let { service.mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingYouTubeStudyRescanRunnable = null
            val prefs = service.container.preferences
            val lockManager = service.container.policyEnforcementCoordinator.overlayLockManager
            if (!prefs.isProtectionEnabled() ||
                lockManager.isMandatoryLockActive() ||
                lockManager.currentMode() == com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
            ) {
                return@Runnable
            }
            if (!service.isPackageInForegroundOrWindow(pkg)) return@Runnable
            lastStudyCheckElapsedMs = SystemClock.elapsedRealtime()
            checkYouTubeStudyModeAsync(pkg, fromPlayOrTap = false)
        }
        pendingYouTubeStudyRescanRunnable = task
        service.mainHandler.postDelayed(task, delayMs)
    }

    internal fun checkYouTubeStudyModeAsync(pkg: String, fromPlayOrTap: Boolean) {
        service.serviceScope.launch {
            val snapshot = service.loadActiveLocalPolicySnapshot() ?: return@launch
            val policy = snapshot.policy
            val now = System.currentTimeMillis()
            if (!policy.isYoutubeStudyFilterActive()) {
                studySessionState.clearTransientState()
                service.mainHandler.post {
                    service.mediaControl.abandonPendingAudioFocus()
                    if (service.container.policyEnforcementCoordinator.overlayLockManager.currentMode() ==
                        com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                    ) {
                        service.container.policyEnforcementCoordinator.overlayLockManager.hideOverlay()
                    }
                }
                return@launch
            }
            evaluateYouTubeStudyMode(pkg, fromPlayOrTap)
        }
    }

    internal fun isLikelyYouTubePlayTap(event: AccessibilityEvent): Boolean {
        // Our own tap on the pause button is reported like one from the user.
        if (SystemClock.elapsedRealtime() - lastOwnPauseTapElapsedMs < 900L) return false
        val clickedTexts = (service.screenReader.extractEventTexts(event) + service.screenReader.extractClickedNodeTexts(event))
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
            val screen = ScreenSize.of(service)
            val screenHeight = screen.height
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
        val root = runCatching { service.rootInActiveWindow }.getOrNull() ?: return false
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val targetRoot = service.screenReader.findTargetAppWindowRoot(targetPkg, root) ?: run {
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
        service.mainHandler.removeCallbacks(studyPauseWatch)
        service.mainHandler.postDelayed(studyPauseWatch, studyPauseRetry.nextDelayMs)
    }

    private fun continueStudyPause() {
        val mode = service.container.policyEnforcementCoordinator.overlayLockManager.currentMode()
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
        service.mainHandler.postDelayed(studyPauseWatch, studyPauseRetry.nextDelayMs)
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
            (service.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.isMusicActive == true
        }.getOrDefault(false)
        return StudyPauseRetry.isPlaying(youtubePlaying, otherPlaying, audioActive)
    }

    private fun isPlayingState(state: Int?): Boolean =
        state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING

    /** Throws when notification access is off. Callers fall back to the audio state. */
    private fun activeMediaControllers(): List<MediaController> {
        val manager = service.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return emptyList()
        return manager.getActiveSessions(ComponentName(service, ShieldNotificationHiderService::class.java))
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
        val am = service.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val now = SystemClock.uptimeMillis()
        runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
        }
        // Request permanent AUDIOFOCUS_GAIN so Android dispatches AUDIOFOCUS_LOSS to YouTube.
        // While holdUntilStudyOrPin = true, our listener intercepts any attempt by YouTube to
        // retake audio focus (resume playing) until a Study video, PIN unlock, or app exit occurs.
        service.mediaControl.abandonPendingAudioFocus()
        val effectivePkg = targetPkg.ifBlank { ChildDevicePolicy.YOUTUBE_PACKAGE }
        val listener = AudioManager.OnAudioFocusChangeListener { focusChange ->
            if (focusChange == AudioManager.AUDIOFOCUS_LOSS || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                val nowElapsed = SystemClock.elapsedRealtime()
                val overlayShowing = service.container.policyEnforcementCoordinator.overlayLockManager.currentMode() ==
                    com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED
                when (studySessionState.onAudioFocusStolen(nowElapsed, overlayShowing)) {
                    StudyAudioStealOutcome.Ignore -> Unit
                    StudyAudioStealOutcome.SilentRePauseAndHold -> {
                        service.mainHandler.post {
                            if (studySessionState.holdStudyAudioFocus && service.isPackageInForegroundOrWindow(effectivePkg)) {
                                if (service.container.policyEnforcementCoordinator.overlayLockManager.currentMode() ==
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
                        service.mainHandler.post {
                            if (studySessionState.holdStudyAudioFocus && service.isPackageInForegroundOrWindow(effectivePkg) &&
                                service.container.policyEnforcementCoordinator.overlayLockManager.currentMode() == null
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
            synchronized(service.mediaControl.audioFocusLock) {
                service.mediaControl.activeAudioFocusRequest = req
                service.mediaControl.activeAudioFocusListener = listener
            }
            runCatching { am.requestAudioFocus(req) }
        } else {
            synchronized(service.mediaControl.audioFocusLock) {
                service.mediaControl.activeAudioFocusListener = listener
            }
            @Suppress("DEPRECATION")
            runCatching {
                am.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
        }
        if (!holdUntilStudyOrPin) {
            val abandonRunnable = Runnable { service.mediaControl.abandonPendingAudioFocus() }
            synchronized(service.mediaControl.audioFocusLock) {
                service.mediaControl.abandonAudioFocusRunnable = abandonRunnable
            }
            service.mainHandler.postDelayed(abandonRunnable, 350L)
        }
    }

    private data class YouTubeStudyPayload(
        val uiContext: ScreenUiContext,
        val activeTitle: String,
        val activeChannel: String,
        val hasHighConfidenceTitle: Boolean,
        val caption: String = "",
        val isUiPlaying: Boolean = false,
        val isSearchOrTyping: Boolean = false,
        /** The buttons under the title are there, so no more details about the video will follow. */
        val pageLoaded: Boolean = false
    )

    internal suspend fun evaluateYouTubeStudyMode(pkg: String, fromPlayOrTap: Boolean) =
        studyChecks.run(fromPlayOrTap) { tapped -> checkStudyContent(pkg, tapped) }

    private suspend fun checkStudyContent(pkg: String, fromPlayOrTap: Boolean) {
        val lockManagerPre = service.container.policyEnforcementCoordinator.overlayLockManager
        if (lockManagerPre.currentMode() == com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED) {
            return
        }

        // Off the main thread: YouTube answers slowly while a page loads, and the popup needs that thread.
        val (scanId, payload) = withContext(Dispatchers.Default) {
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
            isSearchOrTyping = payload.isSearchOrTyping,
            pageLoaded = payload.pageLoaded
        )

        withContext(Dispatchers.Main) {
            val lockManager = service.container.policyEnforcementCoordinator.overlayLockManager
            val prefs = service.container.preferences
            if (!prefs.isProtectionEnabled() || lockManager.isMandatoryLockActive()) {
                return@withContext
            }
            if (lockManager.currentMode() != null) {
                return@withContext
            }
            if (!service.isPackageInForegroundOrWindow(pkg)) return@withContext
            if (!studySessionState.isCurrentScan(scanId)) return@withContext
            val typingNow = payload.isSearchOrTyping ||
                StudyContentClassifier.isYouTubeSearchOrTypingActive(payload.uiContext)
            lastSearchOrTypingElapsedMs = if (typingNow) SystemClock.elapsedRealtime() else 0L
            if (decision.verdict != ContentVerdict.NEUTRAL) {
                lastStudyVerdictElapsedMs = SystemClock.elapsedRealtime()
            }

            val am = service.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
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
                    service.mediaControl.abandonPendingAudioFocus()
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
                    val mediaTitle = readYouTubeMediaSessionInfo()?.title.orEmpty()
                    if (!studySessionState.shouldThrottlePause(key, nowElapsed, force = fromPlayOrTap || mediaCurrentlyPlaying)) {
                        studySessionState.markPauseDispatched(key, nowElapsed, mediaTitle)
                        pauseMediaPlaybackOnce(pkg, holdUntilStudyOrPin = true)
                    } else {
                        studySessionState.markPauseDispatched(key, nowElapsed, mediaTitle)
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
                            service.mediaControl.abandonPendingAudioFocus()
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

    internal data class YouTubeMediaSessionInfo(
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
        service.mainHandler.postDelayed({
            val overlayMode = service.container.policyEnforcementCoordinator.overlayLockManager.currentMode()
            if (overlayMode != null || !service.isPackageInForegroundOrWindow(ChildDevicePolicy.YOUTUBE_PACKAGE)) {
                return@postDelayed
            }
            if (!com.example.app.service.monitor.FingerprintGateActivity.isActive) {
                if (isYouTubePlaying()) return@postDelayed
                val audio = service.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@postDelayed
                val now = SystemClock.uptimeMillis()
                runCatching {
                    audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
                    audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
                }
            }
            if (attemptsLeft > 1) resumeYouTubeAfterUnlock(attemptsLeft - 1)
        }, 600L)
    }

    internal fun isYouTubeWindowVisible(): Boolean {
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        return runCatching {
            service.windows?.any { window ->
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

    internal fun startYouTubeStudyPlaybackWatch() {
        youtubeStudyPlaybackWatchJob?.cancel()
        youtubeStudyPlaybackWatchJob = service.serviceScope.launch {
            var lastObservedTitle = ""
            var consecutiveSameTitleCount = 0
            var titleModelReady = false
            while (true) {
                delay(1_200L)
                val snapshot = service.loadActiveLocalPolicySnapshot()
                val prefs = service.container.preferences
                val now = System.currentTimeMillis()
                if (snapshot == null ||
                    !prefs.isProtectionEnabled() ||
                    !snapshot.policy.isYoutubeStudyFilterActive()
                ) {
                    lastObservedTitle = ""
                    consecutiveSameTitleCount = 0
                    continue
                }
                // So that the first video does not have to wait for it.
                if (!titleModelReady) {
                    StudyTitleModel.prepare()
                    titleModelReady = true
                }
                val ytMedia = readYouTubeMediaSessionInfo()
                if (ytMedia == null) {
                    lastObservedTitle = ""
                    consecutiveSameTitleCount = 0
                    continue
                }
                val lockManager = service.container.policyEnforcementCoordinator.overlayLockManager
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
                if (isActiveYouTubeInShortsUi(service.currentForegroundPackage)) {
                    lastObservedTitle = ""
                    consecutiveSameTitleCount = 0
                    continue
                }
                // Auto-clear a stale non-study pause overlay if YouTube moved to a real Study video;
                // otherwise block media-key / headset / PiP playback from leaking behind the overlay.
                if (mode == com.example.app.service.monitor.LockOverlayMode.STUDY_CONTENT_PAUSED) {
                    if (decision?.verdict == ContentVerdict.STUDY &&
                        studySessionState.hasMovedToAnotherVideo(ytMedia.title, SystemClock.elapsedRealtime())
                    ) {
                        withContext(Dispatchers.Main) {
                            studySessionState.clearTransientState()
                            service.mediaControl.abandonPendingAudioFocus()
                            lockManager.hideOverlay()
                        }
                    }
                    continue
                }
                if (mode != null || lockManager.isMandatoryLockActive()) continue
                val fg = service.currentForegroundPackage
                if (fg == service.packageName) continue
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
                // Let the foreground accessibility evaluator lead when on an active YouTube screen,
                // and avoid popping up over the keyboard while typing in the YouTube search bar.
                if (inYouTube && nowElapsed - lastStudyVerdictElapsedMs < 1_500L) continue
                if (inYouTube && lastSearchOrTypingElapsedMs > 0L &&
                    nowElapsed - lastSearchOrTypingElapsedMs < 2_500L
                ) continue
                val settled = consecutiveSameTitleCount >= 2 || !decision.needsMetadataConfirmation
                if (!settled) continue

                withContext(Dispatchers.Main) {
                    if (!prefs.isProtectionEnabled() ||
                        lockManager.isMandatoryLockActive() || lockManager.currentMode() != null ||
                        service.currentForegroundPackage == service.packageName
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
                        StudySessionOutcome.AllowStudyAndReleaseFocus -> service.mediaControl.abandonPendingAudioFocus()
                        StudySessionOutcome.KeepExistingState,
                        StudySessionOutcome.NoOp,
                        is StudySessionOutcome.ScheduleConfirmationScan -> Unit
                        StudySessionOutcome.SilentRePauseOnly -> {
                            pauseMediaPlaybackOnce(ChildDevicePolicy.YOUTUBE_PACKAGE, holdUntilStudyOrPin = true)
                        }
                        is StudySessionOutcome.PauseAndShowLock -> {
                            val key = outcome.videoKey
                            val lockedDecision = outcome.decision
                            studySessionState.markPauseDispatched(key, evalElapsed, ytMedia.title)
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
                                    service.mediaControl.abandonPendingAudioFocus()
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
            val root = runCatching { service.rootInActiveWindow }.getOrNull()
            val targetRoot = service.screenReader.findTargetAppWindowRoot(foregroundPkg, root)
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

    internal fun readYouTubeMediaSessionInfo(): YouTubeMediaSessionInfo? {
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

    private val adPanelClose =
        Regex("""^(?:close (?:the )?ad panel|বিজ্ঞাপন প্যানেল বন্ধ করুন)$""", RegexOption.IGNORE_CASE)
    private var lastAdPanelCloseElapsedMs = 0L

    /**
     * An ad can open a panel over the whole page, title included, while the video plays on. With
     * notification access the title is known anyway; without it the panel has to go.
     */
    private fun closeAdPanel(closeButton: AccessibilityNodeInfo) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastAdPanelCloseElapsedMs < 2_000L || readYouTubeMediaSessionInfo() != null) return
        lastAdPanelCloseElapsedMs = now
        runCatching { closeButton.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
    }

    private fun extractYouTubeStudyContext(targetPkg: String): YouTubeStudyPayload {
        val viewIds = ArrayList<String>(96)
        val texts = ArrayList<String>(160)
        val classes = ArrayList<String>(48)
        val inputs = ArrayList<String>(8)
        val titleCandidates = ArrayList<TitleCandidate>(8)
        val channelCandidates = ArrayList<TitleCandidate>(6)

        val screen = ScreenSize.of(service)
        val screenWidth = screen.width
        val screenHeight = screen.height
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
        var playerTopPx = Int.MAX_VALUE
        val smallLabelTops = ArrayList<Int>(24)
        var isUiPlaying = false
        var sawEditableSearch = false

        val imeVisible = runCatching {
            service.windows?.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } == true
        }.getOrDefault(false)
        if (imeVisible) {
            inputs.add("__ime_open__")
        }

        val root = runCatching { service.rootInActiveWindow }.getOrNull()
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val targetRoot = service.screenReader.findTargetAppWindowRoot(targetPkg, root)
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
                        if (desc != null && adPanelClose.containsMatchIn(desc)) closeAdPanel(node)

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
                            bottom in (screenHeight * 0.16f).toInt()..(screenHeight * 0.80f).toInt()
                        ) {
                            // The upper one, as a recommended video further down can have a player too.
                            if (top < playerTopPx || (top == playerTopPx && bottom > playerBottomPx)) {
                                playerTopPx = top
                                playerBottomPx = bottom
                            }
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
                                        label == "save to playlist" ||
                                        StudyContentClassifier.isBanglaButtonLabel(label)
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
                            if (validBounds && width <= screenWidth * 0.2f) smallLabelTops.add(top)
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
                                    isInWatchTitleArea(top, bottom, screenHeight, playerBottomPx) &&
                                    width >= (screenWidth * 0.14f).toInt() &&
                                    left <= (screenWidth * 0.25f).toInt() &&
                                    candidateText.length in 2..220
                                val inLandscapeTitleZone = isLandscape && validBounds &&
                                    top in 0..(screenHeight * 0.34f).toInt() &&
                                    width >= (screenWidth * 0.18f).toInt() &&
                                    left <= (screenWidth * 0.25f).toInt() &&
                                    candidateText.length in 2..220

                                val priority = when {
                                    isExactTitleId && (!validBounds || top < (screenHeight * 0.64f).toInt() ||
                                        isInWatchTitleArea(top, bottom, screenHeight, playerBottomPx)) -> 3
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
        val actionRowPx = if (isLandscape) null else actionRowTop(smallLabelTops, screenHeight, playerBottomPx)
        if (actionRowPx != null && actionRowPx < engagementBarTopPx) engagementBarTopPx = actionRowPx
        val upperMetaCutoffPx = minOf(engagementBarTopPx, commentsCardTopPx)
        val filteredTitles = if (!isLandscape && upperMetaCutoffPx < Int.MAX_VALUE) {
            val tolerancePx = (screenHeight * 0.02f).toInt()
            titleCandidates.filter {
                it.topPx <= upperMetaCutoffPx + tolerancePx && (actionRowPx == null || it.topPx < actionRowPx)
            }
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
        // A shopping/products sheet covers the watch title and action bar with tagged item text.
        val productsPanelOpen = isWatchScreen &&
            !isLandscape &&
            upperMetaCutoffPx == Int.MAX_VALUE &&
            texts.any { raw ->
                val low = raw.trim().lowercase()
                low == "products" || low == "view products" || low.contains("tagged products below")
            }
        // The buttons under the player are readable, but the title above them is not.
        if (isWatchScreen && ytMedia == null && actionRowPx != null &&
            titleCandidates.none { it.topPx in playerBottomPx until actionRowPx }
        ) {
            service.askAppsToPublishCaptions()
        }
        val rawTitle = bestTitle?.text.orEmpty()
        val useMediaTitle = isWatchScreen &&
            ytMedia != null &&
            ytMedia.title.isNotBlank() &&
            StudyContentClassifier.isMeaningfulVideoText(ytMedia.title) &&
            (productsPanelOpen || bestTitle == null || bestTitle.priority <= 1 || rawTitle.isBlank())
        val resolvedTitle = if (useMediaTitle) ytMedia!!.title else rawTitle
        val resolvedChannel = if (bestChannel.isBlank() && isWatchScreen) ytMedia?.channel.orEmpty() else bestChannel
        val resolvedCaption = if (productsPanelOpen && useMediaTitle) "" else activeHeaderLines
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
            caption = resolvedCaption,
            hasHighConfidenceTitle = resolvedHighConf,
            isUiPlaying = isUiPlaying || (isWatchScreen && ytMedia?.isPlaying == true),
            isSearchOrTyping = isSearchOrTyping,
            pageLoaded = engagementBarTopPx < Int.MAX_VALUE
        )
    }
}

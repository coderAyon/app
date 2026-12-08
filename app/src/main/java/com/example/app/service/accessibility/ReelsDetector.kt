package com.example.app.service.accessibility

import com.example.app.domain.model.SocialApp
import com.example.app.domain.model.SocialAppCatalog

data class ScreenUiContext(
    val viewIds: List<String>,
    val textsAndDescriptions: List<String>,
    val classNames: List<String>,
    val inputOrUrlTexts: List<String> = emptyList()
)

class ReelsDetector(
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val burstWindowMs: Long = DEFAULT_BURST_WINDOW_MS,
    private val burstThreshold: Int = DEFAULT_BURST_THRESHOLD,
    private val burstCooldownMs: Long = DEFAULT_BURST_COOLDOWN_MS
) {
    private val stateLock = Any()

    @Volatile
    private var lastCountedElapsedMs: Long = 0L

    @Volatile
    private var lastConfirmedShortFormElapsedMs: Long = 0L

    @Volatile
    private var lastConfirmedPackage: String = ""

    @Volatile
    private var lastBurstTriggeredElapsedMs: Long = 0L

    @Volatile
    private var lastScrollPackage: String = ""

    @Volatile
    private var lastScrollFromIndex: Int = -1

    @Volatile
    private var lastScrollToIndex: Int = -1

    private val recentScrollTimestamps = ArrayDeque<Long>()

    fun updateConfirmedContext(
        packageName: String,
        uiContext: ScreenUiContext,
        nowElapsedMs: Long
    ): Boolean {
        if (!SocialAppCatalog.isShortFormCapablePackage(packageName)) return false
        val socialApp = SocialAppCatalog.findByPackage(packageName)
        val confirmed = if (socialApp != null) {
            isShortFormFeed(socialApp, uiContext)
        } else {
            detectGenericShortVideoFeed(uiContext)
        }
        if (confirmed) {
            synchronized(stateLock) {
                lastConfirmedPackage = SocialAppCatalog.canonicalPackageFor(packageName)
                lastConfirmedShortFormElapsedMs = nowElapsedMs
            }
        } else if (socialApp != null && isExplicitNonReelsScreen(socialApp, uiContext)) {
            val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
            synchronized(stateLock) {
                if (lastConfirmedPackage == canonical) {
                    lastConfirmedPackage = ""
                    lastConfirmedShortFormElapsedMs = 0L
                }
                if (lastScrollPackage == canonical) {
                    lastScrollPackage = ""
                    lastScrollFromIndex = -1
                    lastScrollToIndex = -1
                }
            }
        }
        return confirmed
    }

    private fun isCommentDrawerOpen(uiContext: ScreenUiContext?): Boolean {
        if (uiContext == null) return false
        val ids = uiContext.viewIds.map { it.lowercase(java.util.Locale.ROOT) }
        if (ids.any {
                it.contains("comments_list") ||
                    it.contains("comment_drawer") ||
                    it.contains("comment_list")
            }
        ) {
            return true
        }
        val texts = uiContext.textsAndDescriptions.map { it.lowercase(java.util.Locale.ROOT) }
        return texts.any {
            it.contains("add a comment") ||
                it.contains("write a comment") ||
                it.contains("top comments") ||
                it.contains("newest first") ||
                it.contains("replying to")
        }
    }

    private fun isExplicitNonReelsScreen(socialApp: SocialApp, uiContext: ScreenUiContext): Boolean {
        val ids = uiContext.viewIds.map { it.lowercase(java.util.Locale.ROOT) }
        val texts = uiContext.textsAndDescriptions.map { it.lowercase(java.util.Locale.ROOT) }
        return when (socialApp) {
            SocialApp.YOUTUBE -> ids.any {
                it.contains("watch_player") ||
                    it.contains("watch_panel") ||
                    it.contains("watch_list") ||
                    it.contains("search_edit_text")
            } || texts.any {
                it == "up next" ||
                    it.contains("watch later") ||
                    it.contains("save to playlist") ||
                    it.contains("search youtube")
            }
            SocialApp.FACEBOOK -> texts.any {
                it.contains("what's on your mind") ||
                    it.contains("create post") ||
                    it == "marketplace" ||
                    it == "friend requests" ||
                    it.contains("write a comment")
            }
            SocialApp.INSTAGRAM -> ids.any {
                it.contains("reel_tray") ||
                    it.contains("stories_tray") ||
                    it.contains("direct_inbox")
            } || texts.any {
                it == "your story" || it.contains("send message")
            }
            SocialApp.TIKTOK -> texts.any {
                it == "edit profile" ||
                    it == "settings and privacy" ||
                    it == "direct messages"
            }
            else -> false
        }
    }

    fun isRecentlyInShortFormContext(packageName: String, nowElapsedMs: Long): Boolean {
        if (!SocialAppCatalog.isShortFormCapablePackage(packageName)) return false
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        return synchronized(stateLock) {
            lastConfirmedPackage == canonical &&
                (nowElapsedMs - lastConfirmedShortFormElapsedMs) <= CONTEXT_STICKINESS_MS
        }
    }

    fun clearContextIfPackageChanged(newPackage: String) {
        if (newPackage.isBlank()) return
        val canonicalNew = SocialAppCatalog.canonicalPackageFor(newPackage)
        synchronized(stateLock) {
            if (lastConfirmedPackage.isNotBlank() && lastConfirmedPackage != canonicalNew) {
                lastConfirmedPackage = ""
                lastConfirmedShortFormElapsedMs = 0L
            }
            if (lastScrollPackage.isNotBlank() && lastScrollPackage != canonicalNew) {
                lastScrollPackage = ""
                lastScrollFromIndex = -1
                lastScrollToIndex = -1
            }
        }
    }

    fun shouldCountReelScroll(
        packageName: String,
        uiContext: ScreenUiContext?,
        eventClassName: String?,
        fromIndex: Int,
        toIndex: Int,
        scrollX: Int,
        scrollY: Int,
        nowElapsedMs: Long,
        scrollDeltaX: Int = 0,
        scrollDeltaY: Int = 0
    ): Boolean {
        if (!SocialAppCatalog.isShortFormCapablePackage(packageName)) return false

        val confirmedNow = if (uiContext != null) {
            updateConfirmedContext(packageName, uiContext, nowElapsedMs)
        } else {
            false
        }
        if (isCommentDrawerOpen(uiContext)) {
            return false
        }

        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        return synchronized(stateLock) {
            val contextActive = confirmedNow ||
                (lastConfirmedPackage == canonical && (nowElapsedMs - lastConfirmedShortFormElapsedMs) <= CONTEXT_STICKINESS_MS)

            val verticalDisp = if (scrollY != 0) scrollY else scrollDeltaY
            val horizontalDisp = if (scrollX != 0) scrollX else scrollDeltaX
            val isStrictlyHorizontal = horizontalDisp != 0 &&
                kotlin.math.abs(horizontalDisp) > kotlin.math.abs(verticalDisp)
            if (isStrictlyHorizontal) {
                return@synchronized false
            }

            val indexChangedAcrossEvents = canonical == lastScrollPackage && (
                (fromIndex >= 0 && lastScrollFromIndex >= 0 && fromIndex != lastScrollFromIndex) ||
                    (toIndex >= 0 && lastScrollToIndex >= 0 && toIndex != lastScrollToIndex)
                )

            val isValidPager = isVerticalReelPagerEvent(
                eventClassName = eventClassName,
                fromIndex = fromIndex,
                toIndex = toIndex,
                scrollX = scrollX,
                scrollY = scrollY,
                scrollDeltaX = scrollDeltaX,
                scrollDeltaY = scrollDeltaY,
                indexChangedAcrossEvents = indexChangedAcrossEvents,
                allowGenericContainer = contextActive
            )

            if (fromIndex >= 0 || toIndex >= 0) {
                lastScrollPackage = canonical
                lastScrollFromIndex = fromIndex
                lastScrollToIndex = toIndex
            }

            if (!isValidPager || !contextActive) return@synchronized false

            if (lastCountedElapsedMs > 0L && (nowElapsedMs - lastCountedElapsedMs) < debounceMs) {
                return@synchronized false
            }

            lastCountedElapsedMs = nowElapsedMs
            recentScrollTimestamps.addLast(nowElapsedMs)
            pruneScrollWindowLocked(nowElapsedMs)
            true
        }
    }

    fun checkAndTriggerDoomscrollBurst(nowElapsedMs: Long): Boolean {
        return synchronized(stateLock) {
            pruneScrollWindowLocked(nowElapsedMs)
            if (recentScrollTimestamps.size < burstThreshold) return@synchronized false
            if (lastBurstTriggeredElapsedMs > 0L &&
                (nowElapsedMs - lastBurstTriggeredElapsedMs) < burstCooldownMs
            ) {
                return@synchronized false
            }
            lastBurstTriggeredElapsedMs = nowElapsedMs
            recentScrollTimestamps.clear()
            true
        }
    }

    fun recentScrollCountInWindow(): Int = synchronized(stateLock) { recentScrollTimestamps.size }

    private fun pruneScrollWindowLocked(nowElapsedMs: Long) {
        while (recentScrollTimestamps.isNotEmpty() &&
            (nowElapsedMs - recentScrollTimestamps.first()) > burstWindowMs
        ) {
            recentScrollTimestamps.removeFirst()
        }
    }

    fun resetForTest() {
        synchronized(stateLock) {
            lastCountedElapsedMs = 0L
            lastConfirmedShortFormElapsedMs = 0L
            lastConfirmedPackage = ""
            lastBurstTriggeredElapsedMs = 0L
            lastScrollPackage = ""
            lastScrollFromIndex = -1
            lastScrollToIndex = -1
            recentScrollTimestamps.clear()
        }
    }

    fun isShortFormFeed(socialApp: SocialApp, uiContext: ScreenUiContext): Boolean {
        val ids = uiContext.viewIds.map { it.lowercase(java.util.Locale.ROOT) }
        val texts = uiContext.textsAndDescriptions.map { it.lowercase(java.util.Locale.ROOT) }
        val classes = uiContext.classNames.map { it.lowercase(java.util.Locale.ROOT) }

        val hasVerticalContainer = classes.any {
            it.contains("viewpager") ||
                it.contains("recyclerview") ||
                it.contains("verticalviewpager") ||
                it.contains("pager") ||
                it.contains("litho")
        }
        val hasVideoSurface = classes.any {
            it.contains("surfaceview") ||
                it.contains("textureview") ||
                it.contains("playerview") ||
                it.contains("videoview")
        }

        return when (socialApp) {
            SocialApp.TIKTOK -> {
                val excluded = texts.any {
                    it == "edit profile" || it == "settings and privacy" || it == "direct messages"
                }
                if (excluded) return false
                val idMatch = ids.any {
                    it.contains("viewpager") || it.contains("video") || it.contains("feed") ||
                        it.contains("digg") || it.contains("comment") || it.contains("share")
                }
                val textMatch = texts.any {
                    it.contains("for you") || it.contains("following") || it.contains("like") ||
                        it.contains("comment") || it.contains("share") || it.contains("sound") ||
                        it.contains("original sound")
                }
                hasVerticalContainer && (idMatch || textMatch)
            }

            SocialApp.INSTAGRAM -> {
                val clipsIdsPresent = ids.any {
                    it.contains("clips_video_container") ||
                        it.contains("clips_viewer") ||
                        it.contains("clips_ufi") ||
                        it.contains("clips_") ||
                        it.contains("reel_viewer")
                }
                val isStoriesTray = !clipsIdsPresent && ids.any {
                    it.contains("reel_tray") || it.contains("stories_tray") || it.contains("story_viewer")
                }
                if (isStoriesTray) return false
                val textSignals = listOf("reels", "remix", "original audio", "audio", "like", "comment", "share", "mute", "unmute")
                val textHits = texts.count { text -> textSignals.any { signal -> text.contains(signal) } }
                clipsIdsPresent || (hasVerticalContainer && textHits >= 2 && texts.any {
                    it.contains("reel") || it.contains("audio") || it.contains("remix") || it.contains("mute")
                })
            }

            SocialApp.YOUTUBE -> {
                val idMatch = ids.any {
                    it.contains("reel_watch_player") ||
                        it.contains("reel_recycler") ||
                        it.contains("reel_player") ||
                        it.contains("shorts_player") ||
                        it.contains("reel_time_bar") ||
                        it.contains("reel_multi_format") ||
                        it.contains("shorts_container") ||
                        it.contains("shorts_video") ||
                        it.contains("reel_progress") ||
                        it.contains("reel_watch_fragment")
                }
                val isRegularWatchPage = !idMatch && (
                    ids.any {
                        it.contains("watch_player") ||
                            it.contains("watch_panel") ||
                            it.contains("watch_list")
                    } ||
                        texts.any {
                            it == "up next" ||
                                it.contains("watch later") ||
                                it.contains("save to playlist")
                        }
                    )
                if (isRegularWatchPage) return false
                val hasShortsAction = texts.any {
                    it.contains("remix") ||
                        it.contains("shorts_player") ||
                        it.contains("subscribe") ||
                        it.contains("dislike") ||
                        it == "shorts"
                }
                val hasEngagement = texts.any { it.contains("remix") || it.contains("dislike") } ||
                    (texts.any { it.contains("like") } && texts.any {
                        it.contains("comment") || it.contains("share") || it.contains("subscribe")
                    })
                idMatch || ((hasVerticalContainer || hasVideoSurface) && hasShortsAction && hasEngagement)
            }

            SocialApp.FACEBOOK -> {
                val idMatch = ids.any {
                    it.contains("fb_reels") ||
                        it.contains("reels_") ||
                        it.contains("short_form_video") ||
                        it.contains("reels_viewer")
                }
                val isMainFeedComposer = !idMatch && texts.any {
                    it.contains("what's on your mind") ||
                        it.contains("create post") ||
                        it.contains("write a comment") ||
                        it.contains("people you may know")
                }
                if (isMainFeedComposer) return false
                val hasReelsSignal = texts.any {
                    it == "reels" ||
                        it.contains("create reel") ||
                        it.contains("original audio") ||
                        it.contains("reels") ||
                        it == "follow" ||
                        it == "following" ||
                        it.contains("audio") ||
                        it.contains("tap to pause") ||
                        it.contains("save reel")
                }
                val hasEngagement = texts.any { it.contains("like") || it.contains("react") } &&
                    texts.any { it.contains("comment") || it.contains("share") || it.contains("send") }
                idMatch || ((hasVerticalContainer || hasVideoSurface) && hasReelsSignal && hasEngagement)
            }

            SocialApp.SNAPCHAT -> {
                val idMatch = ids.any { it.contains("spotlight") }
                val hasSpotlightSignal = texts.any {
                    it.contains("spotlight") || it.contains("remix") || it.contains("original sound")
                }
                val hasEngagement = texts.any { it.contains("subscribe") || it.contains("share") || it.contains("like") }
                idMatch || (hasVerticalContainer && hasSpotlightSignal && hasEngagement)
            }

            SocialApp.LIKEE,
            SocialApp.SNACKVIDEO,
            SocialApp.MOJ -> {
                detectGenericShortVideoFeed(uiContext)
            }

            SocialApp.X_TWITTER,
            SocialApp.REDDIT,
            SocialApp.PINTEREST -> {
                val idMatch = ids.any {
                    it.contains("immersive_video") ||
                        it.contains("video_pager") ||
                        it.contains("watch_pager") ||
                        it.contains("idea_pin_video")
                }
                val hasVideoLabel = texts.any {
                    it == "watch" || it == "reels" || it == "shorts" || it.contains("watch more")
                }
                val hasActionRail = texts.any { it.contains("like") || it.contains("upvote") } &&
                    texts.any { it.contains("comment") || it.contains("share") || it.contains("repost") }
                idMatch || (hasVerticalContainer && hasVideoLabel && hasActionRail)
            }

            SocialApp.THREADS,
            SocialApp.MESSENGER,
            SocialApp.TELEGRAM,
            SocialApp.DISCORD,
            SocialApp.TWITCH -> false
        }
    }

    fun detectGenericShortVideoFeed(uiContext: ScreenUiContext): Boolean {
        val ids = uiContext.viewIds.map { it.lowercase() }
        val texts = uiContext.textsAndDescriptions.map { it.lowercase() }
        val classes = uiContext.classNames.map { it.lowercase() }

        val hasVerticalContainer = classes.any {
            it.contains("viewpager") ||
                it.contains("recyclerview") ||
                it.contains("verticalviewpager") ||
                it.contains("pager") ||
                it.contains("litho")
        }
        val hasVideoSurface = classes.any {
            it.contains("surfaceview") || it.contains("textureview") || it.contains("playerview")
        } || ids.any {
            it.contains("player") || it.contains("video") || it.contains("reel") ||
                it.contains("short") || it.contains("feed_pager")
        }
        val hasEngagement = texts.any {
            it.contains("like") || it.contains("love") || it.contains("follow")
        } && texts.any {
            it.contains("comment") || it.contains("share") || it.contains("sound") || it.contains("audio")
        }
        return (hasVerticalContainer && hasVideoSurface && hasEngagement) ||
            (hasVerticalContainer && ids.any { it.contains("reel") || it.contains("short_video") || it.contains("feed_pager") })
    }

    private fun isVerticalReelPagerEvent(
        eventClassName: String?,
        fromIndex: Int,
        toIndex: Int,
        scrollX: Int,
        scrollY: Int,
        scrollDeltaX: Int = 0,
        scrollDeltaY: Int = 0,
        indexChangedAcrossEvents: Boolean = false,
        allowGenericContainer: Boolean = false
    ): Boolean {
        val cls = eventClassName?.lowercase().orEmpty()
        val isPagerOrList = cls.contains("viewpager") ||
            cls.contains("recyclerview") ||
            cls.contains("vertical") ||
            cls.contains("pager") ||
            cls.contains("reel") ||
            cls.contains("short") ||
            cls.contains("litho") ||
            cls.contains("componenthost") ||
            cls.contains("scroll") ||
            cls.isEmpty() ||
            allowGenericContainer

        if (!isPagerOrList) return false

        // Ignore strictly horizontal carousel swipes even when ViewPager / adapter indices change
        val verticalDisplacement = if (scrollY != 0) scrollY else scrollDeltaY
        val horizontalDisplacement = if (scrollX != 0) scrollX else scrollDeltaX
        if (horizontalDisplacement != 0 && kotlin.math.abs(horizontalDisplacement) >= kotlin.math.abs(verticalDisplacement)) {
            return false
        }

        return (fromIndex >= 0 && toIndex >= 0 && fromIndex != toIndex) ||
            indexChangedAcrossEvents ||
            kotlin.math.abs(scrollY) >= 10 ||
            kotlin.math.abs(scrollDeltaY) >= 10 ||
            cls.contains("viewpager") ||
            cls.contains("verticalviewpager")
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 1_500L
        const val CONTEXT_STICKINESS_MS = 45_000L
        const val DEFAULT_BURST_WINDOW_MS = 10 * 60_000L
        const val DEFAULT_BURST_THRESHOLD = 20
        const val DEFAULT_BURST_COOLDOWN_MS = 15 * 60_000L
    }
}

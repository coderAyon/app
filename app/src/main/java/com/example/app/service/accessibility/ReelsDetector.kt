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
    private var lastObservedScrollY: Int? = null

    @Volatile
    private var lastContentPackage: String = ""

    private var lastContentTokens: Set<String> = emptySet()

    @Volatile
    private var lastContentChangeElapsedMs: Long = 0L

    private var lastCountedReelPackage = ""
    private var lastCountedReelIndex = -1
    private var lastCountedScrollY = 0
    private var lastCountWasContentOnly = false
    private var pendingScrollContentUntil = 0L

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
            val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
            val tokens = extractContentSignatureTokens(uiContext)
            synchronized(stateLock) {
                lastConfirmedPackage = canonical
                lastConfirmedShortFormElapsedMs = nowElapsedMs
                if (lastContentPackage != canonical) {
                    lastContentPackage = canonical
                    lastContentTokens = tokens
                    lastContentChangeElapsedMs = nowElapsedMs
                } else if (lastContentTokens.isEmpty() && tokens.isNotEmpty()) {
                    lastContentTokens = tokens
                    lastContentChangeElapsedMs = nowElapsedMs
                }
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
                    lastObservedScrollY = null
                }
                if (lastContentPackage == canonical) {
                    lastContentPackage = ""
                    lastContentTokens = emptySet()
                    lastContentChangeElapsedMs = 0L
                }
                if (lastCountedReelPackage == canonical) resetReelIdentity()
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
        val hasYtCommentTabs = texts.any { it == "comments" || it.startsWith("comments ") } &&
            texts.any { it == "top" || it == "newest" || it == "timed" }
        return hasYtCommentTabs || texts.any {
            it.contains("add a comment") ||
                it.contains("write a comment") ||
                it.contains("top comments") ||
                it.contains("newest first") ||
                it.contains("replying to")
        }
    }

    private fun isYouTubeHomeOrWatchChrome(ids: List<String>, texts: List<String>, hasExplicitShortsIds: Boolean): Boolean {
        if (hasExplicitShortsIds) return false
        return ids.any {
            it.contains("watch_player") ||
                it.contains("watch_panel") ||
                it.contains("watch_list") ||
                it.contains("search_edit_text") ||
                it.contains("filter_bar") ||
                it.contains("filter_chip") ||
                it.contains("chip_cloud") ||
                it.contains("home_tab") ||
                it.contains("results")
        } || texts.any {
            it == "up next" ||
                it.contains("watch later") ||
                it.contains("save to playlist") ||
                it.contains("search youtube") ||
                it == "play video" ||
                it == "action menu" ||
                it.startsWith("go to channel")
        }
    }

    private fun isFacebookNewsFeedChrome(ids: List<String>, texts: List<String>, hasExplicitReelsIds: Boolean): Boolean {
        if (hasExplicitReelsIds) return false
        val hasFeedIds = ids.any {
            it.contains("feed_story") ||
                it.contains("news_feed") ||
                it.contains("story_tray") ||
                it.contains("feed_unit") ||
                it.contains("composer")
        }
        val hasFeedTexts = texts.any {
            it == "news feed" ||
                it.contains("what's on your mind") ||
                it.contains("write something here") ||
                it.contains("create post") ||
                it.contains("create story") ||
                it.contains("add to story") ||
                it == "your story" ||
                it == "marketplace" ||
                it == "friend requests" ||
                it.contains("write a comment") ||
                it.contains("comment as ") ||
                it.contains("people you may know") ||
                it == "suggested for you" ||
                it == "sponsored" ||
                it == "see more" ||
                it.contains("reels and short videos") ||
                it.contains("shared a post") ||
                it.contains("shared a photo") ||
                it.contains("shared a video") ||
                it.contains("updated his profile") ||
                it.contains("updated her profile") ||
                it.contains("may be an image") ||
                it.contains("no photo description available")
        }
        val hasMultipleFeedCards = texts.count { it == "like" } > 1 ||
            texts.count { it == "comment" || it == "comments" } > 1
        val hasFriendsOrMarketplaceNav = texts.any { it == "friends" || it == "marketplace" } &&
            texts.any { it == "home" || it == "notifications" || it == "menu" || it == "marketplace" }
        val hasStrongReelsPlayerPhrases = texts.any {
            it.contains("create reel") ||
                it.contains("original audio") ||
                it.contains("tap to pause") ||
                it.contains("save reel") ||
                it.contains("remix")
        }
        val hasEngagementWithoutReelsMarkers = texts.any { it.contains("like") || it.contains("react") } &&
            texts.any { it.contains("comment") || it.contains("share") || it.contains("send") } &&
            !hasStrongReelsPlayerPhrases &&
            texts.none { it == "reels" }
        return hasFeedIds ||
            hasFeedTexts ||
            hasMultipleFeedCards ||
            hasEngagementWithoutReelsMarkers ||
            (hasFriendsOrMarketplaceNav && !hasStrongReelsPlayerPhrases)
    }

    private fun isInstagramFeedChrome(ids: List<String>, texts: List<String>, clipsIdsPresent: Boolean): Boolean {
        if (clipsIdsPresent) return false
        val hasFeedIds = ids.any {
            it.contains("reel_tray") ||
                it.contains("stories_tray") ||
                it.contains("story_viewer") ||
                it.contains("direct_inbox") ||
                it.contains("row_feed_") ||
                it.contains("feed_tab") ||
                it.contains("carousel_media")
        }
        val hasFeedTexts = texts.any {
            it == "your story" ||
                it.contains("send message") ||
                it.contains("suggested for you") ||
                it.contains("because you watched") ||
                it == "sponsored" ||
                it.startsWith("liked by") ||
                it.startsWith("view all ") ||
                it.contains("add a comment") ||
                it.startsWith("photo by ") ||
                it.contains("may be an image") ||
                (it == "search and explore" && ids.none { id -> id.contains("clips_") || id.contains("reel_viewer") })
        }
        val hasHomeFeedNav = texts.any { it == "home" } &&
            texts.any { it == "profile" || it == "your profile" || it == "search" || it == "search and explore" || it == "create" }
        val hasStrongReelsAudioOverlay = texts.any {
            it.contains("original audio") || it.contains("remix")
        }
        val hasMultiplePosts = texts.count { it == "like" } > 1 || texts.count { it == "comment" } > 1
        val hasFeedPostActionsOnly = texts.any { it.contains("like") } &&
            texts.any { it.contains("comment") || it.contains("share") } &&
            !hasStrongReelsAudioOverlay &&
            texts.none { it == "reels" }
        return hasFeedIds ||
            hasFeedTexts ||
            hasMultiplePosts ||
            hasFeedPostActionsOnly ||
            (hasHomeFeedNav && !hasStrongReelsAudioOverlay)
    }

    private fun isExplicitNonReelsScreen(socialApp: SocialApp, uiContext: ScreenUiContext): Boolean {
        val ids = uiContext.viewIds.map { it.lowercase(java.util.Locale.ROOT) }
        val texts = uiContext.textsAndDescriptions.map { it.lowercase(java.util.Locale.ROOT) }
        return when (socialApp) {
            SocialApp.YOUTUBE -> {
                val hasExplicitShortsIds = ids.any {
                    it.contains("reel_watch_player") ||
                        it.contains("reel_recycler") ||
                        it.contains("shorts_player")
                }
                val hasShortsRail = !hasExplicitShortsIds &&
                    texts.any { it.contains("like") } &&
                    texts.any { it.contains("dislike") || it.contains("comment") }
                isYouTubeHomeOrWatchChrome(ids, texts, hasExplicitShortsIds) ||
                    (!hasExplicitShortsIds && !hasShortsRail &&
                        texts.any { it == "home" } && texts.any { it == "subscriptions" })
            }
            SocialApp.FACEBOOK -> {
                val hasExplicitReelsIds = ids.any {
                    it.contains("fb_reels") || it.contains("reels_viewer") || it.contains("short_form_video")
                }
                isFacebookNewsFeedChrome(ids, texts, hasExplicitReelsIds)
            }
            SocialApp.INSTAGRAM -> {
                val clipsIdsPresent = ids.any {
                    it.contains("clips_") || it.contains("reel_viewer")
                }
                isInstagramFeedChrome(ids, texts, clipsIdsPresent)
            }
            SocialApp.TIKTOK -> texts.any {
                it == "edit profile" ||
                    it == "settings and privacy" ||
                    it == "direct messages" ||
                    it == "followers" ||
                    it.contains("follow back")
            }
            else -> false
        }
    }

    fun isRecentlyInShortFormContext(
        packageName: String,
        nowElapsedMs: Long
    ): Boolean {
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
                lastObservedScrollY = null
            }
            if (lastContentPackage.isNotBlank() && lastContentPackage != canonicalNew) {
                lastContentPackage = ""
                lastContentTokens = emptySet()
                lastContentChangeElapsedMs = 0L
            }
            if (lastCountedReelPackage != canonicalNew) resetReelIdentity()
        }
    }

    fun checkContentAdvanceAndShouldCount(
        packageName: String,
        uiContext: ScreenUiContext,
        nowElapsedMs: Long
    ): Boolean {
        if (!SocialAppCatalog.isShortFormCapablePackage(packageName)) return false
        val confirmedNow = updateConfirmedContext(
            packageName = packageName,
            uiContext = uiContext,
            nowElapsedMs = nowElapsedMs
        )
        if (isCommentDrawerOpen(uiContext)) return false

        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        val tokens = extractContentSignatureTokens(uiContext)
        if (tokens.isEmpty()) return false

        return synchronized(stateLock) {
            val contextActive = confirmedNow ||
                (lastConfirmedPackage == canonical &&
                    (nowElapsedMs - lastConfirmedShortFormElapsedMs) <= CONTEXT_STICKINESS_MS)
            if (!contextActive) return@synchronized false

            if (lastContentPackage != canonical || lastContentTokens.isEmpty()) {
                lastContentPackage = canonical
                lastContentTokens = tokens
                lastContentChangeElapsedMs = nowElapsedMs
                return@synchronized false
            }

            val removedCount = (lastContentTokens - tokens).size
            val addedCount = (tokens - lastContentTokens).size
            if (removedCount == 0 && addedCount == 0) {
                return@synchronized false
            }

            // Require actual item replacement (old text disappeared + new text appeared),
            // ignoring additive overlays such as "Tap to unmute".
            if (removedCount == 0 || addedCount == 0) {
                lastContentTokens = tokens
                return@synchronized false
            }

            if (lastCountedReelPackage == canonical && nowElapsedMs <= pendingScrollContentUntil) {
                // One pager move can deliver its new caption after the timer's normal debounce.
                pendingScrollContentUntil = 0L
                lastContentTokens = tokens
                lastContentChangeElapsedMs = nowElapsedMs
                return@synchronized false
            }

            val dwellOk = (nowElapsedMs - lastContentChangeElapsedMs) >= MIN_CONTENT_ADVANCE_DWELL_MS
            val debounceOk = lastCountedElapsedMs == 0L || (nowElapsedMs - lastCountedElapsedMs) >= debounceMs
            if (!dwellOk || !debounceOk) {
                lastContentTokens = tokens
                lastContentChangeElapsedMs = nowElapsedMs
                return@synchronized false
            }

            lastContentTokens = tokens
            lastContentChangeElapsedMs = nowElapsedMs
            lastCountedElapsedMs = nowElapsedMs
            lastCountedReelPackage = canonical
            lastCountedReelIndex = -1
            lastCountWasContentOnly = true
            pendingScrollContentUntil = 0L
            recentScrollTimestamps.addLast(nowElapsedMs)
            pruneScrollWindowLocked(nowElapsedMs)
            true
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
        scrollDeltaY: Int = 0,
        requireVerticalMovement: Boolean = false
    ): Boolean {
        if (!SocialAppCatalog.isShortFormCapablePackage(packageName)) return false

        val confirmedNow = if (uiContext != null) {
            updateConfirmedContext(
                packageName = packageName,
                uiContext = uiContext,
                nowElapsedMs = nowElapsedMs
            )
        } else {
            false
        }
        if (isCommentDrawerOpen(uiContext)) {
            return false
        }

        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        val tokens = if (uiContext != null) extractContentSignatureTokens(uiContext) else emptySet()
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
            val knownScrollY = lastObservedScrollY.takeIf { lastScrollPackage == canonical }
            val changedScrollY = knownScrollY != null && scrollY >= 0 &&
                kotlin.math.abs(scrollY.toLong() - knownScrollY) >= MIN_PERSONAL_SCROLL_PX
            val settledPageChanged = canonical == lastScrollPackage && fromIndex >= 0 && fromIndex == toIndex &&
                lastScrollFromIndex >= 0 && lastScrollFromIndex == lastScrollToIndex && fromIndex != lastScrollToIndex
            val hasPersonalMovement = kotlin.math.abs(scrollDeltaY.toLong()) >= MIN_PERSONAL_SCROLL_PX ||
                changedScrollY || settledPageChanged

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

            if (!isValidPager || !contextActive) return@synchronized false
            if (fromIndex >= 0 || toIndex >= 0 || requireVerticalMovement && scrollY >= 0) {
                lastScrollPackage = canonical
                lastScrollFromIndex = fromIndex
                lastScrollToIndex = toIndex
                lastObservedScrollY = scrollY.takeIf { it >= 0 }
            }
            if (requireVerticalMovement && !hasPersonalMovement) return@synchronized false

            val replacedContent = tokens.isNotEmpty() && lastContentPackage == canonical &&
                (lastContentTokens - tokens).isNotEmpty() && (tokens - lastContentTokens).isNotEmpty()
            if (lastCountedReelPackage == canonical) {
                if (!replacedContent && lastCountWasContentOnly && nowElapsedMs - lastCountedElapsedMs <= EVENT_PAIR_WINDOW_MS) {
                    lastCountedReelIndex = toIndex
                    lastCountedScrollY = scrollY
                    lastCountWasContentOnly = false
                    return@synchronized false
                }
                val repeatedIndex = toIndex >= 0 && toIndex == lastCountedReelIndex
                val repeatedOffset = toIndex < 0 && scrollDeltaY == 0 && scrollY == lastCountedScrollY
                if ((repeatedIndex || repeatedOffset) && (!replacedContent || nowElapsedMs <= pendingScrollContentUntil)) {
                    if (replacedContent) {
                        lastContentTokens = tokens
                        lastContentChangeElapsedMs = nowElapsedMs
                        pendingScrollContentUntil = 0L
                    }
                    return@synchronized false
                }
            }
            if (lastCountedElapsedMs > 0L && (nowElapsedMs - lastCountedElapsedMs) < debounceMs) {
                return@synchronized false
            }

            lastCountedElapsedMs = nowElapsedMs
            lastCountedReelPackage = canonical
            lastCountedReelIndex = toIndex
            lastCountedScrollY = scrollY
            lastCountWasContentOnly = false
            pendingScrollContentUntil = if (replacedContent) 0L else nowElapsedMs + EVENT_PAIR_WINDOW_MS
            if (tokens.isNotEmpty()) {
                lastContentPackage = canonical
                lastContentTokens = tokens
                lastContentChangeElapsedMs = nowElapsedMs
            }
            recentScrollTimestamps.addLast(nowElapsedMs)
            pruneScrollWindowLocked(nowElapsedMs)
            true
        }
    }

    fun checkAndTriggerDoomscrollBurst(nowElapsedMs: Long, threshold: Int = burstThreshold): Boolean {
        return synchronized(stateLock) {
            pruneScrollWindowLocked(nowElapsedMs)
            if (recentScrollTimestamps.size < threshold) return@synchronized false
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
            lastObservedScrollY = null
            lastContentPackage = ""
            lastContentTokens = emptySet()
            lastContentChangeElapsedMs = 0L
            resetReelIdentity()
            recentScrollTimestamps.clear()
        }
    }

    private fun resetReelIdentity() {
        lastCountedReelPackage = ""
        lastCountedReelIndex = -1
        lastCountedScrollY = 0
        lastCountWasContentOnly = false
        pendingScrollContentUntil = 0L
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
                    it == "edit profile" ||
                        it == "settings and privacy" ||
                        it == "direct messages" ||
                        it == "followers" ||
                        it.contains("follow back")
                }
                if (excluded) return false
                val idMatch = ids.any {
                    it.contains("viewpager") || it.contains("video") || it.contains("feed") ||
                        it.contains("digg") || it.contains("comment") || it.contains("share")
                }
                val textMatch = texts.any {
                    it.contains("for you") || it.contains("original sound") ||
                        (it.contains("comment") && texts.any { t -> t.contains("like") || t.contains("share") })
                }
                (hasVerticalContainer || hasVideoSurface) && idMatch && textMatch
            }

            SocialApp.INSTAGRAM -> {
                val clipsIdsPresent = ids.any {
                    it.contains("clips_video_container") ||
                        it.contains("clips_viewer") ||
                        it.contains("clips_ufi") ||
                        it.contains("clips_") ||
                        it.contains("reel_viewer")
                }
                if (isInstagramFeedChrome(ids, texts, clipsIdsPresent)) return false
                // Only match Instagram Reels when Clips IDs exist OR video player + real audio/Reels overlay exist
                // without Home Feed navigation chrome. Plain bottom-bar "Reels" text alone must NOT match a post.
                val hasStrongAudioOrReelsPlayer = texts.any {
                    it.contains("original audio") || it.contains("remix")
                } || (hasVideoSurface && texts.any {
                    it == "reels" || it.contains("original audio") || it.contains("use audio") || it.contains("unmute")
                })
                val hasActionCounts = texts.any { it.contains("like") } &&
                    texts.any { it.contains("comment") || it.contains("share") }
                clipsIdsPresent || (hasVerticalContainer && hasStrongAudioOrReelsPlayer && hasActionCounts)
            }

            SocialApp.YOUTUBE -> {
                val hasDedicatedShortsPlayerIds = ids.any {
                    it.contains("reel_watch_player") ||
                        it.contains("reel_recycler") ||
                        it.contains("reel_player") ||
                        it.contains("shorts_player") ||
                        it.contains("reel_time_bar") ||
                        it.contains("reel_multi_format") ||
                        it.contains("shorts_video") ||
                        it.contains("reel_progress") ||
                        it.contains("reel_watch_fragment")
                }
                val idMatch = hasDedicatedShortsPlayerIds || ids.any {
                    it.contains("shorts_container") ||
                        it.contains("shorts_pivot")
                }
                if (isYouTubeHomeOrWatchChrome(ids, texts, hasDedicatedShortsPlayerIds)) return false
                val hasShortsEngagementRail = texts.any { it.contains("like") } &&
                    texts.any { it.contains("dislike") || it.contains("comment") }
                val hasRegularBottomBarWithoutPlayer = !idMatch && !hasShortsEngagementRail &&
                    texts.any { it == "home" } && texts.any { it == "subscriptions" }
                if (hasRegularBottomBarWithoutPlayer) return false
                val hasShortsAction = texts.any {
                    it.contains("remix") ||
                        it.contains("shorts_player") ||
                        it == "shorts" ||
                        it.contains("original sound") ||
                        it.contains("unmute")
                }
                val hasFullPlayerRail = texts.any { it.contains("like") } &&
                    texts.any { it.contains("dislike") } &&
                    texts.any { it.contains("comment") || it.contains("share") || it.contains("subscribe") }
                val hasShortsLabelWithEngagement = hasShortsAction &&
                    texts.any { it.contains("like") } &&
                    texts.any { it.contains("dislike") || it.contains("comment") || it.contains("share") || it.contains("subscribe") }
                idMatch || ((hasVerticalContainer || hasVideoSurface) && (hasFullPlayerRail || hasShortsLabelWithEngagement))
            }

            SocialApp.FACEBOOK -> {
                val idMatch = ids.any {
                    it.contains("fb_reels") ||
                        it.contains("reels_") ||
                        it.contains("short_form_video") ||
                        it.contains("reels_viewer")
                }
                if (!idMatch && isFacebookNewsFeedChrome(ids, texts, hasExplicitReelsIds = false)) return false
                val hasNavBarChrome = (texts.any { it == "friends" } && texts.any { it == "notifications" || it == "marketplace" || it == "menu" }) ||
                    (texts.any { it == "home" } && texts.any { it == "menu" || it == "notifications" })
                val hasStrongReelsPlayerPhrases = texts.any {
                    it.contains("create reel") ||
                        it.contains("original audio") ||
                        it.contains("tap to pause") ||
                        it.contains("save reel") ||
                        it.contains("remix")
                }
                val hasReelsTabSurface = hasVideoSurface && texts.any { it == "reels" }
                if (!idMatch && hasNavBarChrome && !hasStrongReelsPlayerPhrases && !hasReelsTabSurface) return false
                // Do not treat generic "Follow" / "Mute" / "Audio" on News Feed posts as Reels without an explicit Reels signal.
                val hasExplicitReelsSignal = hasStrongReelsPlayerPhrases ||
                    hasReelsTabSurface ||
                    (!hasNavBarChrome && texts.any { it == "reels" })
                val hasEngagement = texts.any { it.contains("like") || it.contains("react") } &&
                    texts.any { it.contains("comment") || it.contains("share") || it.contains("send") }
                idMatch || ((hasVerticalContainer || hasVideoSurface) && hasExplicitReelsSignal && hasEngagement)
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
                idMatch || (hasVerticalContainer && hasVideoSurface && hasVideoLabel && hasActionRail)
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

    private fun extractContentSignatureTokens(uiContext: ScreenUiContext): Set<String> {
        val result = linkedSetOf<String>()
        for (raw in uiContext.textsAndDescriptions) {
            val normalized = raw.trim().lowercase(java.util.Locale.ROOT).replace(WHITESPACE_REGEX, " ")
            if (normalized.length < 3) continue
            if (normalized in IGNORED_CHROME_LABELS) continue
            if (PURE_TIME_OR_NUMBER_REGEX.matches(normalized)) continue
            if (!normalized.any { it.isLetter() }) continue
            result.add(normalized)
            if (result.size >= 24) break
        }
        return result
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
        if (cls.contains("seekbar") ||
            cls.contains("progressbar") ||
            cls.contains("slider") ||
            cls.contains("ratingbar") ||
            cls.contains("edittext") ||
            cls.contains("tablayout")
        ) {
            return false
        }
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
            kotlin.math.abs(scrollY) >= 4 ||
            kotlin.math.abs(scrollDeltaY) >= 4
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 1_500L
        private const val EVENT_PAIR_WINDOW_MS = 5_000L
        private const val MIN_PERSONAL_SCROLL_PX = 24L
        const val MIN_CONTENT_ADVANCE_DWELL_MS = 1_000L
        const val CONTEXT_STICKINESS_MS = 45_000L
        const val DEFAULT_BURST_WINDOW_MS = 10 * 60_000L
        const val DEFAULT_BURST_THRESHOLD = 20
        const val DEFAULT_BURST_COOLDOWN_MS = 15 * 60_000L

        private val WHITESPACE_REGEX = Regex("\\s+")
        private val PURE_TIME_OR_NUMBER_REGEX = Regex("^(?:\\d+:\\d+(?::\\d+)?(?:\\s*/\\s*\\d+:\\d+(?::\\d+)?)?|[\\d,._%\\s]+[kmb]?\\s*(?:likes?|comments?|views?|shares?|reposts?)?)$")
        private val IGNORED_CHROME_LABELS = setOf(
            "like", "dislike", "unlike", "comment", "comments", "share", "remix",
            "subscribe", "subscribed", "follow", "following", "home", "shorts",
            "reels", "subscriptions", "you", "notifications", "menu", "friends",
            "search", "more", "more options", "loading", "buffering", "pause",
            "play", "mute", "unmute", "tap to mute", "tap to unmute", "tap to pause",
            "sponsored"
        )
    }
}

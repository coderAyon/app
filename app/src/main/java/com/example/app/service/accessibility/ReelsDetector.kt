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
    private var lastCountedWasFirstReel = false
    private var lastCountedShortTokens: Set<String> = emptySet()
    private var firstReelPackage = ""
    private var firstReelSeenElapsedMs = 0L
    private var firstReelCountedPackage = ""
    private var pendingScrollContentUntil = 0L
    private var pendingPersonalScrollPackage = ""
    private var pendingPersonalScrollDeltaY = 0L
    private var pendingPersonalScrollElapsedMs = 0L

    /** One finger movement in the player, from its first scroll event until the pages rest again. */
    private class Gesture(
        val packageName: String,
        /** Caption that was on the screen before the finger moved. Empty when the app shows none. */
        val caption: Set<String>,
        val position: WatchedReels.Position
    ) {
        var netY = 0L
        var moved = false
        var lastEventMs = 0L
        /** The same event by its own time stamp. Events can wait in a queue while a large screen is read. */
        var lastMoveMs = 0L
        /** The event at which this movement was counted, or -1. */
        var countedMoveMs = -1L
        /** When the pages last started to move after standing still. */
        var movingSinceMs = 0L
        /** How long they had stood still before that. */
        var stoodStillMs = 0L
        private var highestY = 0L
        private var lowestY = 0L
        private var biggestDrop = 0
        /** The offset jumped to the other side: the next (or previous) page took the place of this one. */
        var turnedForward = false
        var turnedBack = false
        /** Without captions: this page only leads back to where the user already was. */
        var revisit = false
        /** It went forward, but only seemed to lead back to a Reel that was already watched. */
        var takenForRevisit = false
        /** One page went by. Players that set their offset back do so in one big jump the other way. */
        var pagedForward = false
        var pagedBack = false
        /** It went forward again over pages the user had gone back over. */
        var retraced = false
        val droppedAPage get() = biggestDrop >= PAGE_DROP_PX

        fun moveBy(deltaY: Int) {
            if (deltaY == 0) return
            moved = true
            if (!pagedForward && !pagedBack) {
                if (highestY >= MIN_PERSONAL_SCROLL_PX && deltaY <= -PAGE_DROP_PX) pagedForward = true
                if (lowestY <= -MIN_PERSONAL_SCROLL_PX && deltaY >= PAGE_DROP_PX) pagedBack = true
            }
            netY += deltaY
            highestY = maxOf(highestY, netY)
            lowestY = minOf(lowestY, netY)
            biggestDrop = maxOf(biggestDrop, -deltaY)
            if (turnedForward || turnedBack) return
            if (highestY >= MIN_PERSONAL_SCROLL_PX && netY <= -MIN_PERSONAL_SCROLL_PX) turnedForward = true
            if (lowestY <= -MIN_PERSONAL_SCROLL_PX && netY >= MIN_PERSONAL_SCROLL_PX) turnedBack = true
            if (!pagedForward && !pagedBack) {
                pagedForward = turnedForward
                pagedBack = turnedBack
            }
        }
    }

    /** A counted scroll whose page has not come to rest yet, with what to restore if it springs back. */
    private class UnsettledScroll(
        val gesture: Gesture,
        val countedAtMs: Long,
        val previousCountedElapsedMs: Long,
        val previousReelPackage: String,
        val previousReelIndex: Int,
        val previousScrollY: Int,
        val previousContentOnly: Boolean
    ) {
        var reported = false
    }

    enum class Settle { WAIT, COUNT, DONE }

    private var gesture: Gesture? = null
    private var unsettledScroll: UnsettledScroll? = null
    private var overtakenScroll = false

    /** A first event that may hide a page turn. It is judged together with the event after it. */
    private class HeldScroll(
        val packageName: String, val uiContext: ScreenUiContext?, val eventClassName: String?, val toIndex: Int,
        val scrollY: Int, val scrollDeltaY: Int, val requireVerticalMovement: Boolean, val eventTimeMs: Long
    )

    private var heldScroll: HeldScroll? = null
    private var forwardJump: HeldScroll? = null
    private var lastMovedEventMs = 0L
    private var lastCountedMoveMs = 0L

    /** The caption before one that changed ahead of its own scroll events. */
    private var captionBeforeEarlyChange: Set<String> = emptySet()
    private var earlyChangeElapsedMs = 0L
    /** How many pages the user has gone back in a player that shows no captions. */
    private var unnamedPagesBack = 0
    /** The same for a player that does show captions. */
    private var pagesBack = 0
    /**
     * The user went on past every page they had gone back over, though the scroll distance said
     * otherwise: a slow phone reports it late or twice. A caption never seen before settles it.
     */
    private var pageOwed = false

    private val watchedReels = WatchedReels()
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
                if (tokens.isNotEmpty() && firstReelCountedPackage != canonical && firstReelPackage != canonical) {
                    firstReelPackage = canonical
                    firstReelSeenElapsedMs = nowElapsedMs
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
                if (pendingPersonalScrollPackage == canonical) {
                    pendingPersonalScrollPackage = ""
                    pendingPersonalScrollDeltaY = 0L
                    pendingPersonalScrollElapsedMs = 0L
                }
                if (lastContentPackage == canonical) {
                    lastContentPackage = ""
                    lastContentTokens = emptySet()
                    lastContentChangeElapsedMs = 0L
                }
                if (lastCountedReelPackage == canonical) resetReelIdentity(nowElapsedMs)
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
        val hasCommentSheetHeader = texts.any {
            it == "comments" ||
                it.startsWith("comments ") ||
                it == "all comments" ||
                it == "most relevant" ||
                it == "newest"
        }
        // Modern Facebook Reels permanently renders an inline "Add a comment" composer bar
        // (alongside Mention / FbShortsComposerAttachmentComponentSpec_STICKER / Add a GIF)
        // even when no comment drawer is open.
        val hasFbInlineComposerOnly = texts.any {
            it.contains("fbshortscomposer") || it == "add a gif" || it == "mention"
        }
        return hasYtCommentTabs || texts.any {
            it.contains("write a comment") ||
                it.contains("top comments") ||
                it.contains("newest first") ||
                it.contains("most relevant") ||
                it.contains("all comments") ||
                it.contains("replying to") ||
                (!hasFbInlineComposerOnly && hasCommentSheetHeader && it.contains("add a comment"))
        }
    }

    private fun hasStrongYouTubeWatchIds(ids: List<String>): Boolean {
        val hasPlayer = ids.any {
            (it.contains("watch_player") && !it.contains("reel_watch") && !it.contains("shorts_watch")) ||
                it.contains("watch_while_time_bar")
        }
        val hasMetadataPanel = ids.any {
            it.contains("video_metadata") || it.contains("watch_panel") ||
                it.contains("watch_list") || it.contains("watch_next") ||
                it.contains("watch_while_time_bar")
        }
        return hasPlayer && hasMetadataPanel
    }

    private fun isYouTubeHomeOrWatchChrome(
        ids: List<String>,
        texts: List<String>,
        hasExplicitShortsIds: Boolean,
        hasShortsPlayerRail: Boolean = false
    ): Boolean {
        if (hasStrongYouTubeWatchIds(ids)) return true
        if (hasExplicitShortsIds) return false
        val hasStrongNonShortsIds = ids.any {
            (it.contains("watch_player") && !it.contains("reel_watch") && !it.contains("shorts_watch")) ||
                it.contains("video_metadata") ||
                it.contains("watch_panel") ||
                it.contains("watch_list") ||
                it.contains("watch_next") ||
                it.contains("watch_while_time_bar") ||
                it.contains("search_edit_text") ||
                it.contains("filter_bar") ||
                it.contains("filter_chip") ||
                it.contains("chip_cloud") ||
                it.contains("home_tab") ||
                it.contains("results")
        }
        val hasStrongNonShortsTexts = texts.any {
            it == "up next" ||
                it.contains("watch later") ||
                it == "play video" ||
                (it.contains("save to playlist") && !hasShortsPlayerRail)
        }
        val hasWeakNonShortsTexts = !hasShortsPlayerRail && texts.any {
            it.contains("search youtube") ||
                it == "action menu" ||
                it.startsWith("go to channel")
        }
        return hasStrongNonShortsIds || hasStrongNonShortsTexts || hasWeakNonShortsTexts
    }

    private fun isFacebookNewsFeedChrome(
        ids: List<String>,
        texts: List<String>,
        hasExplicitReelsIds: Boolean,
        hasVideoSurface: Boolean = false,
        hasVerticalContainer: Boolean = false
    ): Boolean {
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
                it.contains("comment publicly as ") ||
                it.contains("choose group identity") ||
                it.contains("save post") ||
                it.contains("hide ad") ||
                it.contains("hide post") ||
                it.contains("ad•shared with:") ||
                it.contains("shared with: public") ||
                it.contains("shared link:") ||
                it.contains("view reel by ") ||
                it.contains("more options for ") ||
                it.contains("double-tap to share the post") ||
                it.contains("double-tap and hold to react to the comment") ||
                it.contains("people you may know") ||
                it == "suggested for you" ||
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
        val hasNavBarChrome = hasFriendsOrMarketplaceNav ||
            (texts.any { it == "home" } && texts.any { it == "menu" || it == "notifications" })
        val hasStrongReelsPlayerPhrases = texts.any {
            it.contains("create reel") ||
                it.contains("original audio") ||
                it.contains("tap to pause") ||
                it.contains("save reel") ||
                it.contains("remix") ||
                it.contains("fbshorts")
        }
        val hasReelsTabMarker = texts.any { it == "reels" }
        val hasSoftFeedTexts = !hasStrongReelsPlayerPhrases &&
            !(hasVideoSurface && hasReelsTabMarker) &&
            texts.any { it == "sponsored" || it == "see more" }
        val hasEngagementWithoutReelsMarkers = texts.any { it.contains("like") || it.contains("react") } &&
            texts.any { it.contains("comment") || it.contains("share") || it.contains("send") } &&
            !hasStrongReelsPlayerPhrases &&
            !hasReelsTabMarker &&
            !(hasVideoSurface && hasVerticalContainer && !hasNavBarChrome)
        return hasFeedIds ||
            hasFeedTexts ||
            hasSoftFeedTexts ||
            hasMultipleFeedCards ||
            hasEngagementWithoutReelsMarkers ||
            (hasFriendsOrMarketplaceNav && !hasStrongReelsPlayerPhrases)
    }

    private fun isInstagramFeedChrome(
        ids: List<String>,
        texts: List<String>,
        clipsIdsPresent: Boolean,
        hasVideoSurface: Boolean = false,
        hasVerticalContainer: Boolean = false,
        hasViewPagerContainer: Boolean = false
    ): Boolean {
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
        val hasStrongFeedTexts = texts.any {
            it == "your story" ||
                it.contains("send message") ||
                it.contains("suggested for you") ||
                it.contains("because you watched") ||
                it.startsWith("liked by") ||
                it.startsWith("view all ") ||
                it.startsWith("photo by ") ||
                it.contains("may be an image") ||
                (it == "search and explore" && !hasInstagramClipsIds(ids))
        }
        val hasHomeFeedNav = texts.any { it == "home" } &&
            texts.any { it == "profile" || it == "your profile" || it == "search" || it == "search and explore" || it == "create" }
        val hasStrongReelsAudioOverlay = texts.any {
            it.contains("original audio") || it.contains("remix") || it.contains("use audio")
        }
        val hasReelsTabOverlayWithVideo = hasVideoSurface &&
            hasVerticalContainer &&
            texts.any { it == "reels" } &&
            texts.any { it.contains("like") } &&
            texts.any { it.contains("comment") || it.contains("share") } &&
            (hasViewPagerContainer || texts.any {
                it == "follow" || it == "following" || it.contains("audio") ||
                    it.contains("sound") || it.contains("mute") || it.contains("unmute") ||
                    it.contains("remix")
            })
        val hasSoftFeedTexts = !hasStrongReelsAudioOverlay &&
            !hasReelsTabOverlayWithVideo &&
            texts.any { it == "sponsored" || it.contains("add a comment") }
        val hasMultiplePosts = texts.count { it == "like" } > 1 || texts.count { it == "comment" } > 1
        val hasFeedPostActionsOnly = texts.any { it.contains("like") } &&
            texts.any { it.contains("comment") || it.contains("share") } &&
            !hasStrongReelsAudioOverlay &&
            !hasReelsTabOverlayWithVideo &&
            texts.none { it == "reels" }
        return hasFeedIds ||
            hasStrongFeedTexts ||
            hasSoftFeedTexts ||
            hasMultiplePosts ||
            hasFeedPostActionsOnly ||
            (hasHomeFeedNav && !hasStrongReelsAudioOverlay && !hasReelsTabOverlayWithVideo)
    }

    private fun isExplicitNonReelsScreen(socialApp: SocialApp, uiContext: ScreenUiContext): Boolean {
        ReelsRules.current.isPlayer(socialApp, uiContext)?.let { return !it }
        val ids = uiContext.viewIds.map { it.lowercase(java.util.Locale.ROOT) }
        val texts = uiContext.textsAndDescriptions.map { it.lowercase(java.util.Locale.ROOT) }
        val classes = uiContext.classNames.map { it.lowercase(java.util.Locale.ROOT) }
        val hasVerticalContainer = hasVerticalContainerClass(classes)
        val hasVideoSurface = hasVideoSurfaceClass(classes)
        return when (socialApp) {
            SocialApp.YOUTUBE -> {
                val hasExplicitShortsIds = hasDedicatedYouTubeShortsIds(ids)
                val hasShortsRail = texts.any { it.contains("like") } &&
                    texts.any { it.contains("dislike") || it.contains("comment") }
                val hasFullPlayerRail = texts.any { it.contains("like") } &&
                    texts.any { it.contains("dislike") } &&
                    texts.any { it.contains("comment") || it.contains("share") || it.contains("subscribe") || it.contains("remix") }
                isYouTubeHomeOrWatchChrome(ids, texts, hasExplicitShortsIds, hasShortsPlayerRail = hasFullPlayerRail) ||
                    (!hasExplicitShortsIds && !hasShortsRail &&
                        texts.any { it == "home" } && texts.any { it == "subscriptions" })
            }
            SocialApp.FACEBOOK -> {
                val hasExplicitReelsIds = ids.any {
                    it.contains("fb_reels") || it.contains("reels_viewer") || it.contains("short_form_video")
                }
                isFacebookNewsFeedChrome(ids, texts, hasExplicitReelsIds, hasVideoSurface, hasVerticalContainer)
            }
            SocialApp.INSTAGRAM -> {
                val clipsIdsPresent = hasInstagramClipsIds(ids)
                val hasViewPager = classes.any { it.contains("viewpager") }
                isInstagramFeedChrome(ids, texts, clipsIdsPresent, hasVideoSurface, hasVerticalContainer, hasViewPager)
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

    fun isExplicitNonReelsContext(
        packageName: String,
        uiContext: ScreenUiContext
    ): Boolean {
        if (!SocialAppCatalog.isShortFormCapablePackage(packageName)) return false
        val socialApp = SocialAppCatalog.findByPackage(packageName) ?: return false
        return !isShortFormFeed(socialApp, uiContext) && isExplicitNonReelsScreen(socialApp, uiContext)
    }

    fun clearShortFormContext(packageName: String) {
        if (packageName.isBlank()) return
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
            if (pendingPersonalScrollPackage == canonical) {
                pendingPersonalScrollPackage = ""
                pendingPersonalScrollDeltaY = 0L
                pendingPersonalScrollElapsedMs = 0L
            }
            if (lastContentPackage == canonical) {
                lastContentPackage = ""
                lastContentTokens = emptySet()
                lastContentChangeElapsedMs = 0L
            }
            if (lastCountedReelPackage == canonical || firstReelPackage == canonical || firstReelCountedPackage == canonical) {
                resetReelIdentity()
            }
        }
    }

    fun remainingFirstReelDwellMs(packageName: String, nowElapsedMs: Long): Long {
        if (!SocialAppCatalog.isShortFormCapablePackage(packageName)) return -1L
        val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
        return synchronized(stateLock) {
            if (firstReelPackage != canonical ||
                firstReelSeenElapsedMs <= 0L ||
                firstReelCountedPackage == canonical ||
                lastCountedReelPackage == canonical ||
                pagesBack > 0
            ) {
                -1L
            } else {
                (MIN_CONTENT_ADVANCE_DWELL_MS - (nowElapsedMs - firstReelSeenElapsedMs)).coerceAtLeast(0L)
            }
        }
    }

    /** The app whose player is open, or blank. */
    fun playerPackage(): String = synchronized(stateLock) {
        lastConfirmedPackage.ifBlank { lastContentPackage }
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
            if (pendingPersonalScrollPackage.isNotBlank() && pendingPersonalScrollPackage != canonicalNew) {
                pendingPersonalScrollPackage = ""
                pendingPersonalScrollDeltaY = 0L
                pendingPersonalScrollElapsedMs = 0L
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

            val alreadyKnownWatched = watchedReels.isWatched(tokens)
            val alreadyWatched = watchedReels.onContent(canonical, tokens, nowElapsedMs)
            if (takeOwedPageLocked(canonical, tokens, nowElapsedMs)) return@synchronized true
            if ((alreadyWatched || alreadyKnownWatched) &&
                firstReelCountedPackage != canonical &&
                firstReelPackage == canonical
            ) {
                firstReelCountedPackage = canonical
            }
            if (lastContentPackage != canonical || lastContentTokens.isEmpty()) {
                lastContentPackage = canonical
                lastContentTokens = tokens
                lastContentChangeElapsedMs = nowElapsedMs
                if (firstReelCountedPackage != canonical && firstReelPackage != canonical) {
                    firstReelPackage = canonical
                    firstReelSeenElapsedMs = nowElapsedMs
                }
                return@synchronized false
            }

            fun maybeCountFirstReel(): Boolean {
                if (firstReelCountedPackage == canonical ||
                    lastCountedReelPackage == canonical ||
                    alreadyWatched ||
                    alreadyKnownWatched ||
                    pagesBack > 0
                ) {
                    return false
                }
                if (firstReelPackage != canonical || firstReelSeenElapsedMs <= 0L) {
                    firstReelPackage = canonical
                    firstReelSeenElapsedMs = nowElapsedMs
                    return false
                }
                if ((nowElapsedMs - firstReelSeenElapsedMs) < MIN_CONTENT_ADVANCE_DWELL_MS) return false
                val debounceOk = lastCountedElapsedMs == 0L || (nowElapsedMs - lastCountedElapsedMs) >= debounceMs
                if (!debounceOk) return false
                firstReelCountedPackage = canonical
                lastContentPackage = canonical
                lastContentTokens = tokens
                lastContentChangeElapsedMs = nowElapsedMs
                lastCountedElapsedMs = nowElapsedMs
                lastCountedReelPackage = canonical
                lastCountedReelIndex = -1
                lastCountedScrollY = 0
                // Opening the 1st Short has no scroll event to pair with, so keep this false
                // so a quick swipe to the 2nd Short is still counted even if its caption lags.
                lastCountWasContentOnly = false
                watchedReels.rememberCounted(tokens)
                pendingScrollContentUntil = 0L
                lastCountedWasFirstReel = true
                lastCountedShortTokens = tokens
                recentScrollTimestamps.addLast(nowElapsedMs)
                pruneScrollWindowLocked(nowElapsedMs)
                return true
            }

            val removedCount = (lastContentTokens - tokens).size
            val addedCount = (tokens - lastContentTokens).size
            if (removedCount == 0 && addedCount == 0) {
                return@synchronized maybeCountFirstReel()
            }

            // Require actual item replacement (old text disappeared + new text appeared),
            // ignoring additive overlays such as "Tap to unmute" or single UI button toggles.
            if (removedCount == 0 || addedCount == 0) {
                val countedFirst = maybeCountFirstReel()
                lastContentTokens = tokens
                return@synchronized countedFirst
            }
            val majorityReplaced = removedCount * 2 >= lastContentTokens.size && addedCount * 2 >= tokens.size
            val significantReplacement = if (lastContentTokens.size >= 3) {
                (removedCount >= 2 && addedCount >= 2) || majorityReplaced
            } else {
                majorityReplaced
            }
            if (!significantReplacement) {
                val countedFirst = maybeCountFirstReel()
                lastContentTokens = tokens
                return@synchronized countedFirst
            }

            if (heldScroll != null || nowElapsedMs - lastMovedEventMs > STILL_GAP_MS) {
                // A caption can load in parts. The one before the first part is the previous Reel's.
                if (captionBeforeEarlyChange.isEmpty() || nowElapsedMs - earlyChangeElapsedMs > EARLY_CAPTION_MS) {
                    captionBeforeEarlyChange = lastContentTokens
                }
                earlyChangeElapsedMs = nowElapsedMs
            }

            // Behind the furthest page every Reel was watched, also one whose caption was never read.
            if (alreadyWatched || pagesBack > 0) {
                lastContentTokens = tokens
                lastContentChangeElapsedMs = nowElapsedMs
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
            firstReelCountedPackage = canonical
            lastCountedElapsedMs = nowElapsedMs
            lastCountedReelPackage = canonical
            lastCountedReelIndex = -1
            lastCountWasContentOnly = true
            lastCountedWasFirstReel = false
            lastCountedShortTokens = tokens
            watchedReels.rememberCounted(tokens)
            pendingScrollContentUntil = 0L
            recentScrollTimestamps.addLast(nowElapsedMs)
            pruneScrollWindowLocked(nowElapsedMs)
            true
        }
    }

    /**
     * Flicked quickly, a player that sets its offset back sends its first event only after the next page
     * took over: -1000, -40, 0 while going forward, and 1000, 40, 0 while going back. The first event
     * alone says the opposite of what happened, so it waits for the second one.
     */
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
        requireVerticalMovement: Boolean = false,
        eventTimeMs: Long = nowElapsedMs
    ): Boolean = synchronized(stateLock) {
        if (!SocialAppCatalog.isShortFormCapablePackage(packageName)) return@synchronized false
        val held = heldScroll
        heldScroll = null
        var counted = false
        if (held != null) {
            val turned = held.packageName == packageName &&
                hidesPageTurn(held.scrollY, held.scrollDeltaY, held.eventTimeMs, scrollY, scrollDeltaY, eventTimeMs) &&
                captionChanged(packageName, uiContext, held.eventTimeMs, held.scrollDeltaY)
            fun replay(context: ScreenUiContext?, y: Int, deltaY: Int) {
                if (handleScroll(
                        held.packageName, context, held.eventClassName, -1, held.toIndex, 0, y, nowElapsedMs,
                        0, deltaY, held.requireVerticalMovement, held.eventTimeMs, false
                    )
                ) counted = true
            }
            if (turned) {
                replay(null, HIDDEN_PAGE_PART_PX, HIDDEN_PAGE_PART_PX)
                replay(held.uiContext, held.scrollY, held.scrollY - HIDDEN_PAGE_PART_PX)
            } else {
                replay(held.uiContext, held.scrollY, held.scrollDeltaY)
            }
        }
        val stoodStill = eventTimeMs - lastMovedEventMs > STILL_GAP_MS
        val jumped = fromIndex < 0 && scrollY != 0 && scrollY == scrollDeltaY && stoodStill
        if (jumped && scrollDeltaY <= -MIN_HIDDEN_TURN_PX && scrollX == 0 && scrollDeltaX == 0) {
            heldScroll = HeldScroll(
                packageName, uiContext, eventClassName, toIndex, scrollY, scrollDeltaY, requireVerticalMovement, eventTimeMs
            )
            lastMovedEventMs = eventTimeMs
            return@synchronized counted
        }
        // The same the other way round. Nothing has to wait: a turn back takes the count away again.
        val first = forwardJump
        forwardJump = null
        val turnedBack = first != null && first.packageName == packageName &&
            hidesPageTurn(first.scrollY, first.scrollDeltaY, first.eventTimeMs, scrollY, scrollDeltaY, eventTimeMs) &&
            captionChanged(packageName, uiContext, first.eventTimeMs, first.scrollDeltaY) &&
            !showsNewCaption(uiContext) && !countedFromCaption()
        if (fromIndex < 0 && scrollDeltaY >= MIN_HIDDEN_TURN_PX && stoodStill) {
            forwardJump = HeldScroll(
                packageName, null, eventClassName, toIndex, scrollDeltaY, scrollDeltaY, requireVerticalMovement, eventTimeMs
            )
        }
        val hit = handleScroll(
            packageName, uiContext, eventClassName, fromIndex, toIndex, scrollX, scrollY, nowElapsedMs,
            scrollDeltaX, scrollDeltaY, requireVerticalMovement, eventTimeMs, turnedBack
        )
        if (scrollDeltaY != 0) lastMovedEventMs = eventTimeMs
        hit || counted
    }

    /** The second event runs back to where the first one came from, without passing it. */
    private fun hidesPageTurn(y1: Int, delta1: Int, time1: Long, y2: Int, delta2: Int, time2: Long): Boolean =
        time2 - time1 <= STILL_GAP_MS * 2 &&
            (delta1 < 0) != (delta2 < 0) && delta2 != 0 &&
            kotlin.math.abs(delta2) * 2 >= kotlin.math.abs(delta1) &&
            (y2 == 0 || ((y1 < 0) == (y2 < 0) && kotlin.math.abs(y2) * 3 <= kotlin.math.abs(delta1)))

    private fun captionChanged(packageName: String, uiContext: ScreenUiContext?, sinceMs: Long, delta: Int): Boolean {
        val tokens = if (uiContext != null) extractContentSignatureTokens(uiContext) else emptySet()
        val known = lastContentPackage == SocialAppCatalog.canonicalPackageFor(packageName) && lastContentTokens.isNotEmpty()
        // Without captions only a jump that no half drag makes is taken for a page.
        if (tokens.isEmpty() || !known) return kotlin.math.abs(delta) >= MIN_UNNAMED_TURN_PX
        return tokens != lastContentTokens || sinceMs - earlyChangeElapsedMs <= EARLY_CAPTION_MS
    }

    /** The Reel this movement leads to was new: its caption came first and was counted. */
    private fun countedFromCaption() = unsettledScroll == null && (gesture?.countedMoveMs ?: -1L) >= 0L

    /** In half the screen a page is so short that a flick forward can look like one back. Its caption tells. */
    private fun showsNewCaption(uiContext: ScreenUiContext?): Boolean {
        val tokens = if (uiContext != null) extractContentSignatureTokens(uiContext) else emptySet()
        val own = tokens - lastContentTokens
        return own.isNotEmpty() && !watchedReels.isWatched(own)
    }

    private fun handleScroll(
        packageName: String,
        uiContext: ScreenUiContext?,
        eventClassName: String?,
        fromIndex: Int,
        toIndex: Int,
        scrollX: Int,
        scrollY: Int,
        nowElapsedMs: Long,
        scrollDeltaX: Int,
        scrollDeltaY: Int,
        requireVerticalMovement: Boolean,
        eventTimeMs: Long,
        turnedBackHidden: Boolean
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
            val advancedPageBounds = canonical == lastScrollPackage &&
                fromIndex >= 0 && toIndex >= 0 &&
                lastScrollFromIndex >= 0 && lastScrollToIndex >= 0 &&
                fromIndex != lastScrollFromIndex && toIndex != lastScrollToIndex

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
            finishTurnedPageLocked(eventTimeMs)
            // Its Reel was counted from the caption, so nobody has settled the page that turned.
            gesture?.takeIf {
                unsettledScroll == null && it.countedMoveMs >= 0L && it.pagedForward &&
                    kotlin.math.abs(it.netY) < MIN_PERSONAL_SCROLL_PX && eventTimeMs - it.lastMoveMs > STILL_GAP_MS
            }?.let {
                watchedReels.pageAdvanced()
                gesture = null
            }
            val move = gesture?.takeIf {
                it.packageName == canonical &&
                    (unsettledScroll?.gesture === it || eventTimeMs - it.lastMoveMs <= GESTURE_GAP_MS)
            } ?: Gesture(
                packageName = canonical,
                caption = when {
                    lastContentPackage != canonical -> emptySet()
                    captionBeforeEarlyChange.isNotEmpty() && eventTimeMs - earlyChangeElapsedMs <= EARLY_CAPTION_MS ->
                        captionBeforeEarlyChange
                    else -> lastContentTokens
                }.also { captionBeforeEarlyChange = emptySet() },
                position = watchedReels.position()
            ).also { gesture = it }
            val turnedBefore = move.turnedForward || move.turnedBack
            val pagedBefore = move.pagedForward || move.pagedBack
            val offsetRestarted = lastObservedScrollY == 0
            move.moveBy(scrollDeltaY)
            if (turnedBackHidden && !turnedBefore && !pagedBefore) {
                move.turnedBack = true
                move.pagedBack = true
            }
            if (tokens.isNotEmpty()) {
                unnamedPagesBack = 0
            } else if (!turnedBefore && move.turnedBack) {
                unnamedPagesBack++
            } else if (!turnedBefore && move.turnedForward && unnamedPagesBack > 0) {
                unnamedPagesBack--
                move.revisit = true
            }
            if (!pagedBefore && move.pagedBack) {
                pagesBack++
                pageOwed = false
            } else if (!pagedBefore && move.pagedForward) {
                move.retraced = pagesBack > 0
                pageOwed = !move.retraced && move.takenForRevisit && move.countedMoveMs < 0L
                if (pagesBack > 0) pagesBack--
            }
            if (eventTimeMs - move.lastMoveMs > STILL_GAP_MS) {
                move.stoodStillMs = eventTimeMs - move.lastMoveMs
                move.movingSinceMs = eventTimeMs
            }
            move.lastMoveMs = eventTimeMs
            move.lastEventMs = nowElapsedMs
            if (pendingPersonalScrollPackage != canonical || (nowElapsedMs - pendingPersonalScrollElapsedMs) > 2_000L) {
                pendingPersonalScrollPackage = canonical
                pendingPersonalScrollDeltaY = 0L
            }
            if (scrollDeltaY != 0) {
                pendingPersonalScrollDeltaY += scrollDeltaY.toLong()
                pendingPersonalScrollElapsedMs = nowElapsedMs
            }
            val hasPersonalMovement = kotlin.math.abs(scrollDeltaY.toLong()) >= MIN_PERSONAL_SCROLL_PX ||
                kotlin.math.abs(pendingPersonalScrollDeltaY) >= MIN_PERSONAL_SCROLL_PX ||
                changedScrollY || settledPageChanged || advancedPageBounds

            if (fromIndex >= 0 || toIndex >= 0 || (requireVerticalMovement && scrollY >= 0)) {
                lastScrollPackage = canonical
                lastScrollFromIndex = fromIndex
                lastScrollToIndex = toIndex
                lastObservedScrollY = scrollY.takeIf { it >= 0 }
            }
            val alreadyWatched = watchedReels.onScroll(canonical, tokens, toIndex, scrollDeltaY, nowElapsedMs)
            if (move.revisit && unnamedPagesBack == 0) watchedReels.pageAdvanced()
            // The offset is back at zero and this page's Reel was already counted from its caption.
            if (scrollY == 0 && fromIndex < 0 && scrollDeltaY != 0 && move.countedMoveMs >= 0L && !move.pagedBack &&
                unsettledScroll == null && kotlin.math.abs(move.netY) < MIN_PERSONAL_SCROLL_PX
            ) {
                watchedReels.pageAdvanced()
            }
            if (takeOwedPageLocked(canonical, tokens, nowElapsedMs)) {
                move.countedMoveMs = eventTimeMs
                overtakenScroll = true
                return@synchronized true
            }
            if (alreadyWatched) {
                if (scrollDeltaY > 0 && !move.pagedForward) move.takenForRevisit = true
                pendingPersonalScrollDeltaY = 0L
                if (tokens.isNotEmpty()) {
                    lastContentPackage = canonical
                    lastContentTokens = tokens
                    lastContentChangeElapsedMs = nowElapsedMs
                }
                return@synchronized false
            }
            if (requireVerticalMovement && !hasPersonalMovement) return@synchronized false

            val replacedContent = tokens.isNotEmpty() && lastContentPackage == canonical &&
                (lastContentTokens - tokens).isNotEmpty() && (tokens - lastContentTokens).isNotEmpty()
            if (lastCountedReelPackage == canonical) {
                // While a page still moves in, its caption can change once more after it was counted.
                val sameTurn = eventTimeMs - lastCountedElapsedMs <= MIN_PAGE_GAP_MS
                if ((!replacedContent || sameTurn) && lastCountWasContentOnly &&
                    nowElapsedMs - lastCountedElapsedMs <= EVENT_PAIR_WINDOW_MS &&
                    (tokens.isNotEmpty() || eventTimeMs - lastCountedElapsedMs <= GESTURE_GAP_MS)
                ) {
                    lastCountedReelIndex = toIndex
                    lastCountedScrollY = scrollY
                    lastCountWasContentOnly = false
                    pendingPersonalScrollDeltaY = 0L
                    move.countedMoveMs = eventTimeMs
                    if (replacedContent) {
                        lastContentTokens = tokens
                        lastContentChangeElapsedMs = nowElapsedMs
                        watchedReels.rememberCounted()
                    }
                    return@synchronized false
                }
                val hasFreshVerticalMove = kotlin.math.abs(scrollDeltaY.toLong()) >= MIN_PERSONAL_SCROLL_PX ||
                    kotlin.math.abs(pendingPersonalScrollDeltaY) >= MIN_PERSONAL_SCROLL_PX ||
                    (scrollY >= 0 && kotlin.math.abs(scrollY.toLong() - lastCountedScrollY.toLong()) >= MIN_PERSONAL_SCROLL_PX)
                val repeatedIndex = toIndex >= 0 && toIndex == lastCountedReelIndex && !hasFreshVerticalMove
                val repeatedOffset = toIndex < 0 && scrollDeltaY == 0 && scrollY == lastCountedScrollY &&
                    kotlin.math.abs(pendingPersonalScrollDeltaY) < MIN_PERSONAL_SCROLL_PX
                if ((repeatedIndex || repeatedOffset) && (!replacedContent || nowElapsedMs <= pendingScrollContentUntil)) {
                    if (replacedContent) {
                        lastContentTokens = tokens
                        lastContentChangeElapsedMs = nowElapsedMs
                        pendingScrollContentUntil = 0L
                    }
                    return@synchronized false
                }
            }
            // Pages are told apart by their movement, not by time: a quick flick is a watched Reel too.
            if (lastCountedMoveMs > 0L && eventTimeMs - lastCountedMoveMs < MIN_PAGE_GAP_MS) {
                return@synchronized false
            }
            // Without a caption or an offset that starts over, a pause in a drag looks like the next page.
            if (move.countedMoveMs >= 0L && tokens.isEmpty() && !offsetRestarted &&
                nowElapsedMs - lastCountedElapsedMs < debounceMs
            ) {
                return@synchronized false
            }
            // A slow drag takes long, but it still turns only one page.
            if (move.countedMoveMs >= 0L && (move.movingSinceMs <= move.countedMoveMs ||
                    (tokens.isNotEmpty() && tokens == move.caption && move.stoodStillMs < SETTLE_UNDECIDED_MS))
            ) {
                return@synchronized false
            }

            if (unsettledScroll?.reported == false) overtakenScroll = true
            unsettledScroll = UnsettledScroll(
                gesture = move,
                countedAtMs = nowElapsedMs,
                previousCountedElapsedMs = lastCountedElapsedMs,
                previousReelPackage = lastCountedReelPackage,
                previousReelIndex = lastCountedReelIndex,
                previousScrollY = lastCountedScrollY,
                previousContentOnly = lastCountWasContentOnly
            )
            move.countedMoveMs = eventTimeMs
            firstReelCountedPackage = canonical
            lastCountedMoveMs = eventTimeMs
            lastCountedElapsedMs = nowElapsedMs
            lastCountedReelPackage = canonical
            lastCountedReelIndex = toIndex
            lastCountedScrollY = scrollY
            lastCountWasContentOnly = false
            pendingPersonalScrollDeltaY = 0L
            pendingPersonalScrollElapsedMs = 0L
            pendingScrollContentUntil = if (replacedContent) 0L else nowElapsedMs + EVENT_PAIR_WINDOW_MS
            if (tokens.isNotEmpty()) {
                lastContentPackage = canonical
                lastContentTokens = tokens
                lastContentChangeElapsedMs = nowElapsedMs
            }
            lastCountedWasFirstReel = false
            if (tokens.isNotEmpty()) lastCountedShortTokens = tokens
            recentScrollTimestamps.addLast(nowElapsedMs)
            pruneScrollWindowLocked(nowElapsedMs)
            true
        }
    }

    /** The next page starts to move before the last one was settled: that one has certainly turned. */
    private fun finishTurnedPageLocked(eventTimeMs: Long) {
        val pending = unsettledScroll ?: return
        val move = pending.gesture
        if (!move.pagedForward && !move.pagedBack) return
        if (eventTimeMs - move.lastMoveMs <= STILL_GAP_MS) return
        unsettledScroll = null
        gesture = null
        if (kotlin.math.abs(move.netY) < MIN_PERSONAL_SCROLL_PX) watchedReels.pageAdvanced()
        if (pending.reported) return
        val replaced = (lastContentTokens - move.caption).isNotEmpty() && (move.caption - lastContentTokens).isNotEmpty()
        if (move.pagedBack || (move.retraced && !replaced) ||
            (replaced && watchedReels.isWatched(lastContentTokens - move.caption))
        ) {
            takeBackLocked(pending)
        } else {
            overtakenScroll = true
        }
    }

    /** True once for a page that was taken for one already watched, now that its caption proves it new. */
    private fun takeOwedPageLocked(canonical: String, tokens: Set<String>, nowElapsedMs: Long): Boolean {
        if (!pageOwed || !watchedReels.sawNewCaption) return false
        pageOwed = false
        watchedReels.pageAdvanced()
        lastContentPackage = canonical
        lastContentTokens = tokens
        lastContentChangeElapsedMs = nowElapsedMs
        lastCountedElapsedMs = nowElapsedMs
        lastCountedReelPackage = canonical
        lastCountedReelIndex = -1
        lastCountWasContentOnly = false
        pendingScrollContentUntil = 0L
        pendingPersonalScrollDeltaY = 0L
        recentScrollTimestamps.addLast(nowElapsedMs)
        pruneScrollWindowLocked(nowElapsedMs)
        return true
    }

    fun hasOvertakenScroll(): Boolean = synchronized(stateLock) { overtakenScroll }

    fun hasUnsettledScroll(): Boolean = synchronized(stateLock) { unsettledScroll != null }

    /** True once when a new Reel was counted before the previous one had been settled. */
    /** Consumes metadata for the most recent count so service rebinds never double-count the same Short. */
    fun consumeLastCountedShortInfo(): Pair<Boolean, String> = synchronized(stateLock) {
        val isFirst = lastCountedWasFirstReel
        lastCountedWasFirstReel = false
        isFirst to shortSignature(lastCountedShortTokens)
    }

    fun takeOvertakenScroll(): Boolean = synchronized(stateLock) {
        overtakenScroll.also { overtakenScroll = false }
    }

    /**
     * Call repeatedly after [shouldCountReelScroll] returned true. The finger may only have dragged the
     * page a little, so that it sprang back to the same Reel. [Settle.COUNT] is returned at most once.
     * Pass null when the player can no longer be read.
     */
    fun settleScroll(uiContext: ScreenUiContext?, nowElapsedMs: Long): Settle {
        val tokens = if (uiContext != null) extractContentSignatureTokens(uiContext) else emptySet()
        return synchronized(stateLock) {
            val pending = unsettledScroll ?: return@synchronized Settle.DONE
            val move = pending.gesture
            val caption = move.caption
            val readable = uiContext != null && caption.isNotEmpty()
            val sameReel = readable && tokens == caption
            val replaced = readable && (tokens - caption).isNotEmpty() && (caption - tokens).isNotEmpty()
            val returned = move.moved && kotlin.math.abs(move.netY) < MIN_PERSONAL_SCROLL_PX
            val restingMs = nowElapsedMs - move.lastEventMs

            val timedOut = nowElapsedMs - pending.countedAtMs >= SETTLE_TIMEOUT_MS
            val resting = restingMs >= SETTLE_REST_MS
            // YouTube shows no captions when it was started before this service. The movement must decide then.
            val unnamed = uiContext != null && tokens.isEmpty() && move.moved
            val captionMayCome = caption.isNotEmpty() && restingMs < SETTLE_UNDECIDED_MS
            if (unnamed && !timedOut && (!resting || captionMayCome)) return@synchronized Settle.WAIT
            val unnamedSpringBack = unnamed && returned && !move.turnedForward && !move.droppedAPage
            // A hint such as "swipe up to see more" may come or go while the Reel stays the same.
            val nearlySame = readable && tokens.isNotEmpty() && (caption - tokens).size * 3 <= caption.size
            val sprangBack = resting && returned && (sameReel || (nearlySame && !move.turnedForward && !move.droppedAPage))
            if (sprangBack || unnamedSpringBack || (unnamed && move.revisit)) {
                unsettledScroll = null
                gesture = null
                if (!unnamed || !move.revisit) watchedReels.restore(move.position)
                if (!pending.reported) takeBackLocked(pending)
                return@synchronized Settle.DONE
            }
            if (replaced && !pending.reported && watchedReels.isWatched(tokens - caption)) {
                // Scrolled down again to a Reel that was already watched.
                takeBackLocked(pending)
                pending.reported = true
            }
            // The caption can take too long to load, but the way the pages moved is known.
            if (!pending.reported && (move.pagedBack || (move.retraced && !replaced))) {
                takeBackLocked(pending)
                pending.reported = true
            }
            // The caption may still be loading, or the finger is holding the page half way.
            val undecided = uiContext != null && caption.isNotEmpty() &&
                (tokens.isEmpty() || sameReel) && restingMs < SETTLE_UNDECIDED_MS
            val finished = timedOut || !readable || (resting && !undecided)
            if (!finished && (!replaced || nearlySame)) return@synchronized Settle.WAIT
            if (finished) {
                unsettledScroll = null
                // A drag that outlasts the time limit is still the same drag.
                if (resting || uiContext == null) gesture = null
                // Players such as YouTube set the offset back to zero after every page.
                if (returned) watchedReels.pageAdvanced()
            }
            if (pending.reported) {
                if (finished) Settle.DONE else Settle.WAIT
            } else {
                pending.reported = true
                if (replaced) {
                    watchedReels.rememberCounted(tokens)
                    pagesBack = 0
                }
                if (tokens.isNotEmpty()) lastCountedShortTokens = tokens
                lastCountedWasFirstReel = false
                Settle.COUNT
            }
        }
    }

    private fun takeBackLocked(scroll: UnsettledScroll) {
        if (recentScrollTimestamps.lastOrNull() == scroll.countedAtMs) recentScrollTimestamps.removeLast()
        if (lastCountedElapsedMs == scroll.countedAtMs) {
            lastCountedElapsedMs = scroll.previousCountedElapsedMs
            lastCountedReelPackage = scroll.previousReelPackage
            lastCountedReelIndex = scroll.previousReelIndex
            lastCountedScrollY = scroll.previousScrollY
            lastCountWasContentOnly = scroll.previousContentOnly
            pendingScrollContentUntil = 0L
        }
        pendingPersonalScrollDeltaY = 0L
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

    /** A Reel watched inside a feed also counts towards the doomscroll window. */
    fun noteFeedReelCounted(nowElapsedMs: Long) = synchronized(stateLock) {
        recentScrollTimestamps.addLast(nowElapsedMs)
        pruneScrollWindowLocked(nowElapsedMs)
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
            pendingPersonalScrollPackage = ""
            pendingPersonalScrollDeltaY = 0L
            pendingPersonalScrollElapsedMs = 0L
            resetReelIdentity()
            gesture = null
            unsettledScroll = null
            overtakenScroll = false
            heldScroll = null
            forwardJump = null
            lastMovedEventMs = 0L
            lastCountedMoveMs = 0L
            captionBeforeEarlyChange = emptySet()
            earlyChangeElapsedMs = 0L
            unnamedPagesBack = 0
            watchedReels.reset()
            recentScrollTimestamps.clear()
        }
    }

    private fun resetReelIdentity(nowElapsedMs: Long = lastConfirmedShortFormElapsedMs) {
        watchedReels.leavePlayer(nowElapsedMs)
        lastCountedReelPackage = ""
        lastCountedReelIndex = -1
        lastCountedScrollY = 0
        lastCountWasContentOnly = false
        lastCountedWasFirstReel = false
        lastCountedShortTokens = emptySet()
        firstReelPackage = ""
        firstReelSeenElapsedMs = 0L
        firstReelCountedPackage = ""
        pendingScrollContentUntil = 0L
        pagesBack = 0
        unnamedPagesBack = 0
        pageOwed = false
    }

    private fun hasVerticalContainerClass(classes: List<String>): Boolean = classes.any {
        it.contains("viewpager") ||
            it.contains("recyclerview") ||
            it.contains("verticalviewpager") ||
            it.contains("pager") ||
            it.contains("litho")
    }

    private fun hasVideoSurfaceClass(classes: List<String>): Boolean = classes.any {
        it.contains("surfaceview") ||
            it.contains("textureview") ||
            it.contains("playerview") ||
            it.contains("videoview")
    }

    private fun hasDedicatedYouTubeShortsIds(ids: List<String>): Boolean = ids.any { id ->
        YOUTUBE_SHORTS_PLAYER_IDS.any { id.contains(it) }
    }

    private fun hasInstagramClipsIds(ids: List<String>): Boolean {
        val hasPlayer = ids.any { it.contains("clips_viewer") || it.contains("clips_video_container") }
        if (hasPlayer) return true
        // A Reel inside the home feed carries clips_ ids too, and clips_tab is just the bottom bar button.
        if (ids.any { it.contains("row_feed_") }) return false
        if (ids.any { it.contains("clips_") && !it.contains("clips_tab") }) return true
        val hasStoryViewer = ids.any { it.contains("story_viewer") || it.contains("stories_tray") }
        return !hasStoryViewer && ids.any { it.contains("reel_viewer") }
    }

    fun isShortFormFeed(socialApp: SocialApp, uiContext: ScreenUiContext): Boolean {
        ReelsRules.current.isPlayer(socialApp, uiContext)?.let { return it }
        val ids = uiContext.viewIds.map { it.lowercase(java.util.Locale.ROOT) }
        val texts = uiContext.textsAndDescriptions.map { it.lowercase(java.util.Locale.ROOT) }
        val classes = uiContext.classNames.map { it.lowercase(java.util.Locale.ROOT) }

        val hasVerticalContainer = hasVerticalContainerClass(classes)
        val hasVideoSurface = hasVideoSurfaceClass(classes)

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
                val hasEngagementRail = texts.any { it.contains("like") } &&
                    texts.any { it.contains("comment") || it.contains("share") }
                val textMatch = texts.any {
                    it.contains("for you") || it.contains("original sound") ||
                        (it.contains("comment") && texts.any { t -> t.contains("like") || t.contains("share") })
                }
                (hasVerticalContainer || hasVideoSurface || idMatch) &&
                    (idMatch || hasEngagementRail) &&
                    textMatch
            }

            SocialApp.INSTAGRAM -> {
                val clipsIdsPresent = hasInstagramClipsIds(ids)
                val hasViewPager = classes.any { it.contains("viewpager") }
                if (isInstagramFeedChrome(ids, texts, clipsIdsPresent, hasVideoSurface, hasVerticalContainer, hasViewPager)) return false
                // Only match Instagram Reels when Clips IDs exist OR video player + real audio/Reels overlay exist
                // without Home Feed navigation chrome. Plain bottom-bar "Reels" text alone must NOT match a post.
                val hasStrongAudioOrReelsPlayer = texts.any {
                    it.contains("original audio") || it.contains("remix") || it.contains("use audio")
                } || (hasVideoSurface && texts.any {
                    it == "reels" || it.contains("original audio") || it.contains("use audio") ||
                        it.contains("audio") || it.contains("unmute") || it.contains("mute")
                })
                val hasActionCounts = texts.any { it.contains("like") } &&
                    texts.any { it.contains("comment") || it.contains("share") }
                clipsIdsPresent || (hasVerticalContainer && hasStrongAudioOrReelsPlayer && hasActionCounts)
            }

            SocialApp.YOUTUBE -> {
                if (hasStrongYouTubeWatchIds(ids)) return false
                val hasDedicatedShortsPlayerIds = hasDedicatedYouTubeShortsIds(ids)
                val idMatch = hasDedicatedShortsPlayerIds || ids.any {
                    it.contains("shorts_container") ||
                        it.contains("shorts_pivot")
                }
                val hasFullPlayerRail = texts.any { it.contains("like") } &&
                    texts.any { it.contains("dislike") } &&
                    texts.any { it.contains("comment") || it.contains("share") || it.contains("subscribe") || it.contains("remix") }
                val hasShortsAction = texts.any {
                    it.contains("remix") ||
                        it.contains("shorts_player") ||
                        it == "shorts" ||
                        it.contains("original sound") ||
                        it.contains("unmute")
                }
                val hasShortsLabelWithEngagement = hasShortsAction &&
                    texts.any { it.contains("like") } &&
                    texts.any { it.contains("dislike") || it.contains("comment") || it.contains("share") || it.contains("subscribe") }
                if (isYouTubeHomeOrWatchChrome(ids, texts, hasDedicatedShortsPlayerIds, hasShortsPlayerRail = hasFullPlayerRail || hasShortsLabelWithEngagement)) {
                    return false
                }
                val hasShortsEngagementRail = texts.any { it.contains("like") } &&
                    texts.any { it.contains("dislike") || it.contains("comment") }
                val hasRegularBottomBarWithoutPlayer = !idMatch && !hasShortsEngagementRail &&
                    texts.any { it == "home" } && texts.any { it == "subscriptions" }
                if (hasRegularBottomBarWithoutPlayer) return false
                idMatch || ((hasVerticalContainer || hasVideoSurface) && (hasFullPlayerRail || hasShortsLabelWithEngagement))
            }

            SocialApp.FACEBOOK -> {
                val idMatch = ids.any {
                    it.contains("fb_reels") ||
                        it.contains("reels_") ||
                        it.contains("short_form_video") ||
                        it.contains("reels_viewer")
                }
                if (!idMatch && isFacebookNewsFeedChrome(ids, texts, hasExplicitReelsIds = false, hasVideoSurface, hasVerticalContainer)) return false
                val hasNavBarChrome = (texts.any { it == "friends" } && texts.any { it == "notifications" || it == "marketplace" || it == "menu" }) ||
                    (texts.any { it == "home" } && texts.any { it == "menu" || it == "notifications" })
                val hasStrongReelsPlayerPhrases = texts.any {
                    it.contains("create reel") ||
                        it.contains("original audio") ||
                        it.contains("tap to pause") ||
                        it.contains("save reel") ||
                        it.contains("remix") ||
                        it.contains("fbshorts")
                }
                val hasReelsTabSurface = hasVideoSurface && texts.any { it == "reels" }
                if (!idMatch && hasNavBarChrome && !hasStrongReelsPlayerPhrases && !hasReelsTabSurface) return false
                // Do not treat generic "Follow" / "Mute" / "Audio" on News Feed posts as Reels without an explicit Reels signal.
                val hasExplicitReelsSignal = hasStrongReelsPlayerPhrases ||
                    hasReelsTabSurface ||
                    (!hasNavBarChrome && (texts.any { it == "reels" } || (hasVideoSurface && hasVerticalContainer)))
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

    private fun extractContentSignatureTokens(uiContext: ScreenUiContext): Set<String> =
        contentTokens(uiContext.textsAndDescriptions)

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
        const val SETTLE_POLL_MS = 200L
        private const val GESTURE_GAP_MS = 600L
        private const val STILL_GAP_MS = 250L
        private const val PAGE_DROP_PX = 1_200
        /** Two pages cannot be turned faster than this. */
        private const val MIN_PAGE_GAP_MS = 300L
        private const val MIN_HIDDEN_TURN_PX = 24
        private const val MIN_UNNAMED_TURN_PX = 700
        private const val HIDDEN_PAGE_PART_PX = 1_000
        private const val EARLY_CAPTION_MS = 700L
        private const val SETTLE_REST_MS = 450L
        private const val SETTLE_UNDECIDED_MS = 1_500L
        private const val SETTLE_TIMEOUT_MS = 4_000L
        const val MIN_CONTENT_ADVANCE_DWELL_MS = 1_000L
        const val CONTEXT_STICKINESS_MS = 45_000L
        const val DEFAULT_BURST_WINDOW_MS = 10 * 60_000L
        const val DEFAULT_BURST_THRESHOLD = 20
        const val DEFAULT_BURST_COOLDOWN_MS = 15 * 60_000L

        /** Stable SHA-256 prefix for a Short's normalized caption tokens (no raw text stored). */
        internal fun shortSignature(tokens: Set<String>): String {
            if (tokens.isEmpty()) return ""
            val joined = tokens.toSortedSet().joinToString("|")
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(joined.toByteArray(Charsets.UTF_8))
            return buildString(32) {
                for (i in 0 until 16) append("%02x".format(digest[i]))
            }
        }

        /** Stable words that identify one Reel, without buttons, counters and timestamps. */
        internal fun contentTokens(texts: List<String>): Set<String> {
            val result = linkedSetOf<String>()
            for (raw in texts) {
                val normalized = raw.trim().lowercase(java.util.Locale.ROOT).replace(WHITESPACE_REGEX, " ")
                if (normalized.length < 3) continue
                if (normalized in IGNORED_CHROME_LABELS) continue
                if (PURE_TIME_OR_NUMBER_REGEX.matches(normalized)) continue
                if (TRANSIENT_ACTION_LABEL_REGEX.matches(normalized)) continue
                if (!normalized.any { it.isLetter() }) continue
                result.add(normalized)
                if (result.size >= 24) break
            }
            return result
        }

        // Not "reel_time_bar": YouTube leaves that view behind on its Home feed after Shorts were watched.
        private val YOUTUBE_SHORTS_PLAYER_IDS = setOf(
            "reel_watch_player", "reel_recycler", "reel_player", "shorts_player",
            "reel_multi_format", "shorts_video", "reel_progress",
            "reel_watch_fragment", "reel_watch_container", "reel_player_overlay",
            "shorts_watch_player", "shorts_video_player"
        )
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val PURE_TIME_OR_NUMBER_REGEX = Regex("^(?:\\d+:\\d+(?::\\d+)?(?:\\s*/\\s*\\d+:\\d+(?::\\d+)?)?|[\\d,._%\\s]+[kmb]?\\s*(?:likes?|dislikes?|comments?|views?|shares?|reposts?|saves?|bookmarks?|followers?|subscribers?|s|sec|secs|seconds?|m|min|mins|minutes?|h|hr|hrs|hours?|d|days?|w|wk|wks|weeks?)?)$")
        private val TRANSIENT_ACTION_LABEL_REGEX = Regex("^(?:reel\\. swipe up.*|(?:un)?like button\\b.*|enter full[- ]?screen.*|view(?: all)?\\s+[\\d,.]+[kmb]?\\s+comments?|like this video.*|dislike this video.*|skip ad.*|\\d+\\s+of\\s+\\d+|go to channel\\b.*|subscribe to .*|see more videos using this sound|[\\d,.]+[kmb]? watching(?: now)?|(?:\\d+ (?:hours?|minutes?|seconds?)\\s*)+of (?:\\d+ (?:hours?|minutes?|seconds?)\\s*)+)$")
        private val IGNORED_CHROME_LABELS = setOf(
            "ask", "like", "dislike", "unlike", "remove like", "remove dislike",
            "comment", "comments", "add a comment", "add comment", "share", "remix",
            "subscribe", "subscribed", "follow", "following", "home", "shorts",
            "reels", "reel", "video", "subscriptions", "library", "you", "notifications", "menu", "friends",
            "search", "search youtube", "explore", "create", "profile", "your profile",
            "inbox", "live", "shop", "for you", "more", "more options", "action menu",
            "loading", "buffering", "please wait", "navigate up", "more actions", "pause", "play", "pause video", "play video",
            "tap to play", "mute", "unmute", "tap to mute", "tap to unmute",
            "tap to pause", "mute audio", "unmute audio", "audio is muted",
            "audio", "original audio", "original sound", "use audio",
            "save", "saved", "save reel", "save to playlist", "add to favorites",
            "remove from favorites", "bookmark", "repost", "see more", "see less",
            "show more", "show less", "close", "back", "next", "previous",
            "watch again", "replay", "skip", "skip ad", "learn more", "shop now",
            "install now", "download", "send message", "sponsored"
        )
    }
}

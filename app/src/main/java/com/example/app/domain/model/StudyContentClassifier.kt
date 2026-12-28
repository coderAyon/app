package com.example.app.domain.model

import com.example.app.service.accessibility.ScreenUiContext
import java.util.Locale

enum class ContentVerdict {
    STUDY,
    DISTRACTION,
    SHORTS,
    HARMFUL,
    NEUTRAL
}

data class StudyContentDecision(
    val verdict: ContentVerdict,
    val categoryLabel: String = "",
    val reason: String = "",
    val videoKey: String = "",
    val needsMetadataConfirmation: Boolean = false,
    /** Whether the channel or a description was already on the screen along with the title. */
    val metadataArrived: Boolean = false
) {
    val shouldPause: Boolean
        get() = verdict == ContentVerdict.DISTRACTION ||
            verdict == ContentVerdict.SHORTS ||
            verdict == ContentVerdict.HARMFUL
}

/**
 * On-device topic-aware classifier for YouTube watch videos, Shorts, and study browser queries.
 * Supports English, Bangla Unicode, and Banglish titles & known educational channels
 * without sending any content off-device.
 */
object StudyContentClassifier {

    private val WATCH_PLAYER_IDS = listOf(
        "watch_player",
        "player_fragment_container",
        "player_view",
        "watch_while_time_bar",
        "video_metadata",
        "watch_panel",
        "youtube_controls",
        "metadata_panel",
        "watch_next",
        "next_gen_watch",
        "slim_video_information",
        "player_overlays"
    )

    private val SHORTS_PLAYER_IDS = listOf(
        "reel_watch_player",
        "reel_player_page_container",
        "shorts_player",
        "reel_progress_bar",
        "shorts_video_player",
        "shorts_watch_player",
        "reel_watch_fragment",
        "reel_watch_container",
        "reel_player_overlay",
        "reel_time_bar",
        "reel_multi_format"
    )

    private val UI_CHROME_NOISE = setOf(
        "home", "shorts", "subscriptions", "library", "you", "create", "search",
        "search youtube", "like", "dislike", "share", "remix", "download", "save",
        "clip", "thanks", "ask", "subscribe", "subscribed", "unsubscribe", "join",
        "join this channel", "autoplay", "autoplay is on", "autoplay is off",
        "up next", "next video", "previous video", "play video", "pause video",
        "enter fullscreen", "exit fullscreen", "fullscreen", "captions", "subtitles",
        "turn on captions", "turn off captions", "audio track", "playback speed",
        "quality", "settings", "more options", "more actions", "action menu",
        "collapse", "collapse player", "close", "cancel", "ok", "comments", "comment",
        "top", "newest", "description", "video description", "show transcript",
        "transcript", "skip ad", "sponsored", "ad", "live", "premiere", "navigate up",
        "back", "notifications", "cast", "miniplayer", "expand miniplayer",
        "close miniplayer", "expand", "report", "not interested", "share video",
        "like this video", "dislike this video", "video player", "seek slider",
        "double tap to seek", "tap to show controls", "tap to hide controls",
        "hide controls", "show controls", "add to queue", "save to playlist",
        "saved to playlist", "add to watch later", "super thanks", "hype",
        "key moments", "chapters", "show chapters", "learn more", "visit advertiser",
        "install", "shop now", "auto-dubbed", "featured", "recommended",
        "more videos", "members only", "paid promotion", "more",
        "হোম", "শর্টস", "সাবস্ক্রিপশন", "আপনি", "লাইব্রেরি",
        "সাবস্ক্রাইব", "সাবস্ক্রাইব করা হয়েছে", "সাবস্ক্রাইবড",
        "লাইক", "ডিসলাইক", "পছন্দ", "অপছন্দ",
        "শেয়ার", "শেয়ার", "ডাউনলোড", "সেভ", "মন্তব্য", "রিমিক্স",
        "ভিডিও চালান", "ভিডিও পজ করুন", "পরবর্তী", "আগের", "ফুলস্ক্রিন",
        "সেটিংস", "ক্যাপশন", "বিবরণ"
    )

    private val UI_CHROME_PREFIXES = listOf(
        "go to channel", "action menu", "subscribed to ", "subscribe to ",
        "double tap ", "tap to ", "like this video", "dislike this video",
        "share this ", "save this ", "remix this ", "download this ",
        "ask about ", "seek to ", "video quality", "playback speed",
        "more from ", "published on ", "streamed live ", "premiered ",
        "watching now", "view all ", "add a comment", "reply to ",
        "paid promotion", "includes paid promotion", "captions turned",
        "sponsored –", "sponsored -", "sponsored ·", "sponsored •", "sponsored:",
        "ad ·", "ad •", "ad –", "বিজ্ঞাপন ·", "বিজ্ঞাপন –", "visit advertiser"
    )

    private val META_COUNT_REGEX = Regex(
        """^(?:(?:\d+(?:[.,]\d+)?\s*[kmb]?\s*(?:views?|likes?|subscribers?|subs|watching|comments?|hours?|hrs?|mins?|minutes?|days?|weeks?|months?|years?|sec|seconds?|s|lakh|crore|%|percent)?(?:\s+(?:ago|of))?)|(?:\d{1,2}:){1,2}\d{2}|[•·|/:-]|\.{2,}|…|\s)+$""",
        RegexOption.IGNORE_CASE
    )

    private val BANGLA_META_COUNT_REGEX = Regex(
        """^(?:[০-৯\d.,\s•·|:-]+|(?:ভিউ|লাইক|সাবস্ক্রাইবার|মন্তব্য|দিন|ঘণ্টা|ঘন্টা|মিনিট|সপ্তাহ|মাস|বছর|আগে|সেকেন্ড|দেখছেন|লাখ|কোটি|হাজার))+$"""
    )

    /** The buttons of the Bangla YouTube app: "X-এ সাবস্ক্রাইব করুন", "@X চ্যানেলে যান", "শেয়ার করুন". */
    private val BANGLA_BUTTON_REGEX = Regex(
        """^(?:সাবস্ক্রাইব|লাইক|ডিসলাইক|শে\S{1,3}র|ডাউনলোড|সেভ|রিমিক্স|রিপোর্ট)\s+(?:করুন|করা হ\S{1,3}েছে)[।.]?$""" +
            """|-এ সাবস্ক্রাইব করুন[।.]?$|^@?\S.{0,80}\sচ্যানেলে যান[।.]?$""" +
            """|^এই (?:ভিডিও|শর্ট)\S{0,3} (?:অন্য [\d,.০-৯]+|(?:লাইক|ডিসলাইক|শে\S{1,3}র|সেভ|রিমিক্স)(?:\s|$))"""
    )

    fun isBanglaButtonLabel(raw: String): Boolean = BANGLA_BUTTON_REGEX.containsMatchIn(raw.trim())

    fun hasStrongWatchPageIds(idsLower: List<String>): Boolean {
        val hasPlayer = idsLower.any {
            (it.contains("watch_player") && !it.contains("reel_watch") && !it.contains("shorts_watch")) ||
                it.contains("watch_while_time_bar")
        }
        val hasMetadataPanel = idsLower.any {
            it.contains("video_metadata") || it.contains("watch_panel") ||
                it.contains("watch_list") || it.contains("watch_next") ||
                it.contains("watch_while_time_bar")
        }
        return hasPlayer && hasMetadataPanel
    }

    fun isYouTubeShortsContext(uiContext: ScreenUiContext): Boolean {
        val ids = uiContext.viewIds.map { it.lowercase(Locale.ROOT) }
        // Regular Watch pages can contain a horizontal Shorts shelf or retain a cached Shorts fragment.
        if (hasStrongWatchPageIds(ids)) return false
        if (ids.any { id -> SHORTS_PLAYER_IDS.any { id.contains(it) } }) return true
        return ids.any { it.contains("reel_recycler") } && ids.none { id ->
            id.contains("watch_player") || id.contains("video_metadata") || id.contains("watch_panel") ||
                id.contains("search_edit_text") || id.contains("home_tab")
        }
    }

    fun isYouTubeWatchPlayer(uiContext: ScreenUiContext): Boolean {
        if (isYouTubeShortsContext(uiContext)) return false
        val ids = uiContext.viewIds.map { it.lowercase(Locale.ROOT) }
        val texts = uiContext.textsAndDescriptions.map { it.trim().lowercase(Locale.ROOT) }
        val hasExpandedWatchMetadata = ids.any {
            it.contains("video_metadata") || it.contains("watch_panel") ||
                it.contains("watch_while_time_bar") || it.contains("metadata_panel") ||
                it.contains("watch_next_feed") || it.contains("next_gen_watch") ||
                it.contains("slim_video_information")
        } || texts.any {
            it == "up next" || it == "autoplay" || it == "autoplay is on" ||
                it == "autoplay is off" || it == "show transcript" ||
                it == "enter fullscreen" || it == "exit fullscreen" ||
                it == "subscribe" || it == "subscribed" || it == "সাবস্ক্রাইব" ||
                it == "ভিডিও চালান" || it == "ভিডিও পজ করুন"
        }
        val hasHomeFeedTabs = texts.any { it == "home" || it == "হোম" } &&
            texts.any { it == "subscriptions" || it == "সাবস্ক্রিপশন" } &&
            texts.any {
                it == "shorts" || it == "you" || it == "library" ||
                    it == "শর্টস" || it == "আপনি" || it == "লাইব্রেরি"
            }
        // Avoid triggering on docked mini-players sitting over YouTube Home/Subscriptions browse feeds.
        if (hasHomeFeedTabs && !hasExpandedWatchMetadata) return false
        if (ids.any { id -> WATCH_PLAYER_IDS.any { id.contains(it) } }) {
            val isOnlyDockedMiniPlayer = ids.none {
                it.contains("video_metadata") || it.contains("watch_panel") || it.contains("watch_while_time_bar")
            } && hasHomeFeedTabs
            if (!isOnlyDockedMiniPlayer) return true
        }
        val hasPlayerControls = texts.any {
            it == "pause video" || it == "play video" || it == "enter fullscreen" ||
                it == "exit fullscreen" || it == "autoplay" || it == "up next" ||
                it == "show transcript" || it == "captions" ||
                it == "ভিডিও পজ করুন" || it == "ভিডিও চালান"
        }
        val hasVideoActions = texts.any {
            it.contains("like") || it.contains("লাইক") || it.contains("পছন্দ")
        } && texts.any {
            it.contains("share") || it.contains("subscribe") || it.contains("download") ||
                it.contains("সাবস্ক্রাইব") || it.contains("শেয়ার") || it.contains("শেয়ার")
        }
        return hasPlayerControls && hasVideoActions
    }

    fun isMeaningfulVideoText(raw: String): Boolean {
        val trimmed = raw.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        if (trimmed.length in 2..3) return lower in StudyVocabulary.SHORT_CODES ||
            lower in StudyVocabulary.STUDY_TOKENS || lower in StudyVocabulary.DISTRACTION_STRONG_TOKENS
        if (trimmed.length !in 4..220) return false
        if (lower in UI_CHROME_NOISE) return false
        if (UI_CHROME_PREFIXES.any { lower.startsWith(it) }) return false
        if (lower.contains(" · sponsored") || lower.contains(" • sponsored") ||
            lower.contains("sponsored · ") || lower.contains("sponsored • ")
        ) return false
        if (META_COUNT_REGEX.matches(trimmed)) return false
        if (BANGLA_META_COUNT_REGEX.matches(trimmed)) return false
        if (isBanglaButtonLabel(trimmed)) return false
        if (trimmed.startsWith("@") && !trimmed.contains(' ')) return false
        return true
    }

    fun isYouTubeSearchOrTypingActive(uiContext: ScreenUiContext): Boolean {
        if (uiContext.inputOrUrlTexts.any { it == "__ime_open__" || it == "__editing__" }) {
            return true
        }
        val ids = uiContext.viewIds.map { it.lowercase(Locale.ROOT) }
        if (ids.any {
                it.contains("search_edit_text") ||
                    it.contains("search_box") ||
                    it.contains("search_query") ||
                    it.contains("search_suggestion") ||
                    it.contains("search_type_to_search")
            }
        ) {
            return true
        }
        val texts = uiContext.textsAndDescriptions.map { it.trim().lowercase(Locale.ROOT) }
        return texts.any {
            it == "clear query" || it == "clear search" || it == "voice search"
        }
    }

    fun classifyYouTubeScreen(
        uiContext: ScreenUiContext,
        isShortsPlayer: Boolean = isYouTubeShortsContext(uiContext),
        watchTitleHints: List<String> = emptyList(),
        channelHint: String = "",
        hasHighConfidenceTitle: Boolean = watchTitleHints.isNotEmpty(),
        checkSafety: Boolean = true,
        captionHint: String = "",
        isSearchOrTyping: Boolean = false,
        pageLoaded: Boolean = false
    ): StudyContentDecision {
        if (isSearchOrTyping || isYouTubeSearchOrTypingActive(uiContext)) {
            return StudyContentDecision(verdict = ContentVerdict.NEUTRAL)
        }
        if (!isShortsPlayer && !isYouTubeWatchPlayer(uiContext)) {
            return StudyContentDecision(verdict = ContentVerdict.NEUTRAL)
        }

        // Screen text can include the previous search query, comments and recommendations.
        // Only the current player's metadata may grant a study exemption.
        val activeTitle = watchTitleHints.firstOrNull(::isMeaningfulVideoText)?.trim().orEmpty()
        if (!hasHighConfidenceTitle || activeTitle.isBlank()) {
            if (isShortsPlayer) {
                return StudyContentDecision(
                    verdict = ContentVerdict.SHORTS,
                    categoryLabel = "YouTube Shorts",
                    reason = "Could not identify a study topic for this Short.",
                    videoKey = UNTITLED_SHORT_KEY,
                    needsMetadataConfirmation = true
                )
            }
            return StudyContentDecision(verdict = ContentVerdict.NEUTRAL)
        }

        val cleanChannel = channelHint.trim()
        val caption = captionHint.trim().take(500)
        val titleKey = buildVideoKey(activeTitle, allowBlank = isShortsPlayer)
        val videoKey = when {
            !isShortsPlayer -> titleKey
            titleKey.isBlank() -> UNTITLED_SHORT_KEY
            else -> "shorts_$titleKey"
        }

        if (checkSafety) {
            val safeHit = listOf(activeTitle, caption, cleanChannel).filter { it.isNotBlank() }
                .distinct().firstNotNullOfOrNull(::findUnsafeHit)
            if (safeHit != null) {
                return StudyContentDecision(
                    verdict = ContentVerdict.HARMFUL,
                    categoryLabel = safeHit.category,
                    reason = "Detected ${safeHit.category} · \"${truncate(activeTitle)}\"",
                    videoKey = videoKey
                )
            }
        }

        val topic = classifyTopicText(
            titleForDisplay = activeTitle,
            fullText = caption,
            channelHint = cleanChannel,
            videoKey = videoKey,
            strictDefaultNonStudy = true
        ).copy(metadataArrived = pageLoaded || cleanChannel.isNotBlank() || caption.isNotBlank())
        if (!isShortsPlayer || topic.verdict == ContentVerdict.STUDY) return topic
        return topic.copy(
            verdict = ContentVerdict.SHORTS,
            categoryLabel = "YouTube Shorts",
            reason = topic.reason.ifBlank { "No study topic detected · \"${truncate(activeTitle)}\"" },
            videoKey = videoKey
        )
    }

    fun classifyTopicText(
        titleForDisplay: String,
        fullText: String = titleForDisplay,
        channelHint: String = "",
        videoKey: String = buildVideoKey(titleForDisplay),
        strictDefaultNonStudy: Boolean = true
    ): StudyContentDecision {
        val match = StudyTopicRecognizer.recognize(titleForDisplay, fullText, channelHint)
        val snippet = truncate(titleForDisplay)
        return when (match) {
            is StudyTopicRecognizer.Match.Study -> StudyContentDecision(
                verdict = ContentVerdict.STUDY,
                categoryLabel = "Study / Educational",
                reason = "Study content (${match.evidence}) · \"$snippet\"",
                videoKey = videoKey
            )
            is StudyTopicRecognizer.Match.Distraction -> {
                val category = formatDistractionCategory(match.hint)
                StudyContentDecision(
                    verdict = ContentVerdict.DISTRACTION,
                    categoryLabel = category,
                    reason = "Detected $category · \"$snippet\"",
                    videoKey = videoKey
                )
            }
            StudyTopicRecognizer.Match.Unknown -> if (strictDefaultNonStudy && titleForDisplay.isNotBlank()) {
                StudyContentDecision(
                    verdict = ContentVerdict.DISTRACTION,
                    categoryLabel = "Non-Study Video",
                    reason = "Not recognized as study content · \"$snippet\"",
                    videoKey = videoKey,
                    needsMetadataConfirmation = true
                )
            } else {
                StudyContentDecision(verdict = ContentVerdict.NEUTRAL, videoKey = videoKey)
            }
        }
    }

    private fun findUnsafeHit(text: String): SafeFilterMatch? {
        LocalizedSafeTextFilter.findMatch(text, allowContextual = true)?.let { return it }
        AdultContentClassifier.findBlockedTerm(text, allowContextualNsfw = true)?.let { term ->
            return SafeFilterMatch(matchedTerm = term, category = "Adult Content")
        }
        return null
    }

    const val UNTITLED_SHORT_KEY = "shorts_:untitled"

    private fun buildVideoKey(rawTitle: String, allowBlank: Boolean = false): String {
        val clean = LocalizedSafeTextFilter.normalizeForSafetyCheck(rawTitle)
            .replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), "_")
            .trim('_')
        // An emoji-only title still needs an identity, or its PIN unlock would never apply.
        if (clean.isBlank() && !allowBlank && rawTitle.isNotBlank()) return "title_${rawTitle.trim().hashCode()}"
        return clean.take(80)
    }

    private fun formatDistractionCategory(hint: String): String {
        val lower = hint.lowercase(Locale.ROOT)
        return when {
            lower in setOf("gameplay", "gaming", "gamer", "game", "games", "valorant", "pubg", "bgmi", "free fire", "ফ্রি ফায়ার", "ফ্রি ফায়ার", "পাবজি", "গেমপ্লে", "minecraft", "gta", "fifa", "efootball", "fortnite", "roblox", "esports") -> "Gaming"
            lower in setOf("vlog", "vlogs", "vlogger", "daily vlog", "travel vlog", "family vlog", "food vlog", "ব্লগ", "ভ্লগ", "ভ্রমণ ভ্লগ", "unboxing", "haul", "gossip") -> "Vlog / Lifestyle"
            lower in setOf("natok", "bangla natok", "new natok", "eid natok", "movie", "movies", "full movie", "new movie", "drama", "trailer", "teaser", "web series", "netflix", "cinema", "নাটক", "বাংলা নাটক", "নতুন নাটক", "ঈদ নাটক", "সিনেমা", "মুভি", "নতুন সিনেমা", "ফুল মুভি") -> "Movie / Drama"
            lower in setOf("song", "songs", "music", "music video", "official video", "official mv", "mv", "lyrics", "dj remix", "remix", "gaan", "gan", "bangla gaan", "গান", "বাংলা গান", "নতুন গান", "মিউজিক ভিডিও") -> "Music / Entertainment"
            lower in setOf("funny", "comedy", "prank", "pranks", "roast", "meme", "memes", "try not to laugh", "হাসির ভিডিও", "কমেডি", "ফানি", "প্র্যাংক", "রোস্ট") -> "Comedy / Entertainment"
            lower in setOf("highlights", "match highlights", "football highlights", "cricket highlights", "ipl", "bpl", "world cup", "khela", "খেলা", "হাইলাইটস", "cricket", "football", "goals") -> "Sports / Entertainment"
            lower == "exam or job notice" -> "Exam / Job News"
            else -> "Entertainment"
        }
    }

    private fun truncate(text: String, maxChars: Int = 64): String {
        val clean = text.replace(Regex("""\s+"""), " ").trim()
        return if (clean.length <= maxChars) clean else clean.take(maxChars - 1).trimEnd() + "…"
    }
}

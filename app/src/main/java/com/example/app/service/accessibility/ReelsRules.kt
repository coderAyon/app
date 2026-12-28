package com.example.app.service.accessibility

import com.example.app.domain.model.SocialApp

/**
 * Extra signs of a Reel, read from the server. They only add to the built-in detection, so a change in
 * Facebook's or Instagram's screens can be answered without an app update. No rules means no difference.
 *
 * All values are plain lowercase text, never patterns, so a typing mistake cannot slow the phone down.
 */
internal data class ReelsRules(private val apps: Map<SocialApp, AppRules> = emptyMap()) {

    data class AppRules(
        /** Part of a view id that exists only in the full-screen player. */
        val playerIds: List<String> = emptyList(),
        /** Texts that together identify the full-screen player; one matching line is enough. */
        val playerTexts: List<List<String>> = emptyList(),
        /** Signs that a screen is not the player. These win over everything else. */
        val notPlayerIds: List<String> = emptyList(),
        val notPlayerTexts: List<String> = emptyList(),
        /** Part of a view id on a Reel card inside the normal feed. */
        val feedIds: List<String> = emptyList(),
        /** Whole words or short phrases on such a card, for example "reels". */
        val feedMarks: Set<String> = emptySet()
    )

    /** True or false when a rule decides about this screen, null when the built-in detection should. */
    fun isPlayer(app: SocialApp, uiContext: ScreenUiContext): Boolean? {
        val rules = apps[app] ?: return null
        val ids = uiContext.viewIds.map { it.lowercase() }
        val texts = uiContext.textsAndDescriptions.map { it.lowercase() }
        if (rules.notPlayerIds.any { part -> ids.any { part in it } }) return false
        if (rules.notPlayerTexts.any { it in texts }) return false
        if (rules.playerIds.any { part -> ids.any { part in it } }) return true
        if (rules.playerTexts.any { line -> line.all { part -> texts.any { part in it } } }) return true
        return null
    }

    fun isFeedReelId(app: SocialApp?, viewId: String): Boolean {
        val parts = apps[app]?.feedIds ?: return false
        if (parts.isEmpty()) return false
        val id = viewId.lowercase()
        return parts.any { it in id }
    }

    fun isFeedMark(app: SocialApp?, text: String): Boolean {
        val marks = apps[app]?.feedMarks ?: return false
        return marks.isNotEmpty() && text.length in MIN_LENGTH..400 &&
            text.split(FeedReelFinder.markSeparators).any { it.trim().lowercase() in marks }
    }

    companion object {
        /** The rules in use. Replaced as a whole when newer ones arrive. */
        @Volatile
        var current = ReelsRules()

        private const val MIN_LENGTH = 3
        private const val MAX_LENGTH = 80
        private const val MAX_ENTRIES = 40

        /**
         * Reads the server document: one map per app ("facebook", "instagram", ...) with lists of text.
         * In "playerTexts" the parts of one line are separated by "+". Anything unreadable is skipped.
         */
        fun parse(document: Map<String, Any?>): ReelsRules = ReelsRules(
            SocialApp.entries.mapNotNull { app ->
                val fields = document[app.name.lowercase()] as? Map<*, *> ?: return@mapNotNull null
                fun list(name: String): List<String> = (fields[name] as? List<*>).orEmpty()
                    .filterIsInstance<String>()
                    .map { it.trim().lowercase() }
                    .filter { it.length in MIN_LENGTH..MAX_LENGTH }
                    .distinct()
                    .take(MAX_ENTRIES)
                app to AppRules(
                    playerIds = list("playerIds"),
                    playerTexts = list("playerTexts").map { line -> line.split('+').map(String::trim) }
                        .filter { line -> line.all { it.length >= MIN_LENGTH } },
                    notPlayerIds = list("notPlayerIds"),
                    notPlayerTexts = list("notPlayerTexts"),
                    feedIds = list("feedIds"),
                    feedMarks = list("feedMarks").toSet()
                )
            }.toMap()
        )
    }
}

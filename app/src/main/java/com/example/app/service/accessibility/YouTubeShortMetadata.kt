package com.example.app.service.accessibility

import com.example.app.domain.model.StudyContentClassifier

/** Resolves the visible Short's caption separately from the watch page's upper title area. */
internal class YouTubeShortMetadata(private val width: Int, private val height: Int) {
    private var bestTitle = ""
    val title: String
        get() = if (bestPriority == UNNAMED_AREA) unnamedCaption() else bestTitle
    var channel = ""
        private set
    private val descriptions = linkedSetOf<String>()
    val caption: String
        get() = descriptions.filterNot { it == title }.joinToString(" ").take(500)
    private var bestPriority = 0
    private var channelTop = -1
    private val unnamed = mutableListOf<Pair<Int, String>>()

    /**
     * YouTube gives these labels no ids. The caption is the first line under the channel name.
     * The sound's name is further down and often longer, and says nothing about the video.
     */
    private fun unnamedCaption(): String {
        val lines = unnamed.filter { channelTop >= 0 && it.first >= channelTop }
        if (lines.isEmpty()) return bestTitle
        val firstLine = lines.minOf { it.first }
        return lines.filter { it.first == firstLine }.maxBy { it.second.length }.second
    }

    fun consider(
        id: String, text: String?, description: String?,
        left: Int, top: Int, right: Int, bottom: Int
    ) {
        // Adjacent pages may still be attached while the user swipes.
        if (left >= right || top >= bottom || (left + right) / 2 !in 0 until width ||
            (top + bottom) / 2 !in 0 until height
        ) return
        val isCaption = id.contains("title") || id.contains("description") || id.contains("caption")
        if (id.contains("search") || id.contains("comment") || id.contains("sound") ||
            id.contains("audio") || id.contains("music") || (!isCaption && id.contains("button"))
        ) return

        val label = text ?: description ?: return
        // The picture next to the channel's name: "Go to channel @name", worded anew in every language.
        val pictured = handle.find(label)?.value
        if (id.isBlank() && text == null && pictured != null && top > height * 0.45f &&
            left <= width * 0.30f && right - left < width * 0.15f
        ) {
            channel = pictured
            channelTop = maxOf(channelTop, top)
            return
        }
        if (id.contains("channel_name") || id.contains("byline") ||
            (label.startsWith("@") && !label.contains(' ') && top > height * 0.45f) ||
            label.startsWith("Go to channel ", ignoreCase = true)
        ) {
            val name = if (label.startsWith("Go to channel ", ignoreCase = true)) {
                label.drop("Go to channel ".length).trim()
            } else label
            if (name.length in 2..80) {
                channel = name
                channelTop = maxOf(channelTop, top)
            }
            return
        }

        // With no sound label under it the caption sits just above the bottom tabs. It is indented and
        // spans most of the screen; the tabs are narrow and the seek bar starts at the edge.
        val lowCaption = top < height * 0.98f && left > 0 && right - left >= width * 0.5f
        val captionArea = top >= height * 0.50f && left <= width * 0.30f && (top < height * 0.94f || lowCaption)
        val shortField = id.contains("reel_") || id.contains("shorts_")
        val priority = when {
            isCaption && shortField && id.contains("title") -> 5
            isCaption && shortField -> 4
            isCaption && captionArea -> 3
            captionArea -> UNNAMED_AREA
            id.endsWith("reel_player_overlay") || id.endsWith("reel_player_header") ||
                id.endsWith("reel_player_page_container") || id.endsWith("reel_watch_player") -> 1
            else -> return
        }
        if (!isCaption && priority < bestPriority) return
        val labels = listOfNotNull(text, description).filter {
            StudyContentClassifier.isMeaningfulVideoText(it.take(220)) &&
                !it.startsWith("Original sound", ignoreCase = true) &&
                !shopItem.containsMatchIn(it) &&
                (isCaption || !it.startsWith("Search ", ignoreCase = true))
        }
        val candidate = labels.firstOrNull()?.take(220) ?: return
        // Only explicit metadata fields can supplement the title. A longer unrelated
        // accessibility label from the lower half of the screen must not affect it.
        if (isCaption && shortField && descriptions.size < 4) {
            labels.forEach { descriptions.add(it.take(500)) }
        }
        if (priority < bestPriority) return
        if (priority == UNNAMED_AREA) unnamed += top to candidate
        if (priority > bestPriority || candidate.length > bestTitle.length) {
            bestTitle = candidate
            bestPriority = priority
        }
    }

    private companion object {
        const val UNNAMED_AREA = 2
        val handle = Regex("""@[^\s@]{2,60}""")
        /** A product offered with the Short: "Cricket Bat, BDT 826.03 , from Flipkart". */
        val shopItem = Regex(""",\s*\S{1,4}\s?[\d.,]+\s*,\s*from\s""")
    }
}

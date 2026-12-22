package com.example.app.service.accessibility

import com.example.app.domain.model.StudyContentClassifier

/** Resolves the visible Short's caption separately from the watch page's upper title area. */
internal class YouTubeShortMetadata(private val width: Int, private val height: Int) {
    var title = ""
        private set
    var channel = ""
        private set
    private val descriptions = linkedSetOf<String>()
    val caption: String
        get() = descriptions.filterNot { it == title }.joinToString(" ").take(500)
    private var bestPriority = 0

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
        if (id.contains("channel_name") || id.contains("byline") ||
            (label.startsWith("@") && !label.contains(' ') && top > height * 0.45f) ||
            label.startsWith("Go to channel ", ignoreCase = true)
        ) {
            val name = if (label.startsWith("Go to channel ", ignoreCase = true)) {
                label.drop("Go to channel ".length).trim()
            } else label
            if (name.length in 2..80) channel = name
            return
        }

        val captionArea = top >= height * 0.50f && top < height * 0.94f && left <= width * 0.30f
        val shortField = id.contains("reel_") || id.contains("shorts_")
        val priority = when {
            isCaption && shortField && id.contains("title") -> 5
            isCaption && shortField -> 4
            isCaption && captionArea -> 3
            captionArea -> 2
            id.endsWith("reel_player_overlay") || id.endsWith("reel_player_header") ||
                id.endsWith("reel_player_page_container") || id.endsWith("reel_watch_player") -> 1
            else -> return
        }
        if (!isCaption && priority < bestPriority) return
        val labels = listOfNotNull(text, description).filter {
            StudyContentClassifier.isMeaningfulVideoText(it.take(220)) &&
                !it.startsWith("Original sound", ignoreCase = true) &&
                (isCaption || !it.startsWith("Search ", ignoreCase = true))
        }
        val candidate = labels.firstOrNull()?.take(220) ?: return
        // Only explicit metadata fields can supplement the title. A longer unrelated
        // accessibility label from the lower half of the screen must not affect it.
        if (isCaption && shortField && descriptions.size < 4) {
            labels.forEach { descriptions.add(it.take(500)) }
        }
        if (priority < bestPriority) return
        if (priority > bestPriority || candidate.length > title.length) {
            title = candidate
            bestPriority = priority
        }
    }
}

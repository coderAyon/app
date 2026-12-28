package com.example.app.domain.model

import java.text.Normalizer
import java.util.Locale

/**
 * Splits a title into the word pieces the language model was trained on: for each word, the
 * sequence of known pieces with the highest total score.
 */
internal class StudyTitleTokenizer(private val pieces: HashMap<String, Int>, private val scores: FloatArray) {
    private val longestPiece = pieces.keys.maxOf { it.length }
    private val unknownScore = scores.min() - 10f

    fun encode(title: String, channel: String): IntArray {
        val out = ArrayList<Int>(MAX_TITLE_PIECES + MAX_CHANNEL_PIECES + 4)
        out += START
        out += pieces(title.firstCodePoints(300)).take(MAX_TITLE_PIECES)
        out += END
        out += END
        out += pieces(channel.firstCodePoints(60)).take(MAX_CHANNEL_PIECES)
        out += END
        return out.toIntArray()
    }

    internal fun pieces(raw: String): List<Int> {
        val out = ArrayList<Int>()
        for (word in normalize(raw).split(' ')) if (word.isNotEmpty()) split("$WORD_START$word", out)
        return out
    }

    private fun split(word: String, out: MutableList<Int>) {
        val best = FloatArray(word.length + 1) { Float.NEGATIVE_INFINITY }
        val from = IntArray(word.length + 1)
        val id = IntArray(word.length + 1)
        best[0] = 0f
        var start = 0
        while (start < word.length) {
            val step = Character.charCount(word.codePointAt(start))
            var stepKnown = false
            for (end in start + step..minOf(word.length, start + longestPiece)) {
                val piece = pieces[word.substring(start, end)] ?: continue
                if (end == start + step) stepKnown = true
                val score = best[start] + scores[piece]
                if (score > best[end]) {
                    best[end] = score
                    from[end] = start
                    id[end] = piece
                }
            }
            val unknown = best[start] + unknownScore
            if (!stepKnown && unknown > best[start + step]) {
                best[start + step] = unknown
                from[start + step] = start
                id[start + step] = UNKNOWN
            }
            start += step
        }
        val reversed = ArrayList<Int>()
        var end = word.length
        while (end > 0) {
            // Unknown characters next to each other count as one piece.
            if (id[end] != UNKNOWN || reversed.lastOrNull() != UNKNOWN) reversed += id[end]
            end = from[end]
        }
        out += reversed.asReversed()
    }

    private fun String.firstCodePoints(count: Int): String =
        if (length <= count || codePointCount(0, length) <= count) this else substring(0, offsetByCodePoints(0, count))

    companion object {
        private const val START = 0
        private const val END = 2
        private const val UNKNOWN = 3
        private const val WORD_START = '\u2581'
        const val MAX_TITLE_PIECES = 48
        const val MAX_CHANNEL_PIECES = 12
        private val url = Regex("""(?:https?://|www\.)\S+""", RegexOption.IGNORE_CASE)

        fun normalize(raw: String): String {
            val text = Normalizer.normalize(url.replace(raw, " "), Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            val out = StringBuilder(text.length)
            var index = 0
            while (index < text.length) {
                val code = text.codePointAt(index)
                index += Character.charCount(code)
                // Emoji style and skin tone marks.
                if (code in 0xFE00..0xFE0F || code == 0x20E3 || code in 0x1F3FB..0x1F3FF) continue
                when (Character.getType(code).toByte()) {
                    Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED -> Unit
                    Character.CONTROL, Character.SPACE_SEPARATOR,
                    Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> out.append(' ')
                    else -> out.appendCodePoint(code)
                }
            }
            return out.toString()
        }
    }
}

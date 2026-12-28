package com.example.app.domain.model

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Judges a whole title and its channel, so a single study word ("Hydraulic Press vs Cars", "NEET
 * motivation status") does not decide on its own. Two models trained on the same real video titles
 * are added up: [StudyLanguageModel], which understands wording, and a list of word weights, which
 * is good at exact terms. Both run on the phone; no title is sent anywhere.
 *
 * In the second one each word, word pair and group of 3 to 5 letters is hashed to one weight in
 * study_model.bin.
 */
internal object StudyTitleModel {
    private const val BITS = 15
    private const val RESOURCE = "/study_model.bin"
    private const val HEADER = 8
    private const val LANGUAGE_RESOURCE = "/study_language_model.bin"
    private const val WORD_WEIGHT = 0.3f
    private const val CACHED_TITLES = 128
    private const val CLEAR_SCORE = 4f

    private class Weights(val values: ByteArray, val scale: Float, val bias: Float)

    private val url = Regex("""(?:https?://|www\.)\S+""", RegexOption.IGNORE_CASE)

    private val weights: Weights? by lazy {
        runCatching {
            val bytes = StudyTitleModel::class.java.getResourceAsStream(RESOURCE)!!.use { it.readBytes() }
            require(bytes.size == HEADER + (1 shl BITS))
            val header = java.nio.ByteBuffer.wrap(bytes, 0, HEADER)
            Weights(bytes.copyOfRange(HEADER, bytes.size), header.float, header.float)
        }.getOrNull()
    }

    private val languageModel: StudyLanguageModel? by lazy {
        runCatching {
            StudyLanguageModel.load(StudyTitleModel::class.java.getResourceAsStream(LANGUAGE_RESOURCE)!!)
        }.getOrNull()
    }

    // The same title is judged again on every screen change while its video plays.
    private val cache = object : LinkedHashMap<Pair<String, String>, Float>(CACHED_TITLES * 2, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Pair<String, String>, Float>) = size > CACHED_TITLES
    }

    // Two checks of one new title at the same time would both do the full work.
    private val running = Any()

    /** Loads the models ahead of the first video. Slow the first time: call it off the main thread. */
    fun prepare() {
        score("prepare", "")
    }

    /** Above 0: more likely a lesson. Below 0: more likely something else. Null when unavailable. */
    fun score(title: String, channel: String): Float? {
        val key = title to channel
        synchronized(cache) { cache[key] }?.let { return it }
        return synchronized(running) { synchronized(cache) { cache[key] } ?: judge(title, channel, key) }
    }

    private fun judge(title: String, channel: String, key: Pair<String, String>): Float? {
        val words = wordScore(title, channel)
        // The channel often arrives a moment after the title. In 859 titles this clear it never
        // changed the answer, so the slow model is not run again for it.
        val titleOnly = if (channel.isBlank()) null else synchronized(cache) { cache[title to ""] }
        if (titleOnly != null && abs(titleOnly) >= CLEAR_SCORE) {
            val score = titleOnly + WORD_WEIGHT * ((words ?: 0f) - (wordScore(title, "") ?: 0f))
            synchronized(cache) { cache[key] = score }
            return score
        }
        val language = languageModel?.let { model -> StudyMath.urgently { model.score(title, channel) } }
        val score = if (language == null) words else language + WORD_WEIGHT * (words ?: 0f)
        if (score != null) synchronized(cache) { cache[key] = score }
        return score
    }

    internal fun wordScore(title: String, channel: String): Float? {
        val model = weights ?: return null
        val features = features(title, channel)
        if (features.isEmpty()) return null
        var sum = 0
        for (feature in features) sum += model.values[feature]
        return sum * model.scale / sqrt(features.size.toFloat()) + model.bias
    }

    internal fun features(title: String, channel: String): Set<Int> {
        val out = HashSet<Int>()
        val words = words(title.take(300))
        for (word in words) {
            out += hash("w$word")
            val padded = "<$word>".toCodePoints()
            for (size in 3..5) {
                for (start in 0..padded.size - size) out += hash("g" + String(padded, start, size))
            }
        }
        for (i in 1 until words.size) out += hash("b${words[i - 1]} ${words[i]}")
        for (word in words(channel.take(100))) out += hash("c$word")
        return out
    }

    private fun words(raw: String): List<String> {
        val text = Normalizer.normalize(url.replace(raw, " "), Normalizer.Form.NFKC).lowercase(java.util.Locale.ROOT)
        val clean = StringBuilder(text.length)
        for (code in text.toCodePoints()) {
            if (code == 0x09BC || code in 0xFE00..0xFE0F || code == 0x20E3) continue
            when (Character.getType(code).toByte()) {
                Character.FORMAT -> Unit
                Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER,
                Character.MODIFIER_LETTER, Character.OTHER_LETTER, Character.NON_SPACING_MARK,
                Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK -> clean.appendCodePoint(code)
                // The number itself says little; that there is one matters ("chapter 0").
                Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER ->
                    if (clean.lastOrNull() != '0') clean.append('0')
                else -> clean.append(' ')
            }
        }
        return clean.split(' ').filter { it.isNotEmpty() }
    }

    private fun String.toCodePoints(): IntArray {
        val out = IntArray(codePointCount(0, length))
        var index = 0
        for (i in out.indices) {
            out[i] = codePointAt(index)
            index += Character.charCount(out[i])
        }
        return out
    }

    private fun hash(text: String): Int {
        var hash = 0x811c9dc5.toInt()
        for (char in text) hash = (hash xor char.code) * 0x01000193
        return (hash xor (hash ushr 15)) and ((1 shl BITS) - 1)
    }
}

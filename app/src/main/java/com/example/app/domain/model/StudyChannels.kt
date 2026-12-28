package com.example.app.domain.model

import java.nio.ByteBuffer

/**
 * What thousands of YouTube channels usually post, measured on about fifty recent titles of each.
 * "How strong is foil?" from a prank channel is not a lesson, however much it sounds like one.
 *
 * study_channels.bin holds a sorted hash of each channel's name and @handle and what to add to the
 * title's score, in tenths. A channel that is not in the list changes nothing.
 */
internal object StudyChannels {
    private const val RESOURCE = "/study_channels.bin"
    private const val SHORTEST_NAME = 4

    private class Table(val keys: IntArray, val adjustments: ByteArray)

    private val table: Table? by lazy {
        runCatching {
            val bytes = StudyChannels::class.java.getResourceAsStream(RESOURCE)!!.use { it.readBytes() }
            val data = ByteBuffer.wrap(bytes)
            val keys = IntArray(data.int) { data.int }
            Table(keys, ByteArray(keys.size).also(data::get))
        }.getOrNull()
    }

    fun adjustment(channel: String): Float {
        val key = key(channel) ?: return 0f
        val known = table ?: return 0f
        val index = known.keys.binarySearch(hash(key))
        return if (index < 0) 0f else known.adjustments[index] / 10f
    }

    /** Names are compared by their letters and digits only; a handle keeps its "@". */
    internal fun key(channel: String): String? {
        val isHandle = channel.trimStart().startsWith("@")
        val letters = buildString {
            for (char in channel.lowercase(java.util.Locale.ROOT)) if (char.isLetterOrDigit()) append(char)
        }
        if (letters.length < SHORTEST_NAME) return null
        return if (isHandle) "@$letters" else letters
    }

    internal fun hash(text: String): Int {
        var hash = 0x811c9dc5.toInt()
        for (char in text) hash = (hash xor char.code) * 0x01000193
        return hash xor (hash ushr 15)
    }
}

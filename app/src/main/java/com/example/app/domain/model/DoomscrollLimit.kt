package com.example.app.domain.model

object DoomscrollLimit {
    const val DEFAULT = 20
    val range = 1..500

    fun fromStored(value: Long?): Int = value
        ?.takeIf { it in range.first.toLong()..range.last.toLong() }
        ?.toInt() ?: DEFAULT
}

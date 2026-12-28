package com.example.app.domain.model

/**
 * Keeps the last [capacity] answers of a check that depends only on its input. The same title is
 * checked again on every screen change while its video plays.
 */
internal class RecentResults<K : Any, V : Any>(private val capacity: Int = 96) {
    private val none = Any()

    private val results = object : LinkedHashMap<K, Any>(capacity * 2, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<K, Any>) = size > capacity
    }

    /** The remembered answer for [key], "nothing found" included, or that of [check]. */
    fun getOrCheck(key: K, check: () -> V?): V? {
        val known = synchronized(results) { results[key] }
        if (known != null) {
            @Suppress("UNCHECKED_CAST")
            return if (known === none) null else known as V
        }
        return check().also { found -> synchronized(results) { results[key] = found ?: none } }
    }
}

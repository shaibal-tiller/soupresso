package com.soupresso.cashregister.data.cache

import java.util.concurrent.ConcurrentHashMap

object AppCache {
    // TTL constants (ms)
    const val TTL_HOT    =  1 * 60_000L  //  1 min  — entry list, today's data
    const val TTL_WARM   =  5 * 60_000L  //  5 min  — dashboard, cash, investments
    const val TTL_COOL   = 10 * 60_000L  // 10 min  — expenses, history
    const val TTL_COLD   = 15 * 60_000L  // 15 min  — products, bazar items (rarely change)

    private data class Entry<T>(val data: T, val ts: Long)
    private val store = ConcurrentHashMap<String, Entry<*>>()

    /** Returns cached value only if still within TTL, null otherwise. */
    @Suppress("UNCHECKED_CAST")
    fun <T> get(key: String, ttlMs: Long = TTL_WARM): T? {
        val e = store[key] as? Entry<T> ?: return null
        return if (System.currentTimeMillis() - e.ts < ttlMs) e.data else null
    }

    /** Returns cached value regardless of TTL (stale-while-revalidate). */
    @Suppress("UNCHECKED_CAST")
    fun <T> getStale(key: String): T? = (store[key] as? Entry<T>)?.data

    fun <T : Any> put(key: String, data: T) {
        store[key] = Entry(data, System.currentTimeMillis())
    }

    fun invalidate(key: String) { store.remove(key) }
    fun invalidatePrefix(prefix: String) {
        store.keys.filter { it.startsWith(prefix) }.forEach { store.remove(it) }
    }
    fun clear() { store.clear() }
}

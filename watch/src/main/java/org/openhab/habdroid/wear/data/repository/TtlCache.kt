package org.openhab.habdroid.wear.data.repository

import java.util.concurrent.ConcurrentHashMap

/**
 * Small in-memory cache whose entries expire [ttlMillis] after they were stored.
 * [clock] is injectable so tests can use virtual time.
 */
class TtlCache<K : Any, V : Any>(
    private val ttlMillis: Long,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private class Entry<V>(val value: V, val storedAt: Long)

    private val entries = ConcurrentHashMap<K, Entry<V>>()

    fun get(key: K): V? {
        val entry = entries[key] ?: return null
        if (clock() - entry.storedAt >= ttlMillis) {
            entries.remove(key, entry)
            return null
        }
        return entry.value
    }

    fun put(key: K, value: V) {
        entries[key] = Entry(value, clock())
    }

    fun remove(key: K) {
        entries.remove(key)
    }

    fun clear() {
        entries.clear()
    }
}

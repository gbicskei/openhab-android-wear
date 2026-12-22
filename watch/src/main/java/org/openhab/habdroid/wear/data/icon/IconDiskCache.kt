package org.openhab.habdroid.wear.data.icon

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.openhab.habdroid.wear.util.AppLog
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Small LRU file cache for tile icons (`cacheDir/tile_icons/`), shared by the raw icon bytes
 * ([IconResolver], namespace `raw`) and the composited WebP icons ([IconCompositor], namespace
 * `comp`). A cold tile open then makes no icon network calls, and a theme change can re-composite
 * from the raw bytes without the network.
 *
 * Total size is capped at [maxBytes]; the oldest files by last-modified time are evicted first.
 * A read refreshes the file's mtime, so the order is least-recently-used. Failures are logged and
 * treated as cache misses: the cache must never break rendering.
 */
@Singleton
class IconDiskCache(private val dir: File, private val maxBytes: Long) {

    @Inject
    constructor(@ApplicationContext context: Context) :
        this(File(context.cacheDir, "tile_icons"), DEFAULT_MAX_BYTES)

    companion object {
        private const val TAG = "IconDiskCache"
        /** ~2 MB for raw and composited icons together */
        const val DEFAULT_MAX_BYTES = 2L * 1024 * 1024
    }

    private val lock = Any()

    fun get(namespace: String, key: String): ByteArray? = synchronized(lock) {
        try {
            val file = fileFor(namespace, key)
            if (!file.isFile) return null
            val bytes = file.readBytes()
            file.setLastModified(System.currentTimeMillis())
            bytes.takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            AppLog.w(TAG, "get failed: ${e.message}")
            null
        }
    }

    fun put(namespace: String, key: String, bytes: ByteArray) {
        if (bytes.isEmpty() || bytes.size > maxBytes) return
        synchronized(lock) {
            try {
                dir.mkdirs()
                val target = fileFor(namespace, key)
                val tmp = File(dir, target.name + ".tmp")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(target)) {
                    target.delete()
                    tmp.renameTo(target)
                }
                trim()
            } catch (e: Exception) {
                AppLog.w(TAG, "put failed: ${e.message}")
            }
        }
    }

    /** Removes every cached icon (reload). */
    fun clear() = synchronized(lock) {
        dir.listFiles()?.forEach { it.delete() }
    }

    /** Total size of all cached files in bytes. */
    fun sizeBytes(): Long = synchronized(lock) { dir.listFiles()?.sumOf { it.length() } ?: 0L }

    private fun trim() {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes) break
            total -= file.length()
            file.delete()
        }
    }

    private fun fileFor(namespace: String, key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return File(dir, "${namespace}_$hex")
    }
}

package org.openhab.habdroid.wear.data.icon

import android.util.LruCache
import org.openhab.habdroid.wear.util.AppLog
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Resolves icon references to raw bytes (SVG or PNG).
 *
 * Supports multiple icon sources via prefix syntax:
 * - No prefix or "oh:" → openHAB classic icons from the server
 * - "iconify:{set}:{name}" → Iconify API (e.g., iconify:mdi:lightbulb)
 * - "material:{name}" → Google Material Symbols
 *
 * openHAB icons are fetched via the main OkHttpClient (which includes AuthInterceptor),
 * using the placeholder URL pattern so ServerSelector routes them to the correct server.
 *
 * Third-party icons (Iconify, Material) use a plain client without auth headers.
 *
 * Raw bytes are cached in an LRU memory cache keyed by the full icon reference, and on disk
 * ([IconDiskCache]) so a cold start makes no icon network calls.
 */
@Singleton
class IconResolver @Inject constructor(
    private val okHttpClient: OkHttpClient,
    @Named("plainClient") private val plainClient: OkHttpClient,
    private val diskCache: IconDiskCache
) {
    companion object {
        private const val TAG = "IconResolver"
        private const val DISK_NAMESPACE = "raw"
        private const val CACHE_SIZE = 100 // max cached icon byte arrays
        private const val PLACEHOLDER_BASE = "https://placeholder.openhab.org"
        private const val ICONIFY_BASE = "https://api.iconify.design"
        private const val MATERIAL_BASE = "https://fonts.gstatic.com/s/i/short-term/release/materialsymbolsoutlined"
    }

    /** LRU cache for raw icon bytes, keyed by icon reference string */
    private val cache = LruCache<String, ByteArray>(CACHE_SIZE)

    /** Failed fetches (404 permanent, others 2 min) so retries make no network call. */
    private val negativeCache = IconNegativeCache()

    /** Forget cached failures (tile enter, reload). */
    fun clearNegativeCache() = negativeCache.clear()

    /**
     * Resolves an icon reference to raw bytes.
     * Returns null if fetch fails or icon is not found.
     *
     * @param iconRef The icon reference (e.g., "light", "oh:light", "iconify:mdi:lightbulb", "material:lock")
     * @param state The item state (used for openHAB dynamic icons, e.g., "ON", "OFF", "50")
     */
    suspend fun resolve(iconRef: String, state: String): ByteArray? {
        // For openHAB icons, cache key includes state (dynamic icon selection)
        val source = parseSource(iconRef)
        val cacheKey = if (source is IconSource.OpenHab) "${iconRef}_${state}" else iconRef

        // Check cache
        cache.get(cacheKey)?.let { if (it.isNotEmpty()) return it else cache.remove(cacheKey) }

        diskCache.get(DISK_NAMESPACE, cacheKey)?.let {
            cache.put(cacheKey, it)
            return it
        }
        if (negativeCache.isBlocked(cacheKey)) return fallbackFor(source, iconRef, state)

        // Fetch
        val url = buildUrl(source, state)
        val client = when (source) {
            is IconSource.OpenHab -> okHttpClient  // Goes through AuthInterceptor → ServerSelector
            is IconSource.Iconify, is IconSource.Material -> plainClient  // No auth needed
        }
        var result = fetchBytes(url, client)
        if ((result.bytes == null || result.bytes.isEmpty()) && source is IconSource.Material) {
            // Iconify is the picker's source; gstatic only serves the plain outlined style (older configs)
            result = fetchBytes(buildMaterialFallbackUrl(source), client)
        }
        val bytes = result.bytes

        if (bytes != null && bytes.isNotEmpty()) {
            cache.put(cacheKey, bytes)
            diskCache.put(DISK_NAMESPACE, cacheKey, bytes)
            return bytes
        }
        negativeCache.recordFailure(cacheKey, result.httpCode)

        return fallbackFor(source, iconRef, state)
    }

    private fun fallbackFor(source: IconSource, iconRef: String, state: String): ByteArray? {
        // Fallback for openHAB icons: try any previously cached state
        if (source is IconSource.OpenHab) {
            val snapshot = cache.snapshot()
            val fallback = snapshot.keys.firstOrNull { it.startsWith("${iconRef}_") }
            if (fallback != null) {
                AppLog.d(TAG, "Icon fallback: using cached '$fallback' for state '$state'")
                return cache.get(fallback)
            }
        }

        return null
    }

    /**
     * Detects if the raw bytes are SVG or PNG.
     */
    fun detectFormat(bytes: ByteArray): IconFormat {
        if (bytes.size < 4) return IconFormat.UNKNOWN
        // PNG magic: 89 50 4E 47
        if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        ) {
            return IconFormat.PNG
        }
        // SVG: starts with '<svg', '<?xml', or namespace-prefixed like '<ns0:svg'
        val start = String(bytes.take(100).toByteArray(), Charsets.UTF_8).trimStart()
        if (start.startsWith("<svg") || start.startsWith("<?xml") ||
            start.matches(Regex("^<[a-zA-Z][a-zA-Z0-9]*:svg[\\s>].*", RegexOption.DOT_MATCHES_ALL))
        ) {
            return IconFormat.SVG
        }
        return IconFormat.UNKNOWN
    }

    private fun parseSource(iconRef: String): IconSource {
        return when {
            iconRef.startsWith("iconify:") -> {
                // Format: iconify:{set}:{name}
                val parts = iconRef.removePrefix("iconify:").split(":", limit = 2)
                if (parts.size == 2) IconSource.Iconify(set = parts[0], name = parts[1])
                else IconSource.OpenHab(name = iconRef)
            }
            iconRef.startsWith("material:") -> {
                val name = iconRef.removePrefix("material:")
                IconSource.Material(name = name)
            }
            iconRef.startsWith("oh:") -> {
                val name = iconRef.removePrefix("oh:")
                IconSource.OpenHab(name = name)
            }
            else -> {
                // No prefix — default to openHAB classic
                IconSource.OpenHab(name = iconRef)
            }
        }
    }

    private fun buildUrl(source: IconSource, state: String): String {
        return when (source) {
            is IconSource.OpenHab -> {
                // Use placeholder base — AuthInterceptor will replace with the active server URL
                "$PLACEHOLDER_BASE/icon/${source.name}?format=svg&state=$state"
            }
            is IconSource.Iconify -> {
                "$ICONIFY_BASE/${source.set}/${source.name}.svg"
            }
            is IconSource.Material -> {
                // Same source as the phone picker, so style suffixes (-outline, -rounded, -sharp) resolve
                "$ICONIFY_BASE/material-symbols/${source.name.replace("_", "-")}.svg"
            }
        }
    }

    private class FetchResult(val bytes: ByteArray?, val httpCode: Int?)

    private fun buildMaterialFallbackUrl(source: IconSource.Material): String {
        val gstaticName = source.name.replace("-", "_")
        return "$MATERIAL_BASE/$gstaticName/default/48px.svg"
    }

    private fun fetchBytes(url: String, client: OkHttpClient): FetchResult {
        return try {
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    FetchResult(response.body?.bytes(), null)
                } else {
                    AppLog.w(TAG, "Icon fetch failed: $url → ${response.code}")
                    FetchResult(null, response.code)
                }
            }
        } catch (e: Exception) {
            AppLog.e(TAG, "Icon fetch error: $url", e)
            FetchResult(null, null)
        }
    }
}

/** Parsed icon source */
sealed interface IconSource {
    data class OpenHab(val name: String) : IconSource
    data class Iconify(val set: String, val name: String) : IconSource
    data class Material(val name: String) : IconSource
}

/** Detected image format */
enum class IconFormat {
    SVG,
    PNG,
    UNKNOWN
}

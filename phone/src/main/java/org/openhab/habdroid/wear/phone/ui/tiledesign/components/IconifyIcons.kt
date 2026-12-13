package org.openhab.habdroid.wear.phone.ui.tiledesign.components

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.openhab.habdroid.wear.phone.util.AppLog
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Iconify API helpers for the icon picker: search and batch loading of a result page.
 *
 * The batch endpoint (`/{prefix}.json?icons=a,b,c`) returns the SVG bodies of a whole page in one
 * request instead of one request per icon (H26 D).
 */
internal object IconifyIcons {
    private const val TAG = "IconifyIcons"
    private const val BASE = "https://api.iconify.design"
    private const val TIMEOUT_MS = 10_000

    private val json = Json { ignoreUnknownKeys = true }

    fun searchUrl(query: String, prefix: String): String =
        "$BASE/search?query=${URLEncoder.encode(query, "UTF-8")}&prefix=$prefix&limit=60"

    fun batchUrl(prefix: String, names: List<String>): String =
        "$BASE/$prefix.json?icons=${names.joinToString(",") { URLEncoder.encode(it, "UTF-8") }}"

    fun iconUrl(prefix: String, name: String): String = "$BASE/$prefix/$name.svg"

    /** Icon names from a search response, without the `{prefix}:` part. */
    fun parseSearch(body: String, prefix: String): List<String> {
        val icons = json.parseToJsonElement(body).jsonObject["icons"] ?: return emptyList()
        return icons.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull?.removePrefix("$prefix:") }
    }

    /**
     * Builds standalone SVG documents from a batch response, keyed by icon name.
     *
     * Aliases are resolved to their parent. Icons or aliases with rotate/flip transforms are left
     * out, so the caller falls back to the per-icon URL, which the API renders with the transform.
     */
    fun parseBatch(body: String): Map<String, String> {
        val root = json.parseToJsonElement(body).jsonObject
        val icons = root["icons"]?.jsonObject ?: return emptyMap()
        val aliases = root["aliases"]?.jsonObject ?: JsonObject(emptyMap())
        val defaultWidth = root.int("width") ?: 16
        val defaultHeight = root.int("height") ?: 16
        val result = mutableMapOf<String, String>()

        fun build(icon: JsonObject, override: JsonObject?): String? {
            if (icon.hasTransform() || override?.hasTransform() == true) return null
            val iconBody = icon["body"]?.jsonPrimitive?.contentOrNull ?: return null
            val left = override?.int("left") ?: icon.int("left") ?: root.int("left") ?: 0
            val top = override?.int("top") ?: icon.int("top") ?: root.int("top") ?: 0
            val width = override?.int("width") ?: icon.int("width") ?: defaultWidth
            val height = override?.int("height") ?: icon.int("height") ?: defaultHeight
            return """<svg xmlns="http://www.w3.org/2000/svg" width="$width" height="$height" """ +
                """viewBox="$left $top $width $height">$iconBody</svg>"""
        }

        icons.forEach { (name, value) -> build(value.jsonObject, null)?.let { result[name] = it } }
        aliases.forEach { (name, value) ->
            val alias = value.jsonObject
            val parent = alias["parent"]?.jsonPrimitive?.contentOrNull?.let { icons[it]?.jsonObject }
            if (parent != null) build(parent, alias)?.let { result[name] = it }
        }
        return result
    }

    /**
     * Loads the SVGs for [names] in one request. Returns an empty map on failure, so the picker
     * falls back to per-icon URLs.
     */
    suspend fun fetchBatch(prefix: String, names: List<String>): Map<String, ByteArray> {
        if (names.isEmpty()) return emptyMap()
        return withContext(Dispatchers.IO) {
            val url = batchUrl(prefix, names)
            try {
                val body = get(url) ?: return@withContext emptyMap()
                parseBatch(body).mapValues { it.value.toByteArray() }
            } catch (e: Exception) {
                AppLog.w(TAG, "Batch load failed for $prefix (${names.size} icons)", e)
                emptyMap()
            }
        }
    }

    suspend fun search(query: String, prefix: String): List<String> = withContext(Dispatchers.IO) {
        try {
            get(searchUrl(query, prefix))?.let { parseSearch(it, prefix) } ?: emptyList()
        } catch (e: Exception) {
            AppLog.w(TAG, "Search failed for '$query' in $prefix", e)
            emptyList()
        }
    }

    private fun get(url: String): String? {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            val code = connection.responseCode
            if (code !in 200..299) {
                AppLog.w(TAG, "HTTP $code for $url")
                return null
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull

    private fun JsonObject.hasTransform(): Boolean =
        (int("rotate") ?: 0) != 0 ||
            this["hFlip"]?.jsonPrimitive?.booleanOrNull == true ||
            this["vFlip"]?.jsonPrimitive?.booleanOrNull == true
}

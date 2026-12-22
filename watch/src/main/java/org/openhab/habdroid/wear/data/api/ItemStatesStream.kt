package org.openhab.habdroid.wear.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import org.openhab.habdroid.wear.util.AppLog
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure parsing for openHAB's `/rest/events/states` stream.
 *
 * The state events carry a JSON object keyed by item name, e.g.
 * `{"Gate":{"state":"CLOSED","displayState":"Closed"}}`. Parsing is lenient: a value may also be a
 * plain string, and an array of such objects is accepted. Anything unparseable yields no entries.
 */
object ItemStatesParser {
    fun parse(data: String): Map<String, String> {
        val root = try {
            Json.parseToJsonElement(data)
        } catch (e: Exception) {
            return emptyMap()
        }
        val out = LinkedHashMap<String, String>()
        collect(root, out)
        return out
    }

    private fun collect(element: JsonElement, out: MutableMap<String, String>) {
        when (element) {
            is JsonArray -> element.forEach { collect(it, out) }
            is JsonObject -> element.forEach { (name, value) ->
                val state = when (value) {
                    is JsonPrimitive -> value.takeIf { it.isString }?.content
                    is JsonObject -> (value["state"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                    else -> null
                }
                if (state != null) out[name] = state
            }
            else -> Unit
        }
    }
}

/**
 * Fetches the current state of many items over one connection instead of one request per item:
 * open the SSE stream `GET /rest/events/states`, read the `ready` event (data = connection id),
 * then `POST /rest/events/states/{connectionId}` with the item names as a JSON array. The server
 * sends the current states right away. Used by [org.openhab.habdroid.wear.data.repository.OpenHabRepository.refreshStates];
 * the per-item fetch stays the fallback whenever this returns null or misses items.
 */
@Singleton
class ItemStatesStream @Inject constructor(
    private val serverSelector: ServerSelector,
    private val cachingDns: CachingDns,
    private val serverActivityTracker: ServerActivityTracker
) {
    companion object {
        private const val TAG = "ItemStatesStream"
        private const val PATH = "/rest/events/states"
        /** After the first states arrive, stop when nothing more comes within this time. */
        private const val QUIET_MS = 800L
        /** The server doesn't offer the endpoint (404/405/501, or no ready event): skip it this long. */
        internal const val RETRY_AFTER_UNSUPPORTED_MS = 10 * 60_000L
        /** A timeout or network error says nothing about server support: skip it only briefly. */
        internal const val RETRY_AFTER_TRANSIENT_MS = 30_000L

        /** HTTP codes that mean the server has no `/rest/events/states`. */
        internal fun isUnsupportedStatus(code: Int?): Boolean = code == 404 || code == 405 || code == 501

        /** Skip time after the second consecutive transient failure. */
        internal const val RETRY_AFTER_TRANSIENT_2_MS = 2 * 60_000L

        /** Skip time from the third consecutive transient failure on. */
        internal const val RETRY_AFTER_TRANSIENT_3_MS = 10 * 60_000L

        /**
         * How long to skip the stream after a failed attempt. A transient failure (timeout, network
         * error) skips 30s, 2 min after the second in a row and 10 min from the third on, so a
         * proxy that never delivers the stream isn't retried every 30s; a success resets the count.
         */
        internal fun backoffFor(unsupported: Boolean, consecutiveTransientFailures: Int = 1): Long = when {
            unsupported -> RETRY_AFTER_UNSUPPORTED_MS
            consecutiveTransientFailures <= 1 -> RETRY_AFTER_TRANSIENT_MS
            consecutiveTransientFailures == 2 -> RETRY_AFTER_TRANSIENT_2_MS
            else -> RETRY_AFTER_TRANSIENT_3_MS
        }
    }

    /** Set by [collect] when the failure shows the server doesn't support the stream. */
    @Volatile
    private var lastFailureUnsupported = false

    @Volatile
    private var disabledUntilMillis = 0L

    /** Transient failures since the last success, input of [backoffFor]. */
    @Volatile
    private var consecutiveTransientFailures = 0

    private sealed interface Msg {
        data class Ready(val connectionId: String) : Msg
        data class Data(val data: String) : Msg
        data class Failed(val reason: String?) : Msg
    }

    /**
     * @return item name → raw state for the items the server answered, or null when the stream
     *   isn't available (failure, timeout before the ready event, recently failed). Items the server
     *   didn't report are simply absent.
     */
    suspend fun fetchStates(names: Set<String>, timeoutMs: Long): Map<String, String>? {
        if (names.isEmpty()) return emptyMap()
        if (System.currentTimeMillis() < disabledUntilMillis) return null
        val start = System.currentTimeMillis()
        lastFailureUnsupported = false
        val result = try {
            serverActivityTracker.track { withTimeoutOrNull(timeoutMs) { collect(names) } }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "stream failed: ${e.message}")
            null
        }
        if (result == null) {
            consecutiveTransientFailures = if (lastFailureUnsupported) 0 else consecutiveTransientFailures + 1
            val backoff = backoffFor(lastFailureUnsupported, consecutiveTransientFailures)
            disabledUntilMillis = System.currentTimeMillis() + backoff
            AppLog.d(TAG, "stream unavailable after ${System.currentTimeMillis() - start}ms " +
                "(${if (lastFailureUnsupported) "unsupported" else "transient"}), per-item fetch for ${backoff / 1000}s")
        } else {
            consecutiveTransientFailures = 0
            AppLog.d(TAG, "stream: ${result.size}/${names.size} states in ${System.currentTimeMillis() - start}ms")
        }
        return result
    }

    private suspend fun collect(names: Set<String>): Map<String, String>? {
        val baseUrl = serverSelector.resolveUrl().trimEnd('/')
        val authHeader = serverSelector.resolveAuthHeader()
        val client = OkHttpClient.Builder()
            .dns(cachingDns)
            .readTimeout(0, TimeUnit.SECONDS)
            .connectTimeout(10, TimeUnit.SECONDS)
            .apply {
                if (authHeader != null) {
                    addInterceptor { chain ->
                        chain.proceed(chain.request().newBuilder().header("Authorization", authHeader).build())
                    }
                }
            }
            .build()
        val channel = Channel<Msg>(Channel.UNLIMITED)
        val request = Request.Builder()
            .url("$baseUrl$PATH")
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-cache")
            // Reverse proxies (nginx) buffer streamed responses unless told not to; a buffered stream
            // never delivers the ready event and ends as a timeout.
            .header("X-Accel-Buffering", "no")
            .build()
        val source = EventSources.createFactory(client).newEventSource(request, object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                channel.trySend(if (type == "ready") Msg.Ready(data.trim()) else Msg.Data(data))
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                if (isUnsupportedStatus(response?.code)) lastFailureUnsupported = true
                channel.trySend(Msg.Failed(t?.message ?: "status ${response?.code}"))
            }

            override fun onClosed(eventSource: EventSource) {
                channel.trySend(Msg.Failed("closed"))
            }
        })
        try {
            val first = channel.receive()
            val connectionId = (first as? Msg.Ready)?.connectionId?.takeIf { it.isNotEmpty() }
                ?: return null.also {
                    // A stream that speaks SSE but starts without a ready event is an older server
                    if (first is Msg.Data) lastFailureUnsupported = true
                    AppLog.w(TAG, "no ready event: $first")
                }

            val body = buildJsonArray { names.forEach { add(JsonPrimitive(it)) } }.toString()
            val posted = withContext(Dispatchers.IO) {
                client.newCall(
                    Request.Builder()
                        .url("$baseUrl$PATH/$connectionId")
                        .post(body.toRequestBody("application/json".toMediaType()))
                        .build()
                ).execute().use { response ->
                    if (isUnsupportedStatus(response.code)) lastFailureUnsupported = true
                    response.isSuccessful
                }
            }
            if (!posted) return null

            val states = LinkedHashMap<String, String>()
            while (!states.keys.containsAll(names)) {
                val msg = (if (states.isEmpty()) channel.receive() else withTimeoutOrNull(QUIET_MS) { channel.receive() })
                    ?: break
                when (msg) {
                    is Msg.Data -> states.putAll(ItemStatesParser.parse(msg.data))
                    is Msg.Failed -> return states.takeIf { it.isNotEmpty() }
                    is Msg.Ready -> Unit
                }
            }
            return states
        } finally {
            source.cancel()
            channel.close()
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }
}

package org.openhab.habdroid.wear.data.repository

import org.openhab.habdroid.wear.util.AppLog
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.openhab.habdroid.wear.data.api.OpenHabApiService
import org.openhab.habdroid.wear.data.api.ServerSelector
import org.openhab.habdroid.wear.data.model.Item
import org.openhab.habdroid.wear.data.model.TileItem
import org.openhab.habdroid.wear.data.model.ValueDisplay
import org.openhab.habdroid.wear.data.model.WearComplicationConfig
import org.openhab.habdroid.wear.shared.sync.SyncConstants
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import org.openhab.habdroid.wear.R
import org.openhab.habdroid.wear.util.UiText

/** No server credentials are stored; requests would only reach the placeholder host. */
class NotConfiguredException : Exception("Not set up")

/**
 * Repository that coordinates between the API service and local storage.
 * Single source of truth for openHAB item data on the watch.
 *
 * Fetch strategy:
 * - Cold load: fetches tile config (wear:tile components) + all items in batch (2 API calls).
 *   Cached in memory and persisted to disk. Only re-fetched on explicit reload signal.
 * - Hot path (refreshStates): single batch API call returning only name, state, type, members.
 *   Updates states in the cached TileItems without re-fetching config/metadata.
 */
@Singleton
class OpenHabRepository @Inject constructor(
    private val apiService: OpenHabApiService,
    private val credentialStore: CredentialStore,
    private val serverSelector: ServerSelector,
    private val itemCache: ItemCache,
    private val diskCache: TileConfigDiskCache,
    private val watchStatusWriter: org.openhab.habdroid.wear.sync.WatchStatusWriter,
    private val themeStore: ThemeStore,
    private val iconDiskCache: org.openhab.habdroid.wear.data.icon.IconDiskCache,
    private val itemStatesStream: org.openhab.habdroid.wear.data.api.ItemStatesStream
) {
    companion object {
        private const val TAG = "OpenHabRepo"

        /** Metadata namespace used to mark items for the watch tile */
        const val WEAR_TILE_METADATA = "wearTile"

        /** Max concurrent API requests (cloud relay throttle protection) */
        private const val MAX_CONCURRENT_REQUESTS = 3
        /** Concurrency for the visible page's per-item fallback fetch */
        private const val VISIBLE_PAGE_CONCURRENCY = 6
        /** Per-call timeout of the state fetch (the main client allows 30s) */
        private const val ITEM_FETCH_TIMEOUT_MS = 5_000L
        /** Budget for the /rest/events/states attempt before falling back to per-item fetches */
        private const val STREAM_TIMEOUT_MS = 4_000L

        /** Complications refreshing together share one item fetch within this window (H25 B5) */
        const val COMPLICATION_ITEM_TTL_MS = 30_000L
    }

    private suspend fun requireConfigured() {
        if (credentialStore.credentials.first() == null) throw NotConfiguredException()
    }

    /** Parsed wear:complication-list document; null until fetched, cleared on reload (H25 B5) */
    @Volatile
    private var complicationConfigs: List<WearComplicationConfig>? = null

    private val complicationItemCache = TtlCache<String, Item>(COMPLICATION_ITEM_TTL_MS)
    private val complicationItemMutex = Mutex()

    /** Latest config version from server (set during cold load) */
    var lastConfigVersion: Int = 0
        private set

    /** Page uid → display label map (populated during cold load) */
    var pageLabels: Map<String, String> = emptyMap()
        private set

    /**
     * Get all tile items. Returns from cache if available, otherwise performs cold load.
     */
    suspend fun getAvailableTileItems(): Result<List<TileItem>> = runCatching {
        // Return from cache if available
        itemCache.get()?.let { return@runCatching it }

        // Cache miss — perform cold load
        val items = coldLoad()
        itemCache.put(items)

        // Write status to DataClient after initial cold load
        val theme = themeStore.getTheme().name
        watchStatusWriter.writeStatus(lastConfigVersion.toString(), theme)

        items
    }

    /**
     * Clears the item cache and performs a full cold load from server.
     * Returns the count of items loaded, or throws on failure.
     */
    suspend fun clearAndReload(): Result<Int> = runCatching {
        val _traceStart = System.currentTimeMillis()
        AppLog.d(TAG, "→ clearAndReload()")
        try {
            itemCache.clear()
            iconDiskCache.clear()
            invalidateComplicationCaches()
            val items = coldLoad()
            itemCache.put(items)
            itemCache.statesLoaded = true

            // Write status to DataClient so phone can detect sync state
            val theme = themeStore.getTheme().name
            watchStatusWriter.writeStatus(lastConfigVersion.toString(), theme)

            items.size
        } finally {
            AppLog.d(TAG, "← clearAndReload() ${System.currentTimeMillis() - _traceStart}ms")
        }
    }

    /**
     * Hot path: fetch only item states from server in a single batch call.
     * Updates the cached items' states without replacing config/metadata.
     */
    suspend fun refreshStates(itemNames: Set<String>? = null): Result<Unit> = runCatching {
        val _traceStart = System.currentTimeMillis()
        AppLog.d(TAG, "→ refreshStates()")
        try {
        val cached = itemCache.get() ?: return@runCatching

        // Collect all item names we need states for (primary + stateItem + doubleTapItem + members of groups).
        // When [itemNames] is provided, restrict to those (e.g. only the current tile page) to avoid
        // fetching every item on every page over the constrained BT link.
        val neededNames = cached.flatMap { tileItem ->
            listOfNotNull(tileItem.item.name, tileItem.valueItemName, tileItem.commandItemName, tileItem.doubleTapItem)
        }.filter { it != org.openhab.habdroid.wear.tile.PLACEHOLDER_ITEM_NAME }
            .let { names -> if (itemNames != null) names.filter { it in itemNames } else names }
            .distinct().toSet()

        AppLog.d(TAG, "refreshStates: ${neededNames.size} items")
        // 1. One connection for all names (and group members) via /rest/events/states
        val selectedTiles = cached.filter { t ->
            listOfNotNull(t.item.name, t.valueItemName, t.commandItemName, t.doubleTapItem).any { it in neededNames }
        }
        val memberNames = selectedTiles.flatMap { t ->
            (t.item.members.orEmpty() + t.valueItem?.members.orEmpty()).map { it.name }
        }
        val streamStates: Map<String, String> =
            itemStatesStream.fetchStates(neededNames + memberNames, STREAM_TIMEOUT_MS).orEmpty()
        // 2. Whatever the stream didn't fully answer (missing item, or a group whose members are
        //    missing) falls back to the per-item fetch.
        val needFetch = neededNames.filter { name ->
            name !in streamStates || memberNamesOf(cached, name).any { it !in streamStates }
        }
        val concurrency = if (itemNames != null) VISIBLE_PAGE_CONCURRENCY else MAX_CONCURRENT_REQUESTS
        val semaphore = Semaphore(concurrency)
        val freshMap: Map<String, Item> = coroutineScope {
            needFetch.map { name ->
                async {
                    semaphore.withPermit {
                        fetchItemWithRetry(name)?.let { name to it }
                    }
                }
            }.awaitAll().filterNotNull().toMap()
        }
        AppLog.d(TAG, "refreshStates: stream ${streamStates.size}, fetched ${freshMap.size}/${needFetch.size} items")
        // Fetched item (full, with members) wins; otherwise state from the stream
        fun stateOf(name: String): String? = freshMap[name]?.state ?: streamStates[name]
        fun freshMembers(item: Item?): List<Item>? = item?.members?.map { m ->
            streamStates[m.name]?.let { m.copy(state = it) } ?: m
        }
        // Update cached tile items with fresh states
        val updated = cached.map { tileItem ->
            var result = tileItem
            // Update primary item state + members
            stateOf(tileItem.item.name)?.let { state ->
                result = result.copy(
                    item = tileItem.item.copy(
                        state = state,
                        members = freshMap[tileItem.item.name]?.members ?: freshMembers(tileItem.item)
                    )
                )
            }
            // Update valueItem state
            tileItem.valueItemName?.let { valueName ->
                stateOf(valueName)?.let { state ->
                    result = result.copy(
                        valueItem = tileItem.valueItem?.copy(
                            state = state,
                            members = freshMap[valueName]?.members ?: freshMembers(tileItem.valueItem)
                        )
                    )
                }
            }
            result
        }
        itemCache.putStates(updated)

        // Store doubleTapItem states in the extra map for composite rendering
        val doubleTapStates = cached
            .mapNotNull { it.doubleTapItem }
            .distinct()
            .mapNotNull { name -> stateOf(name)?.let { name to it } }
            .toMap()
        if (doubleTapStates.isNotEmpty()) {
            itemCache.putExtraItemStates(doubleTapStates)
        }
        } finally {
            AppLog.d(TAG, "← refreshStates() ${System.currentTimeMillis() - _traceStart}ms")
        }
    }

    /** Names of the group members of the cached tile items whose primary or value item is [name]. */
    private fun memberNamesOf(cached: List<TileItem>, name: String): List<String> =
        cached.flatMap { t ->
            (if (t.item.name == name) t.item.members.orEmpty() else emptyList()) +
                (if (t.valueItemName == name) t.valueItem?.members.orEmpty() else emptyList())
        }.map { it.name }

    /** One item fetch with a [ITEM_FETCH_TIMEOUT_MS] timeout and one retry; null if both fail. */
    private suspend fun fetchItemWithRetry(name: String): Item? {
        repeat(2) { attempt ->
            try {
                kotlinx.coroutines.withTimeoutOrNull(ITEM_FETCH_TIMEOUT_MS) { apiService.getItem(name) }
                    ?.let { return it }
                AppLog.w(TAG, "refreshStates: '$name' timed out (attempt ${attempt + 1})")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "refreshStates: failed to fetch '$name' (attempt ${attempt + 1}): ${e.message}")
            }
        }
        return null
    }

    /**
     * Cold load: fetches tile config + all referenced items in 2 API calls.
     * This is the full configuration load — items include metadata, descriptions, etc.
     */
    private suspend fun coldLoad(): List<TileItem> {
        val _traceStart = System.currentTimeMillis()
        AppLog.d(TAG, "→ coldLoad()")
        try {
        requireConfigured()
        // 1. Fetch tile config from user's namespace
        val namespace = credentialStore.credentials.first()?.tileNamespace
            ?: SyncConstants.DEFAULT_TILE_NAMESPACE
        AppLog.d(TAG, "coldLoad: fetching tile components (namespace=$namespace)")
        val components = try {
            apiService.getTileComponents(namespace)
        } catch (e: kotlinx.serialization.SerializationException) {
            // Server may return empty body when namespace has no components
            AppLog.w(TAG, "coldLoad: no components in namespace (empty response), treating as empty")
            emptyList()
        }
        AppLog.d(TAG, "coldLoad: got ${components.size} components")
        val tilePages = components.filter { it.isTilePage }

        // Capture the config version from the main page
        val mainPage = tilePages.find { it.uid == "main" }
        lastConfigVersion = mainPage?.config?.configVersionInt ?: 0

        // Theme is managed via DataItem (watch ↔ phone), not from server config.

        // Capture page labels for tile title rendering
        pageLabels = tilePages.associate { it.uid to it.config.label }

        if (tilePages.isEmpty()) return emptyList()

        // Check if disk cache is still valid (configVersion hasn't changed since last fetch).
        // If valid, use cached items — skip network fetch entirely.
        val storedVersion = diskCache.getStoredConfigVersion()
        if (storedVersion == lastConfigVersion && storedVersion >= 0) {
            val cachedItems = diskCache.load()
            if (cachedItems != null) {
                AppLog.d(TAG, "coldLoad: disk cache valid (configVersion=$storedVersion), using ${cachedItems.size} cached items")
                return cachedItems
            }
        }

        // Collect all item names referenced in slots (including doubleTap items)
        val allItemNames = tilePages.flatMap { page ->
            page.slots.default.flatMap { slot ->
                listOfNotNull(slot.config.item, slot.config.stateItem, slot.config.actionItem, slot.config.doubleTapItem)
            }
        }.distinct().toSet()

        // Fetch only the referenced items in parallel (much faster than fetching all 748 items)
        AppLog.d(TAG, "coldLoad: parallel fetching ${allItemNames.size} items (configVersion changed: $storedVersion → $lastConfigVersion)")
        val semaphore = Semaphore(MAX_CONCURRENT_REQUESTS)
        val itemMap: Map<String, Item> = coroutineScope {
            allItemNames.map { name ->
                async {
                    semaphore.withPermit {
                        try {
                            name to apiService.getItem(name)
                        } catch (e: Exception) {
                            AppLog.w(TAG, "coldLoad: failed to fetch '$name': ${e.message}")
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull().toMap()
        }
        AppLog.d(TAG, "coldLoad: fetched ${itemMap.size}/${allItemNames.size} referenced items")

        // Build TileItems from page slots
        val tileItems = tilePages.flatMap { page ->
            page.slots.default.map { slot ->
                val config = slot.config
                val primaryItem = config.item?.let { itemMap[it] }
                val valueItemName = config.stateItem
                val valueItem = valueItemName?.let { itemMap[it] }
                val commandItemName = config.actionItem

                val valueDisplay = ValueDisplay.fromString(config.stateDisplay)
                val action = config.action?.let { a ->
                    when {
                        a == "toggle" -> "toggle" // explicit toggle (forces toggle even for range items)
                        a == "command" -> "command"
                        a.startsWith("page:") -> a
                        else -> null
                    }
                }

                TileItem(
                    item = primaryItem ?: Item(
                        name = config.item ?: org.openhab.habdroid.wear.tile.PLACEHOLDER_ITEM_NAME,
                        label = config.label,
                        category = config.icon
                    ),
                    page = page.uid,
                    slot = config.positionInt,
                    pageLayout = page.config.layoutInt,
                    icon = config.icon,
                    label = config.label,
                    needsConfirmation = config.actionConfirmation,
                    valueDisplay = valueDisplay,
                    action = action,
                    valueItemName = valueItemName,
                    valueItem = valueItem,
                    invertValue = config.invertState,
                    commandItemName = commandItemName,
                    commandValue = config.actionCommand,
                    aggregateState = config.aggregateState,
                    doubleTapItem = config.doubleTapItem,
                    doubleTapAction = config.doubleTapAction,
                    doubleTapCommand = config.doubleTapCommand,
                    doubleTapConfirmation = config.doubleTapConfirmation,
                    doubleTapStateDisplay = org.openhab.habdroid.wear.data.model.ValueDisplay.fromString(config.doubleTapStateDisplay),
                    complementAction = config.complementAction,
                    hideLabel = config.hideLabel
                )
            }
        }.sorted()

        // Store doubleTap item states and full objects in extra cache
        val doubleTapItemNames = tilePages.flatMap { page ->
            page.slots.default.mapNotNull { it.config.doubleTapItem }
        }.distinct()
        val doubleTapStates = doubleTapItemNames
            .mapNotNull { name -> itemMap[name]?.let { name to it.state } }
            .toMap()
        if (doubleTapStates.isNotEmpty()) {
            itemCache.putExtraItemStates(doubleTapStates)
        }
        // Items referenced only by doubleTapItem / actionItem: kept for group-topic subscription
        val doubleTapItems = (doubleTapItemNames + tilePages.flatMap { p -> p.slots.default.mapNotNull { it.config.actionItem } })
            .distinct()
            .mapNotNull { name -> itemMap[name]?.let { name to it } }
            .toMap()
        if (doubleTapItems.isNotEmpty()) {
            itemCache.putExtraItems(doubleTapItems)
        }

        // Persist to disk with configVersion — next cold load skips item fetch if version matches
        diskCache.save(tileItems, lastConfigVersion)

        return tileItems
        } finally {
            AppLog.d(TAG, "← coldLoad() ${System.currentTimeMillis() - _traceStart}ms")
        }
    }

    /**
     * Get tile items for a specific page, sorted by slot.
     */
    suspend fun getTileItemsForPage(page: String): Result<List<TileItem>> = runCatching {
        val all = getAvailableTileItems().getOrThrow()
        all.filter { it.page == page }.sortedBy { it.slot }.take(7)
    }

    /**
     * Get all page names that have at least one item.
     */
    suspend fun getTilePages(): Result<List<String>> = runCatching {
        val all = getAvailableTileItems().getOrThrow()
        all.map { it.page }.distinct()
    }

    /**
     * Fetch all available items (for item picker / configuration).
     */
    suspend fun getAllItems(): Result<List<Item>> = runCatching {
        apiService.getItems(
            fields = "name,label,type,state,category,tags,groupNames",
            language = Locale.getDefault().language
        )
    }

    /**
     * Fetch items eligible for watch face complications from wear:complication-list document.
     * Falls back to the old wearTile metadata approach if no document exists.
     */
    suspend fun getComplicationItems(): Result<List<Item>> = runCatching {
        // Try new approach: read from wear:complication-list document
        val namespace = credentialStore.credentials.first()?.tileNamespace
            ?: SyncConstants.DEFAULT_TILE_NAMESPACE
        val components = apiService.getTileComponents(namespace)
        val complicationList = components.find { it.isComplicationList }

        if (complicationList != null) {
            // Get item names from the complication slots
            val itemNames = complicationList.slots.default.mapNotNull { slot ->
                slot.config.item
            }.distinct()

            // Fetch those items
            if (itemNames.isEmpty()) return@runCatching emptyList()
            val allItems = apiService.getItems(
                fields = "name,label,type,state,category,tags,groupNames,stateDescription",
                language = Locale.getDefault().language
            )
            allItems.filter { it.name in itemNames.toSet() }
                .sortedBy { it.displayLabel.lowercase() }
        } else {
            // Fallback: old metadata approach
            val items = apiService.getItems(
                metadata = WEAR_TILE_METADATA,
                language = Locale.getDefault().language
            )
            items
                .filter { it.isForComplication }
                .sortedBy { it.displayLabel.lowercase() }
        }
    }

    /**
     * Get parsed complication configurations from the wear:complication-list document.
     * Returns empty list if the document doesn't exist.
     */
    suspend fun getComplicationConfigs(): Result<List<WearComplicationConfig>> = runCatching {
        complicationConfigs?.let { return@runCatching it }
        // Disk copy survives process restarts; it is only dropped on reload
        diskCache.loadComplicationDoc()?.takeIf { it.isNotBlank() }?.let { stored ->
            val parsed = runCatching {
                parseComplicationDoc(kotlinx.serialization.json.Json.parseToJsonElement(stored).jsonObject)
            }.getOrNull()
            if (parsed != null) {
                complicationConfigs = parsed
                return@runCatching parsed
            }
        }
        val namespace = credentialStore.credentials.first()?.tileNamespace
            ?: SyncConstants.DEFAULT_TILE_NAMESPACE
        val rawDoc = try {
            apiService.getComplicationListRaw(namespace)
        } catch (e: retrofit2.HttpException) {
            if (e.code() != 404) throw e
            kotlinx.serialization.json.JsonObject(emptyMap())
        }
        val parsed = parseComplicationDoc(rawDoc)
        complicationConfigs = parsed
        diskCache.saveComplicationDoc(rawDoc.toString())
        parsed
    }

    /**
     * Item fetch for complications. Complications that refresh together share one request per
     * [COMPLICATION_ITEM_TTL_MS]; failures are never cached. Commands drop the cached entry.
     */
    suspend fun getItemForComplication(itemName: String): Result<Item> {
        complicationItemCache.get(itemName)?.let { return Result.success(it) }
        return complicationItemMutex.withLock {
            // A concurrent complication may have fetched it while we waited for the lock
            complicationItemCache.get(itemName)?.let { return@withLock Result.success(it) }
            getItem(itemName).onSuccess { complicationItemCache.put(itemName, it) }
        }
    }

    private fun invalidateComplicationCaches() {
        complicationConfigs = null
        complicationItemCache.clear()
        diskCache.clearComplicationDoc()
    }

    /**
     * Get a single item's current state.
     */
    suspend fun getItem(itemName: String): Result<Item> = runCatching {
        val _traceStart = System.currentTimeMillis()
        AppLog.d(TAG, "→ getItem()")
        try {
            apiService.getItem(itemName)
        } finally {
            AppLog.d(TAG, "← getItem() ${System.currentTimeMillis() - _traceStart}ms")
        }
    }

    /** Fetch a single item, returning null on any failure (for lightweight refresh). */
    suspend fun fetchSingleItem(itemName: String): Item? {
        return try {
            apiService.getItem(itemName)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Get the cached state for an item without making an API call.
     * Returns the state string or null if not in cache.
     */
    fun getCachedItemState(itemName: String): String? {
        val items = itemCache.get() ?: return null
        val item = items.find { it.displayItemName == itemName || it.commandTargetName == itemName }
        return item?.displayItem?.state
    }

    /**
     * Send a command to an item.
     */
    suspend fun sendCommand(itemName: String, command: String): Result<Unit> = runCatching {
        val _traceStart = System.currentTimeMillis()
        AppLog.d(TAG, "→ sendCommand()")
        try {
            val body = command.toRequestBody("text/plain".toMediaType())
            apiService.sendCommand(itemName, body)
            // The next complication refresh must show the new state, not a cached one
            complicationItemCache.clear()
        } finally {
            AppLog.d(TAG, "← sendCommand() ${System.currentTimeMillis() - _traceStart}ms")
        }
    }

    /**
     * Toggle a switch item (ON→OFF, OFF→ON).
     */
    suspend fun toggleItem(item: Item): Result<Unit> {
        val newCommand = if (item.isActive) "OFF" else "ON"
        return sendCommand(item.name, newCommand)
    }

    /**
     * Execute the tap action for a tile item.
     * Handles command routing (commandItem) and fixed commands (commandValue).
     */
    suspend fun executeTileAction(tileItem: TileItem): Result<Unit> {
        val targetName = tileItem.commandTargetName
        val command = when {
            tileItem.isCommand && tileItem.commandValue != null -> tileItem.commandValue
            tileItem.displayItem.isActive -> "OFF"
            else -> "ON"
        }
        return sendCommand(targetName, command)
    }

    /**
     * Send a voice command to the openHAB interpreter.
     * Returns the interpreter's response text on success, or throws with a meaningful error message.
     */
    suspend fun sendVoiceCommand(text: String): Result<String> = runCatching {
        val body = text.toRequestBody("text/plain".toMediaType())
        val response = apiService.interpretVoiceCommand(
            command = body,
            language = Locale.getDefault().language
        )

        if (response.isSuccessful) {
            response.body()?.string()?.trim() ?: ""
        } else {
            val errorBody = response.errorBody()?.string()
            throw parseError(response.code(), errorBody)
        }
    }

    /**
     * Parse the error message from the voice interpreter response.
     * openHAB returns JSON: {"error":{"message":"...","http-code":400}}
     */
    private fun parseError(httpCode: Int, errorBody: String?): VoiceCommandException {
        val byStatus = when (httpCode) {
            401 -> VoiceCommandException("Authentication failed", UiText.res(R.string.voice_error_auth_failed))
            404 -> VoiceCommandException("No voice interpreter configured", UiText.res(R.string.voice_error_no_interpreter))
            else -> VoiceCommandException("Command failed (HTTP $httpCode)", UiText.res(R.string.voice_error_http, httpCode))
        }
        if (errorBody.isNullOrBlank()) return byStatus
        return try {
            val json = kotlinx.serialization.json.Json.parseToJsonElement(errorBody)
            val errorObj = json.jsonObject["error"]?.jsonObject
            errorObj?.get("message")?.let {
                VoiceCommandException(it.toString().trim('"'))
            } ?: VoiceCommandException("Command failed (HTTP $httpCode)", UiText.res(R.string.voice_error_http, httpCode))
        } catch (_: Exception) {
            // Not JSON — might be plain text error
            VoiceCommandException(errorBody.take(200))
        }
    }

    /**
     * Get the icon URL for an item.
     */
    suspend fun getIconUrl(item: Item): String? {
        val credentials = credentialStore.credentials.first() ?: return null
        return OpenHabApiService.iconUrl(
            baseUrl = credentials.serverUrl,
            iconName = item.iconName,
            state = item.state
        )
    }

    /**
     * Lightweight connectivity check — fetches a minimal item list to verify server is reachable.
     * Returns success if the server responds, failure otherwise.
     */
    suspend fun ping(): Result<Unit> = runCatching {
        val _traceStart = System.currentTimeMillis()
        AppLog.d(TAG, "→ ping()")
        try {
            requireConfigured()
            apiService.getItems(fields = "name", recursive = false)
            Unit
        } finally {
            AppLog.d(TAG, "← ping() ${System.currentTimeMillis() - _traceStart}ms")
        }
    }

    /**
     * Observe real-time state changes for a specific item via SSE.
     * Returns a Flow that emits the new state string whenever the item changes.
     * The SSE connection is automatically closed when the collector is cancelled.
     *
     * Uses [ServerSelector] to connect to the best available server (local or cloud).
     * Battery-safe: connection lives only while the Flow is collected (activity is visible).
     */
    fun observeItemState(itemName: String): Flow<String> = callbackFlow {
            // Bail early if no credentials configured (watch not set up yet)
            val credentials = credentialStore.credentials.first()
            if (credentials == null || credentials.serverUrl.isBlank()) {
                close()
                return@callbackFlow
            }

            val baseUrl = (serverSelector.getActiveUrlOrDefault()
                ?: serverSelector.resolveUrl()).trimEnd('/')
            val authHeader = serverSelector.resolveAuthHeader()

            // The group topic carries a group's own state changes (no-op for a plain item)
            val topic = org.openhab.habdroid.wear.data.api.ItemTopics.stateChanged(itemName) + "," +
                org.openhab.habdroid.wear.data.api.ItemTopics.groupStateChanged(itemName)
            val url = "$baseUrl/rest/events?topics=$topic"

            AppLog.d(TAG, "observeItemState: connecting SSE for '$itemName' at $url")

            val sseClient = okhttp3.OkHttpClient.Builder()
                .readTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
                .apply {
                    if (authHeader != null) {
                        addInterceptor { chain ->
                            val request = chain.request().newBuilder()
                                .header("Authorization", authHeader)
                                .build()
                            chain.proceed(request)
                        }
                    }
                }
                .build()

            val request = okhttp3.Request.Builder()
                .url(url)
                .header("Accept", "text/event-stream")
                .header("Cache-Control", "no-cache")
                .build()

            val factory = okhttp3.sse.EventSources.createFactory(sseClient)
            val eventSource = factory.newEventSource(request, object : okhttp3.sse.EventSourceListener() {
                override fun onEvent(eventSource: okhttp3.sse.EventSource, id: String?, type: String?, data: String) {
                    val newState = extractStateFromEvent(data)
                    if (newState != null) {
                        AppLog.d(TAG, "observeItemState: $itemName → $newState")
                        trySend(newState)
                    }
                }

                override fun onFailure(eventSource: okhttp3.sse.EventSource, t: Throwable?, response: okhttp3.Response?) {
                    AppLog.w(TAG, "observeItemState SSE failed for '$itemName': ${t?.message}")
                }
            })

            awaitClose {
                AppLog.d(TAG, "observeItemState: closing SSE for '$itemName'")
                eventSource.cancel()
                sseClient.dispatcher.executorService.shutdown()
            }
        }

    /**
     * Extract new state value from an SSE statechanged event payload.
     */
    private fun extractStateFromEvent(data: String): String? {
        return try {
            // Payload is escaped JSON: "value\":\"ON\"
            val escapedKey = "\\\"value\\\":\\\""
            val idx = data.indexOf(escapedKey)
            if (idx >= 0) {
                val start = idx + escapedKey.length
                val end = data.indexOf("\\\"", start)
                if (end > start) return data.substring(start, end)
            }
            // Fallback: unescaped
            val plainKey = "\"value\":\""
            val plainIdx = data.indexOf(plainKey)
            if (plainIdx >= 0) {
                val start = plainIdx + plainKey.length
                val end = data.indexOf("\"", start)
                if (end > start) return data.substring(start, end)
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}

/** Parses the wear:complication-list document into per-slot configs. */
internal fun parseComplicationDoc(rawDoc: kotlinx.serialization.json.JsonObject): List<WearComplicationConfig> {
    val defaultSlots = rawDoc["slots"]?.jsonObject?.get("default")?.jsonArray ?: return emptyList()
    return defaultSlots.mapNotNull { element ->
        val configObj = element.jsonObject["config"]?.jsonObject ?: return@mapNotNull null
        WearComplicationConfig.fromJson(configObj)
    }
}

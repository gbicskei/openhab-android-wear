package org.openhab.habdroid.wear.tile

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.StateBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.EventBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.openhab.habdroid.wear.complication.QuantityFormatter
import org.openhab.habdroid.wear.data.api.TileStateEventSource
import org.openhab.habdroid.wear.util.AppLog
import org.openhab.habdroid.wear.data.icon.IconCompositor
import org.openhab.habdroid.wear.data.icon.IconResolver
import org.openhab.habdroid.wear.data.icon.IconRetryPolicy
import org.openhab.habdroid.wear.data.model.Item
import org.openhab.habdroid.wear.data.model.TileItem
import org.openhab.habdroid.wear.data.repository.CredentialStore
import org.openhab.habdroid.wear.data.repository.OpenHabRepository
import org.openhab.habdroid.wear.data.repository.ThemeStore
import org.openhab.habdroid.wear.data.repository.TilePreferenceStore
import javax.inject.Inject

private const val STATE_KEY_PAGE = "current_page"

/**
 * Wear OS Tile that displays openHAB items configured via wearTile metadata.
 * Supports multiple pages via loadAction state navigation.
 * Layout: title at top, item grid centered, mic/back button at bottom.
 */
@AndroidEntryPoint
class OpenHabTileService : TileService() {

    @Inject
    lateinit var repository: OpenHabRepository

    @Inject
    lateinit var credentialStore: CredentialStore

    @Inject
    lateinit var okHttpClient: OkHttpClient

    @Inject
    lateinit var iconResolver: IconResolver

    @Inject
    lateinit var iconCompositor: IconCompositor

    @Inject
    lateinit var tilePreferenceStore: TilePreferenceStore

    @Inject
    lateinit var tileStateEventSource: TileStateEventSource
    @Inject
    lateinit var serverActivityTracker: org.openhab.habdroid.wear.data.api.ServerActivityTracker

    @Inject
    lateinit var themeStore: org.openhab.habdroid.wear.data.repository.ThemeStore

    @Inject
    lateinit var voicePreferenceStore: org.openhab.habdroid.wear.data.repository.VoicePreferenceStore

    @Inject
    lateinit var itemCache: org.openhab.habdroid.wear.data.repository.ItemCache

    @Inject
    lateinit var watchStatusWriter: org.openhab.habdroid.wear.sync.WatchStatusWriter

    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())

    /** Cache all tile items (all pages) for aggregate state calculation */
    private var allTileItems: List<TileItem> = emptyList()
    /** Cache items for current page only (used for resource generation) */
    private var currentPageItems: List<TileItem> = emptyList()
    /** Icon retries used in this tile visit / page (see [IconRetryPolicy]) */
    private var iconRetryAttempt = 0
    private var iconRetryJob: Job? = null
    private var iconRetryPage: String? = null
    @Volatile
    private var selfUpdateRequested = false

    /** Coalesces SSE-triggered tile updates to at most one per 2s */
    private val sseUpdateCoalescer by lazy {
        UpdateCoalescer(serviceScope, 2_000L, System::currentTimeMillis) { requestSelfUpdate() }
    }
    /** Shared resource version */
    private var resourceVersion: String = "0"

    /** Theme color from user preferences (e.g. amber, blue, green).
     *  Uses the in-memory cache warmed at app startup — no coroutine or runBlocking needed. */
    private val themeColor: Int get() = ThemeStore.cachedTheme.color

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        serviceScope.future {
            val startTime = System.currentTimeMillis()
            AppLog.d("TileNav", "=== onTileRequest start ===")

            // Read current page from persistent prefs
            val currentPage = tilePreferenceStore.currentPage.first()
            val now = System.currentTimeMillis()
            val sinceLastRequest = now - tileStateEventSource.lastTileRequestMillis
            tileStateEventSource.lastTileRequestMillis = now
            // Our own updates (SSE, icon retry, enter refresh) must not extend the live window;
            // only requests from the platform/user do.
            val ownUpdate = selfUpdateRequested
            selfUpdateRequested = false
            if (!ownUpdate) tileStateEventSource.noteActivity()
            AppLog.d("TileNav", "currentPage=$currentPage lastClickableId=${requestParams.currentState.lastClickableId} sinceLastRequest=${sinceLastRequest}ms")

            // Determine which page to show.
            // If >5s since last onTileRequest with no clickable interaction, the tile was off-screen
            // and is now freshly displayed → reset to main.
            val effectivePage = if (requestParams.currentState.lastClickableId == "nav_back") {
                AppLog.d("TileNav", "→ nav_back → main")
                TileItem.PAGE_MAIN
            } else if (requestParams.currentState.lastClickableId?.startsWith("nav_page_") == true) {
                // Forward navigation via loadAction
                val targetPage = requestParams.currentState.lastClickableId!!.removePrefix("nav_page_")
                AppLog.d("TileNav", "→ nav_page → $targetPage")
                targetPage
            } else if (requestParams.currentState.lastClickableId.isNullOrEmpty() && sinceLastRequest > 5000L && !tileStateEventSource.tileVisible) {
                // Large gap since last request AND tile was not visible — was off-screen, now freshly shown
                if (currentPage != TileItem.PAGE_MAIN) {
                    AppLog.d("TileNav", "→ fresh display (${sinceLastRequest}ms gap, tile not visible) → resetting to main")
                }
                TileItem.PAGE_MAIN
            } else {
                // Continuous updates (SSE, state refresh) or user interaction — keep current page
                currentPage
            }
            tilePreferenceStore.setCurrentPage(effectivePage)
            // Some devices (seen on a Galaxy Watch, Wear OS 5) never deliver enter/leave events to
            // this tile. A request from the platform or a tap is then the only sign that the tile is
            // on screen: start (or re-arm) the live session from it. The live-window rules (screen
            // off, 60s idle, 10 min max) still end it.
            if (shouldStartImplicitSession(
                    ownUpdate = ownUpdate,
                    tileVisible = tileStateEventSource.tileVisible,
                    sessionExpired = tileStateEventSource.sessionExpired,
                    screenInteractive = isScreenInteractive()
                )
            ) {
                AppLog.d("TileNav", "implicit enter (request without live session) → starting live session")
                tileStateEventSource.tileVisible = true
                tileStateEventSource.beginSession()
            }
            if (iconRetryPage != effectivePage) {
                // Page change: fresh retry budget
                iconRetryPage = effectivePage
                resetIconRetries()
            }

            // Load all items for resources, filter current page for layout
            val t1 = System.currentTimeMillis()
            var allItems = repository.getAvailableTileItems().getOrDefault(emptyList())
            val t2 = System.currentTimeMillis()
            AppLog.d("TileNav", "getAvailableTileItems: ${t2-t1}ms, ${allItems.size} items, cache=${allItems.isNotEmpty()}")

            // Render first, refresh after: stale states (warm start from disk or after process restart)
            // are drawn dimmed from cache right away; the page refresh runs in the background and
            // requests an update when done.
            if (!itemCache.statesLoaded && allItems.isNotEmpty()) {
                refreshPageStatesInBackground(buildWatchedItemsSet(itemsForPage(allItems, effectivePage)))
            }

            allTileItems = allItems

            val pageItems = allItems
                .filter { it.page == effectivePage }
                .sortedBy { it.slot }
                .let { items ->
                    val layout = items.firstOrNull()?.pageLayout ?: 7
                    items.take(layout)
                }
            val pageLayout = pageItems.firstOrNull()?.pageLayout ?: 7

            currentPageItems = pageItems
            // Same icons → same version → the renderer skips the resources request.
            // iconRetryAttempt changes the version on each icon retry so failed icons are re-requested.
            resourceVersion = TileResourceVersion.compute(
                pageItems.map { slotRender(it) }, themeColor, itemCache.statesLoaded, iconRetryAttempt
            )

            AppLog.d("TileNav", "page=$effectivePage, pageItems=${pageItems.size}, layout=$pageLayout")
            val voiceEnabled = voicePreferenceStore.voiceCommandsEnabled.first()

            // Sync screen dimensions to phone for accurate tile preview
            val screenWidthDp = requestParams.deviceConfiguration.screenWidthDp
            if (screenWidthDp > 0) {
                watchStatusWriter.writeScreenWidthDp(screenWidthDp)
            }

            val tile = buildTile(pageItems, pageLayout, effectivePage, requestParams, voiceEnabled)
            AppLog.d("TileNav", "=== onTileRequest done: ${System.currentTimeMillis()-startTime}ms ===")

            // Update the watched set; start live updates only if the tile is visible (set by a real
            // enter signal or implicit enter) and its live window hasn't ended. Our own updates never start SSE.
            // Only watch the items on the currently visible page — watching every item on
            // every page floods the BT link (e.g. camera image items) with SSE traffic.
            if (pageItems.isNotEmpty()) {
                val watchSet = buildWatchedItemsSet(pageItems)
                tileStateEventSource.watchedItems = watchSet
                if (tileStateEventSource.isLiveAllowed) {
                    tileStateEventSource.start { sseUpdateCoalescer.request() }
                }
            }

            tile
        }

    /** Everything that determines how a slot's icon image looks (see [TileResourceVersion]). */
    private fun slotRender(tileItem: TileItem): SlotRender {
        val iconRef = tileItem.effectiveIcon
        val displayItem = tileItem.displayItem
        val state = displayItem.state
        val iconState = if (itemCache.statesLoaded) {
            if (tileItem.isPageNavigation) {
                // Priority: valueItem state > own state > aggregate (if enabled)
                val isActive = when {
                    tileItem.valueItemName != null -> tileItem.isDisplayActive
                    displayItem.state !in listOf("NULL", "UNDEF") -> tileItem.isDisplayActive
                    tileItem.aggregateState -> {
                        val targetPage = tileItem.targetPage
                        targetPage != null && allTileItems
                            .filter { it.page == targetPage && !it.isPageNavigation }
                            .any { it.isDisplayActive }
                    }
                    else -> false
                }
                AppLog.d("TileNav", "NAV ${tileItem.item.name}: state=${displayItem.state} valueItem=${tileItem.valueItemName} aggregate=${tileItem.aggregateState} isActive=$isActive")
                if (isActive) org.openhab.habdroid.wear.data.icon.IconState.ACTIVE
                else org.openhab.habdroid.wear.data.icon.IconState.NEUTRAL
            } else {
                // Determine which item provides the COLOR state (ring/glow)
                val colorSource = when {
                    tileItem.valueDisplay == org.openhab.habdroid.wear.data.model.ValueDisplay.COLOR -> "primary"
                    tileItem.doubleTapStateDisplay == org.openhab.habdroid.wear.data.model.ValueDisplay.COLOR -> "doubleTap"
                    else -> null
                }
                when (colorSource) {
                    "primary" -> {
                        val result = tileItem.isDisplayActive
                        AppLog.d("TileNav", "ITEM ${tileItem.item.name}: color from primary, isActive=$result")
                        if (result) org.openhab.habdroid.wear.data.icon.IconState.ACTIVE
                        else org.openhab.habdroid.wear.data.icon.IconState.INACTIVE
                    }
                    "doubleTap" -> {
                        // Get doubleTap item state from cache
                        val dblState = itemCache.getExtraItemState(tileItem.doubleTapItem!!)
                            ?: itemCache.get()?.find { it.item.name == tileItem.doubleTapItem }?.displayItem?.state
                        val dblActive = dblState != null && (dblState == "ON" || dblState == "OPEN" || (dblState.toDoubleOrNull() ?: 0.0) > 0)
                        AppLog.d("TileNav", "ITEM ${tileItem.item.name}: color from doubleTap(${tileItem.doubleTapItem}), state=$dblState, isActive=$dblActive")
                        if (dblActive) org.openhab.habdroid.wear.data.icon.IconState.ACTIVE
                        else org.openhab.habdroid.wear.data.icon.IconState.INACTIVE
                    }
                    else -> {
                        AppLog.d("TileNav", "ITEM ${tileItem.item.name}: NEUTRAL (no color source)")
                        org.openhab.habdroid.wear.data.icon.IconState.NEUTRAL
                    }
                }
            }
        } else org.openhab.habdroid.wear.data.icon.IconState.INACTIVE
        // Key the resource ID by page/slot rather than item name. Multiple slots may
        // reference the same item with different labels/commands; keying by item name
        // would collide and make both buttons render the same (last-registered) image.
        val resourceId = iconResourceId(tileItem)
        val label = resolveSlotLabel(tileItem, repository.pageLabels)

        // Determine state text: from whichever source has VALUE display
        val stateText = when {
            tileItem.isPageNavigation -> null
            tileItem.valueDisplay == org.openhab.habdroid.wear.data.model.ValueDisplay.VALUE -> {
                if (tileItem.isRangeControl) formatRangeState(displayItem)
                else formatState(state)
            }
            tileItem.doubleTapStateDisplay == org.openhab.habdroid.wear.data.model.ValueDisplay.VALUE && tileItem.doubleTapItem != null -> {
                // Get doubleTap item state for value display
                val dblState = itemCache.getExtraItemState(tileItem.doubleTapItem)
                    ?: itemCache.get()?.find { it.item.name == tileItem.doubleTapItem }?.displayItem?.state
                    ?: "NULL"
                val dblItem = itemCache.get()?.find { it.item.name == tileItem.doubleTapItem }
                if (dblItem != null && dblItem.item.isRange) formatRangeState(dblItem.item)
                else formatState(dblState)
            }
            else -> null
        }


        return SlotRender(resourceId, iconRef, state, iconState, label, stateText, tileItem.hideLabel)
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        serviceScope.future {
            val resStart = System.currentTimeMillis()
            AppLog.d("TileNav", "=== onTileResourcesRequest start, ${currentPageItems.size} page items ===")
            val resources = ResourceBuilders.Resources.Builder()
                .setVersion(resourceVersion)
            var hasFailedIcons = false

            // Load icons only for current page items (max 7)
            for (tileItem in currentPageItems) {
                val render = slotRender(tileItem)
                val iconRef = render.iconRef
                val state = render.state
                val iconState = render.iconState
                val resourceId = render.resourceId
                val label = render.label
                val stateText = render.stateText

                val rawBytes = iconResolver.resolve(iconRef, state)
                val composited = if (rawBytes != null) {
                    val format = iconResolver.detectFormat(rawBytes)
                    iconCompositor.composite(rawBytes, format, iconState, themeColor, label, stateText, render.hideLabel)
                } else null

                val imageBytes = composited
                    ?: iconCompositor.fallback(iconState, themeColor, label, stateText, render.hideLabel)

                if (imageBytes != null) {
                    resources.addIdToImageMapping(
                        resourceId,
                        ResourceBuilders.ImageResource.Builder()
                            .setInlineResource(
                                ResourceBuilders.InlineImageResource.Builder()
                                    .setData(imageBytes)
                                    .setWidthPx(IconCompositor.SIZE)
                                    .setHeightPx(IconCompositor.SIZE)
                                    .setFormat(ResourceBuilders.IMAGE_FORMAT_UNDEFINED)
                                    .build()
                            )
                            .build()
                    )
                }

                if (rawBytes == null || composited == null) {
                    hasFailedIcons = true
                    AppLog.w("TileNav", "Icon failed for '${tileItem.item.name}': iconRef='$iconRef' " +
                        "resolve=${if (rawBytes != null) "OK (${rawBytes.size}B)" else "FAILED"}, " +
                        "composite=${if (composited != null) "OK" else "FAILED"}")
                }
            }

            // Load static mic icon from assets
            loadMicIconResource(resources)

            // Load openHAB logo for title area
            loadLogoResource(resources)
            loadPlainLogoResource(resources)

            AppLog.d("TileNav", "=== onTileResourcesRequest done: ${System.currentTimeMillis()-resStart}ms ===")

            // Icons failed: retry with backoff (5s, 30s, 120s), only while the tile is visible,
            // then stop until the next enter, page change or reload.
            if (!hasFailedIcons) {
                iconRetryAttempt = 0
            } else if (tileStateEventSource.tileVisible) {
                val delayMs = IconRetryPolicy.delayMillis(iconRetryAttempt)
                if (delayMs == null) {
                    AppLog.d("TileNav", "Icons failed — retries exhausted, waiting for next enter/page change")
                } else {
                    iconRetryAttempt++
                    AppLog.d("TileNav", "Some icons failed — retry $iconRetryAttempt in ${delayMs}ms")
                    iconRetryJob?.cancel()
                    iconRetryJob = serviceScope.launch {
                        kotlinx.coroutines.delay(delayMs)
                        if (tileStateEventSource.tileVisible) requestSelfUpdate()
                    }
                }
            }

            resources.build()
        }

    override fun onTileEnterEvent(requestParams: EventBuilders.TileEnterEvent) {
        super.onTileEnterEvent(requestParams)
        handleTileEnter()
    }

    /**
     * Batched replacement for the deprecated enter/leave callbacks. Whether the platform sends the
     * legacy messages, the batched events, or both depends on the device, so both paths feed the
     * same idempotent handlers. The latest ENTER/LEAVE event decides the visibility.
     */
    override fun onRecentInteractionEventsAsync(
        events: List<EventBuilders.TileInteractionEvent>
    ): ListenableFuture<Void> {
        val latest = events
            .filter { it.eventType == EventBuilders.TileInteractionEvent.ENTER || it.eventType == EventBuilders.TileInteractionEvent.LEAVE }
            .maxByOrNull { it.timestamp }
        AppLog.d("TileNav", "onRecentInteractionEvents: ${events.size} events, latest=${latest?.eventType}")
        when (latest?.eventType) {
            EventBuilders.TileInteractionEvent.ENTER -> handleTileEnter()
            EventBuilders.TileInteractionEvent.LEAVE -> handleTileLeave()
        }
        return super.onRecentInteractionEventsAsync(events)
    }

    private var lastEnterHandledMillis = 0L

    private fun handleTileEnter() {
        // The legacy and batched callbacks can both fire for one enter
        val now = System.currentTimeMillis()
        if (tileStateEventSource.tileVisible && now - lastEnterHandledMillis < 2_000L) return
        lastEnterHandledMillis = now
        tileStateEventSource.tileVisible = true
        tileStateEventSource.beginSession()
        AppLog.d("TileNav", "onTileEnterEvent — invalidating states")
        resetIconRetries()
        iconResolver.clearNegativeCache()

        // Re-register the FCM token when the tile is opened, so a token the binding rejected
        // as UNREGISTERED self-heals. Skips the network call when the token is unchanged.
        org.openhab.habdroid.wear.notification.FcmRegistrationWorker.scheduleIfNeeded(this)

        // Invalidate states so the next onTileRequest renders the cache dimmed and starts the
        // background refresh (a single set of HTTP requests, see refreshPageStatesInBackground).
        itemCache.invalidateStates()

        // Trigger onTileRequest: renders from cache at once
        requestSelfUpdate()

        // Start SSE for live updates (non-blocking, runs in background).
        // Scope the initial watch set to the current page's items so we don't subscribe to
        // every item on every page. onTileLeaveEvent resets the current page to main, so an
        // enter lands on main; the subsequent onTileRequest re-scopes to the actual page.
        serviceScope.launch {
            val currentPage = tilePreferenceStore.currentPage.first()
            val pageItems = itemsForPage(allTileItems, currentPage)
            val watchSet = buildWatchedItemsSet(pageItems.ifEmpty { allTileItems })
            tileStateEventSource.watchedItems = watchSet

            tileStateEventSource.start { sseUpdateCoalescer.request() }
        }
    }

    /** Items belonging to [page], limited to the page's layout capacity (matches onTileRequest). */
    private fun itemsForPage(items: List<TileItem>, page: String): List<TileItem> =
        items.filter { it.page == page }
            .sortedBy { it.slot }
            .let { pageItems -> pageItems.take(pageItems.firstOrNull()?.pageLayout ?: 7) }

    override fun onTileLeaveEvent(requestParams: EventBuilders.TileLeaveEvent) {
        super.onTileLeaveEvent(requestParams)
        handleTileLeave()
    }

    private fun handleTileLeave() {
        stateRefreshJob?.cancel()
        sseUpdateCoalescer.cancel()
        tileStateEventSource.tileVisible = false
        iconRetryJob?.cancel()
        // Stop SSE/polling when tile is no longer visible
        tileStateEventSource.stop()
        // Reset to main so next time the user swipes to the tile it opens on the main page
        serviceScope.launch {
            tilePreferenceStore.setCurrentPage(TileItem.PAGE_MAIN)
        }
    }

    private fun resetIconRetries() {
        iconRetryJob?.cancel()
        iconRetryAttempt = 0
    }

    private var stateRefreshJob: Job? = null
    private var stateRefreshNames: Set<String> = emptySet()
    private var networkChangeJob: Job? = null
    private var statusDotJob: Job? = null

    /** Redraws for status-dot changes; short window so a blink start isn't delayed much. */
    private val statusDotCoalescer by lazy {
        UpdateCoalescer(serviceScope, 300L, System::currentTimeMillis) { requestSelfUpdate() }
    }

    override fun onCreate() {
        super.onCreate()
        // Default network changed while the tile is live (Bluetooth proxy → Wi-Fi handover):
        // calls started on the old network are cancelled and retried at once on the new one.
        networkChangeJob = serviceScope.launch {
            tileStateEventSource.networkChanges.collect {
                if (stateRefreshJob?.isActive == true || !itemCache.statesLoaded) {
                    AppLog.d("TileNav", "Network changed — retrying state refresh now")
                    stateRefreshJob?.cancel()
                    refreshPageStatesInBackground(stateRefreshNames)
                }
            }
        }
        // Status dot: colour follows the SSE state, blinking follows server communication.
        // Redraw only while a live session runs on an interactive screen (not merely "visible": the
        // enter flag stays set after the screen turns off), so background traffic doesn't wake the tile.
        statusDotJob = serviceScope.launch {
            combine(tileStateEventSource.sseConnected, serverActivityTracker.busy) { connected, busy ->
                statusDot(connected, busy)
            }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    if (shouldRedrawStatusDot(tileStateEventSource.isLiveAllowed, tileStateEventSource.isScreenInteractive())) {
                        statusDotCoalescer.request()
                    }
                }
        }
    }

    override fun onDestroy() {
        statusDotJob?.cancel()
        networkChangeJob?.cancel()
        super.onDestroy()
    }

    /** Refreshes the visible page's states without blocking the render, then re-renders. */
    private fun refreshPageStatesInBackground(pageItemNames: Set<String>) {
        stateRefreshNames = pageItemNames
        if (stateRefreshJob?.isActive == true) return
        stateRefreshJob = serviceScope.launch {
            val start = System.currentTimeMillis()
            AppLog.d("TileNav", "States stale — refreshing in background")
            repository.refreshStates(pageItemNames.ifEmpty { null })
                .onSuccess {
                    tileStateEventSource.lastSuccessMillis = System.currentTimeMillis()
                    AppLog.d("TileNav", "Background state refresh done: ${System.currentTimeMillis() - start}ms")
                    requestSelfUpdate()
                }
                .onFailure { e ->
                    AppLog.w("TileNav", "Background state refresh failed: ${e.message}")
                }
        }
    }

    /** Request a tile update for internal refreshes (SSE, state changes, icon retry). */
    private fun requestSelfUpdate() {
        selfUpdateRequested = true
        getUpdater(this).requestUpdate(OpenHabTileService::class.java)
    }

    /**
     * Build the set of item names to watch for SSE state changes.
     * Includes display items, action items, and Group members.
     */
    private fun buildWatchedItemsSet(items: List<TileItem>): Set<String> = watchedItemNames(items)

    private fun isScreenInteractive(): Boolean =
        (getSystemService(POWER_SERVICE) as? android.os.PowerManager)?.isInteractive ?: true

    private fun buildTile(items: List<TileItem>, pageLayout: Int, currentPage: String, requestParams: RequestBuilders.TileRequest, voiceEnabled: Boolean): TileBuilders.Tile {
        // Get screen dimensions for responsive layout
        val deviceParams = requestParams.deviceConfiguration
        // Galaxy Watch Ultra: 481px at 340dpi → 226dp
        val screenW = deviceParams.screenWidthDp.toFloat().takeIf { it > 0f } ?: 226f
        val screenH = deviceParams.screenHeightDp.toFloat().takeIf { it > 0f } ?: 226f

        val layout = if (items.isEmpty() && currentPage == TileItem.PAGE_MAIN) {
            buildEmptyState()
        } else {
            buildPageLayout(
                items, pageLayout, currentPage, screenW, screenH,
                statusDot(tileStateEventSource.sseConnected.value, serverActivityTracker.busy.value),
                supportsDynamicAnimation(requestParams.deviceConfiguration.rendererSchemaVersion),
                voiceEnabled
            )
        }

        val timeline = TimelineBuilders.Timeline.Builder()
            .addTimelineEntry(
                TimelineBuilders.TimelineEntry.Builder()
                    .setLayout(
                        LayoutElementBuilders.Layout.Builder()
                            .setRoot(layout)
                            .build()
                    )
                    .build()
            )
            .build()

        return TileBuilders.Tile.Builder()
            .setResourcesVersion(resourceVersion)
            .setTileTimeline(timeline)
            .setFreshnessIntervalMillis(0) // no periodic refresh: SSE and enter events drive updates
            .build()
    }

    private fun buildEmptyState(): LayoutElementBuilders.LayoutElement {
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_TOP)
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(
                LayoutElementBuilders.Column.Builder()
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .addContent(
                        LayoutElementBuilders.Spacer.Builder()
                            .setHeight(dp(10f))
                            .build()
                    )
                    .addContent(
                        LayoutElementBuilders.Image.Builder()
                            .setResourceId(RESOURCE_ID_LOGO)
                            .setWidth(dp(36f))
                            .setHeight(dp(36f))
                            .build()
                    )
                    .addContent(
                        LayoutElementBuilders.Spacer.Builder()
                            .setHeight(dp(60f))
                            .build()
                    )
                    .addContent(
                        LayoutElementBuilders.Text.Builder()
                            .setText("No items configured.\nUse the phone companion app\nto set up your tile.")
                            .setFontStyle(
                                LayoutElementBuilders.FontStyle.Builder()
                                    .setSize(sp(14f))
                                    .setColor(argb(0xFFCCCCCC.toInt()))
                                    .build()
                            )
                            .setMultilineAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
                            .build()
                    )
                    .build()
            )
            .build()
    }

    /**
     * Build layout for a specific page.
     * Buttons are positioned at absolute screen coordinates.
     * Title and mic are overlays that don't affect button positioning.
     */
    private fun buildPageLayout(items: List<TileItem>, pageLayout: Int, currentPage: String, screenW: Float, screenH: Float, dot: StatusDot, animate: Boolean, voiceEnabled: Boolean): LayoutElementBuilders.LayoutElement {
        val title = if (currentPage == TileItem.PAGE_MAIN) "openHAB"
            else repository.pageLabels[currentPage]?.takeIf { it.isNotBlank() }
                ?: currentPage.replaceFirstChar { it.uppercase() }

        // Use the configured layout count for position computation (not items.size)
        // This ensures correct spacing even when some slots are empty
        val count = pageLayout.coerceIn(1, 7)

        // Compute absolute button center positions (x, y) and button size for this layout
        val (rawPositions, btnSize) = computePositions(count, screenW, screenH)

        // When mic is hidden on main page, shift buttons down to vertically center
        // in the expanded space (no bottom element consuming ~38dp)
        val positions = if (currentPage == TileItem.PAGE_MAIN && !voiceEnabled) {
            val yShift = 10f // subtle shift down into freed mic space
            rawPositions.map { (x, y) -> x to y + yShift }
        } else {
            rawPositions
        }

        AppLog.d("TilePos", "=== buildPageLayout ===")

        // Single Box = full screen. Buttons + title + mic all stacked as overlays.
        val root = LayoutElementBuilders.Box.Builder()
            .setWidth(dp(screenW))
            .setHeight(dp(screenH))
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_TOP)
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)

        // Add each button at its absolute position
        val halfBtn = btnSize / 2f
        val iconSize = btnSize - 4f

        for ((index, pos) in positions.withIndex()) {
            val (cx, cy) = pos
            val padLeft = (cx - halfBtn).coerceAtLeast(0f)
            val padTop = (cy - halfBtn).coerceAtLeast(0f)

            val slotNumber = index + 1
            val tileItem = items.find { it.slot == slotNumber } ?: continue

            AppLog.d("TilePos", "  render btn$slotNumber: center=($cx,$cy) padLeft=$padLeft padTop=$padTop item=${tileItem.item.name}")

            root.addContent(
                LayoutElementBuilders.Box.Builder()
                    .setWidth(dp(screenW))
                    .setHeight(dp(screenH))
                    .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_TOP)
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
                    .setModifiers(
                        ModifiersBuilders.Modifiers.Builder()
                            .setPadding(
                                ModifiersBuilders.Padding.Builder()
                                    .setStart(dp(padLeft))
                                    .setTop(dp(padTop))
                                    .build()
                            )
                            .build()
                    )
                    .addContent(buildItemButton(tileItem, iconSize, btnSize))
                    .build()
            )
        }

        // Title overlay (top center) with wearOH logo — positioned absolutely
        // M3 guideline: hide title on small screens with dense layouts to ensure minimum tap targets
        val isSmallScreen = screenW < 225f
        val isDenseLayout = count >= 5
        val showTitle = !(isSmallScreen && isDenseLayout)

        if (showTitle) {
            val titleCenterX = screenW / 2f
            val titleCenterY = 22f // Push group toward very top
            val titleBoxW = 120f
            val titleBoxH = 36f
            val titlePadLeft = (titleCenterX - titleBoxW / 2f).coerceAtLeast(0f)
            val titlePadTop = (titleCenterY - titleBoxH / 2f).coerceAtLeast(0f)

            root.addContent(
                LayoutElementBuilders.Box.Builder()
                    .setWidth(dp(screenW))
                    .setHeight(dp(screenH))
                    .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_TOP)
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
                    .setModifiers(
                        ModifiersBuilders.Modifiers.Builder()
                            .setPadding(
                                ModifiersBuilders.Padding.Builder()
                                    .setStart(dp(titlePadLeft))
                                    .setTop(dp(titlePadTop))
                                    .build()
                            )
                            .build()
                    )
                    .addContent(
                        LayoutElementBuilders.Box.Builder()
                            .setWidth(dp(titleBoxW))
                            .setHeight(dp(titleBoxH))
                            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                            .addContent(
                                LayoutElementBuilders.Image.Builder()
                                    .setResourceId(RESOURCE_ID_LOGO)
                                    .setWidth(dp(36f))
                                    .setHeight(dp(36f))
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
        }

        // Bottom overlay: mic on main page (if voice enabled), back button on sub-pages
        val showBottomButton = currentPage != TileItem.PAGE_MAIN || voiceEnabled

        // Connection status indicator dot (bottom-right of logo in title area)
        if (showTitle) {
            val titleCenterX = screenW / 2f
            val titleCenterY = 22f
            val dotColor = dot.color
            val dotSize = 5f
            val logoDisplaySize = 36f
            val dotX = titleCenterX + (logoDisplaySize / 2f) - dotSize  // right edge of logo
            val dotY = titleCenterY + (logoDisplaySize * 0.25f)  // align with visual bottom of icon content
            root.addContent(
            LayoutElementBuilders.Box.Builder()
                .setWidth(dp(screenW))
                .setHeight(dp(screenH))
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_TOP)
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
                .setModifiers(
                    ModifiersBuilders.Modifiers.Builder()
                        .setPadding(
                            ModifiersBuilders.Padding.Builder()
                                .setStart(dp(dotX))
                                .setTop(dp(dotY))
                                .build()
                        )
                        .build()
                )
                .addContent(
                    LayoutElementBuilders.Box.Builder()
                        .setWidth(dp(dotSize))
                        .setHeight(dp(dotSize))
                        .setModifiers(
                            ModifiersBuilders.Modifiers.Builder()
                                .apply { if (dot.blinking) setOpacity(blinkOpacity(animate)) }
                                .setBackground(
                                    ModifiersBuilders.Background.Builder()
                                        .setColor(argb(dotColor))
                                        .setCorner(
                                            ModifiersBuilders.Corner.Builder()
                                                .setRadius(dp(dotSize / 2f))
                                                .build()
                                        )
                                        .build()
                                )
                                .build()
                        )
                        .build()
                )
                .build()
        )
        } // end showTitle (dot)

        if (showBottomButton) {
            root.addContent(
                LayoutElementBuilders.Box.Builder()
                    .setWidth(dp(screenW))
                    .setHeight(dp(screenH))
                    .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_BOTTOM)
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .setModifiers(
                        ModifiersBuilders.Modifiers.Builder()
                            .setPadding(
                                ModifiersBuilders.Padding.Builder()
                                    .setBottom(dp(10f))
                                    .build()
                            )
                            .build()
                    )
                    .addContent(
                        if (currentPage == TileItem.PAGE_MAIN) buildMicButton()
                        else buildBackButton()
                    )
                    .build()
            )
        }

        return root.build()
    }

    /**
     * Compute absolute (x, y) center positions for each button slot.
     * Returns positions and the button size for this layout.
     * All values in dp, relative to screen top-left (0,0).
     * Screen center is the anchor point.
     */
    private fun computePositions(count: Int, screenW: Float, screenH: Float): Pair<List<Pair<Float, Float>>, Float> {
        val btn = 64f
        val centerX = screenW / 2f
        val centerY = screenH / 2f

        AppLog.d("TilePos", "=== computePositions count=$count screenW=$screenW screenH=$screenH ===")
        AppLog.d("TilePos", "btn=$btn centerX=$centerX centerY=$centerY")

        val (positions, layoutBtn) = when (count) {
            1 -> {
                listOf(centerX to centerY) to 74f
            }
            2 -> {
                // 2 buttons horizontal, 74dp, 4dp gap (same as other layouts)
                val btn2 = 74f
                val spacing = btn2 + 4f
                val halfSpacing = spacing / 2f
                AppLog.d("TilePos", "layout2: btn2=$btn2 spacing=$spacing")
                listOf(
                    centerX - halfSpacing to centerY,
                    centerX + halfSpacing to centerY
                ) to btn2
            }
            3 -> {
                // Staggered V-shape: side buttons up, center button down
                // Larger buttons (74dp) enabled by vertical separation
                val btn3 = 74f
                val vShift = btn3 * 0.42f
                val sideY = centerY + vShift
                val centerBtnY = centerY - vShift
                val hPos = computeHorizontal2(screenW, btn3, edgeRatio = 1.5f)
                AppLog.d("TilePos", "layout3: btn3=$btn3 sideY=$sideY centerBtnY=$centerBtnY hPos=${hPos.toList()}")
                listOf(
                    hPos[0] to sideY,
                    centerX to centerBtnY,
                    hPos[1] to sideY
                ) to btn3
            }
            4 -> {
                // 2x2 square grid with 74dp buttons, matched spacing to layout 3
                val btn4 = 74f
                val spacing = btn4 + 4f // 4dp gap between adjacent buttons
                val halfSpacing = spacing / 2f
                // Shift grid up slightly to clear mic button
                val gridCenterY = centerY - 4f
                AppLog.d("TilePos", "layout4: btn4=$btn4 spacing=$spacing gridCenterY=$gridCenterY")
                listOf(
                    centerX - halfSpacing to gridCenterY - halfSpacing,
                    centerX + halfSpacing to gridCenterY - halfSpacing,
                    centerX - halfSpacing to gridCenterY + halfSpacing,
                    centerX + halfSpacing to gridCenterY + halfSpacing
                ) to btn4
            }
            5 -> {
                // 2 top + center + 2 bottom, edge_ratio=1.0
                val hPos = computeHorizontal2(screenW, btn, edgeRatio = 1.0f)
                val gap = computeGap2(screenW, btn, 1.0f)
                val vOffset = (btn + gap) / 2f
                AppLog.d("TilePos", "layout5: hPos=${hPos.toList()} gap=$gap vOffset=$vOffset")
                listOf(
                    hPos[0] to centerY - vOffset,
                    centerX to centerY,
                    hPos[1] to centerY - vOffset,
                    hPos[0] to centerY + vOffset,
                    hPos[1] to centerY + vOffset
                ) to btn
            }
            6 -> {
                // 7-item positions minus center button
                val mid = computeHorizontal3(screenW, btn, edgeRatio = 0.6f)
                val topBottomX = floatArrayOf((mid[0] + mid[1]) / 2f, (mid[1] + mid[2]) / 2f)
                val yOffset = btn * 0.85f // Fixed vertical spacing
                AppLog.d("TilePos", "layout6: mid=${mid.toList()} topBottomX=${topBottomX.toList()} yOffset=$yOffset")
                listOf(
                    topBottomX[0] to centerY - yOffset,
                    topBottomX[1] to centerY - yOffset,
                    mid[0] to centerY,
                    mid[2] to centerY,
                    topBottomX[0] to centerY + yOffset,
                    topBottomX[1] to centerY + yOffset
                ) to btn
            }
            7 -> {
                // Full: 2 top + 3 middle + 2 bottom
                val mid = computeHorizontal3(screenW, btn, edgeRatio = 0.6f)
                val topBottomX = floatArrayOf((mid[0] + mid[1]) / 2f, (mid[1] + mid[2]) / 2f)
                val yOffset = btn * 0.85f // Fixed vertical spacing
                AppLog.d("TilePos", "layout7: mid=${mid.toList()} topBottomX=${topBottomX.toList()} yOffset=$yOffset")
                listOf(
                    topBottomX[0] to centerY - yOffset,
                    topBottomX[1] to centerY - yOffset,
                    mid[0] to centerY,
                    mid[1] to centerY,
                    mid[2] to centerY,
                    topBottomX[0] to centerY + yOffset,
                    topBottomX[1] to centerY + yOffset
                ) to btn
            }
            else -> emptyList<Pair<Float, Float>>() to btn
        }

        for ((i, pos) in positions.withIndex()) {
            AppLog.d("TilePos", "  btn${i+1}: x=${pos.first} y=${pos.second}")
        }

        return positions to layoutBtn
    }

    /** Compute center X positions for 3 buttons with given edge ratio. */
    private fun computeHorizontal3(screenW: Float, btn: Float, edgeRatio: Float): FloatArray {
        val remaining = screenW - 3 * btn
        val g = remaining / (2 * edgeRatio + 2)
        val edge = g * edgeRatio
        return floatArrayOf(
            edge + btn / 2f,
            screenW / 2f,
            screenW - edge - btn / 2f
        )
    }

    /** Compute center X positions for 2 buttons with given edge ratio. */
    private fun computeHorizontal2(screenW: Float, btn: Float, edgeRatio: Float): FloatArray {
        val remaining = screenW - 2 * btn
        val g = remaining / (2 * edgeRatio + 1)
        val edge = g * edgeRatio
        return floatArrayOf(
            edge + btn / 2f,
            screenW - edge - btn / 2f
        )
    }

    /** Compute center gap for 2-button layout. */
    private fun computeGap2(screenW: Float, btn: Float, edgeRatio: Float): Float {
        val remaining = screenW - 2 * btn
        return remaining / (2 * edgeRatio + 1)
    }


    private fun buildMicButton(): LayoutElementBuilders.LayoutElement {
        val clickable = ModifiersBuilders.Clickable.Builder()
            .setId("voice_command")
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setClassName("org.openhab.habdroid.wear.ui.voice.VoiceCommandActivity")
                            .setPackageName("org.openhab.habdroid.wear")
                            .build()
                    )
                    .build()
            )
            .build()

        return LayoutElementBuilders.Box.Builder()
            .setWidth(dp(48f))
            .setHeight(dp(28f))
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(clickable)
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(0xFF333333.toInt()))
                            .setCorner(
                                ModifiersBuilders.Corner.Builder()
                                    .setRadius(dp(14f))
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .addContent(
                LayoutElementBuilders.Image.Builder()
                    .setResourceId(RESOURCE_ID_MIC)
                    .setWidth(dp(16f))
                    .setHeight(dp(16f))
                    .build()
            )
            .build()
    }

    /**
     * Back button shown at the bottom of sub-pages. Uses loadAction to navigate back to main.
     */
    private fun buildBackButton(): LayoutElementBuilders.LayoutElement {
        val clickable = ModifiersBuilders.Clickable.Builder()
            .setId("nav_back")
            .setOnClick(ActionBuilders.LoadAction.Builder().build())
            .build()

        return LayoutElementBuilders.Box.Builder()
            .setWidth(dp(48f))
            .setHeight(dp(28f))
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(clickable)
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(0xFF333333.toInt()))
                            .setCorner(
                                ModifiersBuilders.Corner.Builder()
                                    .setRadius(dp(14f))
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .addContent(
                LayoutElementBuilders.Text.Builder()
                    .setText("\u2190")
                    .setFontStyle(
                        LayoutElementBuilders.FontStyle.Builder()
                            .setSize(sp(16f))
                            .setColor(argb(0xFFFFFFFF.toInt()))
                            .build()
                    )
                    .build()
            )
            .build()
    }

    private fun buildItemButton(tileItem: TileItem, iconSize: Float = 48f, boxSize: Float = iconSize + 4f): LayoutElementBuilders.LayoutElement {
        val item = tileItem.item
        val clickable = buildItemClickable(tileItem)

        return LayoutElementBuilders.Box.Builder()
            .setWidth(dp(boxSize))
            .setHeight(dp(boxSize))
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(clickable)
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(BUTTON_CONTAINER_COLOR))
                            .setCorner(
                                ModifiersBuilders.Corner.Builder()
                                    .setRadius(dp(boxSize / 2f))
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .addContent(
                LayoutElementBuilders.Image.Builder()
                    .setResourceId(
                        // Must match the registration key in onTileResourcesRequest: page/slot,
                        // not item name, so slots sharing an item resolve to their own image.
                        iconResourceId(tileItem)
                    )
                    .setWidth(dp(iconSize))
                    .setHeight(dp(iconSize))
                    .build()
            )
            .build()
    }

    /**
     * Builds the click action for a tile item.
     * Navigation buttons → loadAction (re-renders tile with new page).
     * Contact items → no action (display only).
     * Range items → launch RotaryControlActivity.
     * Color items → launch ColorPickerActivity.
     * Rollershutter items → launch RollerShutterActivity.
     * Items with commandOptions → launch ChoicePickerActivity.
     * Switch/toggle items → launch TileActionReceiver (toggle/command).
     */
    private fun buildItemClickable(tileItem: TileItem): ModifiersBuilders.Clickable {
        val item = tileItem.item

        // Routing decision lives in TapRouting.kt; this only maps the target to a Clickable.
        return when (val target = routeTileTap(tileItem)) {
            is TapTarget.Navigate -> {
                if (target.confirm) {
                    // Needs confirmation → launch Activity for dialog
                    ModifiersBuilders.Clickable.Builder()
                        .setId("nav_page_${tileItem.targetPage}")
                        .setOnClick(
                            ActionBuilders.LaunchAction.Builder()
                                .setAndroidActivity(
                                    ActionBuilders.AndroidActivity.Builder()
                                        .setClassName("org.openhab.habdroid.wear.tile.PageNavigationActivity")
                                        .setPackageName("org.openhab.habdroid.wear")
                                        .addKeyToExtraMapping(
                                            PageNavigationActivity.EXTRA_TARGET_PAGE,
                                            ActionBuilders.AndroidStringExtra.Builder()
                                                .setValue(tileItem.targetPage ?: TileItem.PAGE_MAIN)
                                                .build()
                                        )
                                        .addKeyToExtraMapping(
                                            PageNavigationActivity.EXTRA_NEEDS_CONFIRMATION,
                                            ActionBuilders.AndroidBooleanExtra.Builder()
                                                .setValue(true)
                                                .build()
                                        )
                                        .build()
                                )
                                .build()
                        )
                        .build()
                } else {
                    // No confirmation → use LoadAction for instant navigation
                    ModifiersBuilders.Clickable.Builder()
                        .setId("nav_page_${tileItem.targetPage}")
                        .setOnClick(ActionBuilders.LoadAction.Builder().build())
                        .build()
                }
            }
            is TapTarget.None -> {
                // Contact item — display only, no action
                ModifiersBuilders.Clickable.Builder()
                    .setId("contact_${item.name}")
                    .build()
            }
            is TapTarget.QuickAction -> {
                // Item with double-tap action → route through QuickActionActivity
                ModifiersBuilders.Clickable.Builder()
                    .setId("quick_${item.name}")
                    .setOnClick(
                        ActionBuilders.LaunchAction.Builder()
                            .setAndroidActivity(
                                ActionBuilders.AndroidActivity.Builder()
                                    .setClassName("org.openhab.habdroid.wear.tile.QuickActionActivity")
                                    .setPackageName("org.openhab.habdroid.wear")
                                    .addKeyToExtraMapping(
                                        QuickActionActivity.EXTRA_ITEM_NAME,
                                        ActionBuilders.AndroidStringExtra.Builder()
                                            .setValue(tileItem.commandTargetName)
                                            .build()
                                    )
                                    .addKeyToExtraMapping(
                                        QuickActionActivity.EXTRA_DOUBLE_PRESS_ACTION,
                                        ActionBuilders.AndroidStringExtra.Builder()
                                            .setValue(
                                                tileItem.doubleTapAction
                                                    ?: tileItem.complementDoubleTapAction
                                                    ?: "auto"
                                            )
                                            .build()
                                    )
                                    .addKeyToExtraMapping(
                                        QuickActionActivity.EXTRA_DOUBLE_PRESS_ITEM,
                                        ActionBuilders.AndroidStringExtra.Builder()
                                            .setValue(tileItem.doubleTapItem ?: tileItem.commandTargetName)
                                            .build()
                                    )
                                    .apply {
                                        if (tileItem.doubleTapCommand != null) {
                                            addKeyToExtraMapping(
                                                QuickActionActivity.EXTRA_DOUBLE_PRESS_COMMAND,
                                                ActionBuilders.AndroidStringExtra.Builder()
                                                    .setValue(tileItem.doubleTapCommand)
                                                    .build()
                                            )
                                        }
                                        addKeyToExtraMapping(
                                            QuickActionActivity.EXTRA_DOUBLE_PRESS_CONFIRMATION,
                                            ActionBuilders.AndroidBooleanExtra.Builder()
                                                .setValue(tileItem.doubleTapConfirmation)
                                                .build()
                                        )
                                        addKeyToExtraMapping(
                                            QuickActionActivity.EXTRA_COMPLEMENT_SLOT,
                                            ActionBuilders.AndroidBooleanExtra.Builder()
                                                .setValue(tileItem.hasComplementAction)
                                                .build()
                                        )
                                        val primaryAction = tileItem.actionConfig
                                        if (primaryAction != null) {
                                            addKeyToExtraMapping(
                                                QuickActionActivity.EXTRA_PRIMARY_ACTION,
                                                ActionBuilders.AndroidStringExtra.Builder()
                                                    .setValue(primaryAction)
                                                    .build()
                                            )
                                        }
                                        val cmdValue = tileItem.commandValue
                                        if (cmdValue != null) {
                                            addKeyToExtraMapping(
                                                QuickActionActivity.EXTRA_SHORT_COMMAND,
                                                ActionBuilders.AndroidStringExtra.Builder()
                                                    .setValue(cmdValue)
                                                    .build()
                                            )
                                        }
                                        addKeyToExtraMapping(
                                            "needs_confirmation",
                                            ActionBuilders.AndroidBooleanExtra.Builder()
                                                .setValue(tileItem.needsConfirmation)
                                                .build()
                                        )
                                        addKeyToExtraMapping(
                                            "label",
                                            ActionBuilders.AndroidStringExtra.Builder()
                                                .setValue(tileItem.effectiveLabel)
                                                .build()
                                        )
                                    }
                                    .build()
                            )
                            .build()
                    )
                    .build()
            }
            is TapTarget.Rotary -> {
                // Range item → open rotary control screen
                ModifiersBuilders.Clickable.Builder()
                    .setId("range_${item.name}")
                    .setOnClick(
                        ActionBuilders.LaunchAction.Builder()
                            .setAndroidActivity(
                                ActionBuilders.AndroidActivity.Builder()
                                    .setClassName("org.openhab.habdroid.wear.ui.control.RotaryControlActivity")
                                    .setPackageName("org.openhab.habdroid.wear")
                                    .addKeyToExtraMapping(
                                        "item_name",
                                        ActionBuilders.AndroidStringExtra.Builder()
                                            .setValue(tileItem.commandTargetName)
                                            .build()
                                    )
                                    .build()
                            )
                            .build()
                    )
                    .build()
            }
            is TapTarget.ColorPicker -> {
                // Color item → open color picker
                ModifiersBuilders.Clickable.Builder()
                    .setId("color_${item.name}")
                    .setOnClick(
                        ActionBuilders.LaunchAction.Builder()
                            .setAndroidActivity(
                                ActionBuilders.AndroidActivity.Builder()
                                    .setClassName("org.openhab.habdroid.wear.ui.control.ColorPickerActivity")
                                    .setPackageName("org.openhab.habdroid.wear")
                                    .addKeyToExtraMapping(
                                        "item_name",
                                        ActionBuilders.AndroidStringExtra.Builder()
                                            .setValue(tileItem.commandTargetName)
                                            .build()
                                    )
                                    .build()
                            )
                            .build()
                    )
                    .build()
            }
            is TapTarget.RollerShutter -> {
                // Rollershutter item → open roller shutter control
                ModifiersBuilders.Clickable.Builder()
                    .setId("shutter_${item.name}")
                    .setOnClick(
                        ActionBuilders.LaunchAction.Builder()
                            .setAndroidActivity(
                                ActionBuilders.AndroidActivity.Builder()
                                    .setClassName("org.openhab.habdroid.wear.ui.control.RollerShutterActivity")
                                    .setPackageName("org.openhab.habdroid.wear")
                                    .addKeyToExtraMapping(
                                        "item_name",
                                        ActionBuilders.AndroidStringExtra.Builder()
                                            .setValue(tileItem.commandTargetName)
                                            .build()
                                    )
                                    .build()
                            )
                            .build()
                    )
                    .build()
            }
            is TapTarget.ChoicePicker -> {
                // Item with command options → open choice picker
                ModifiersBuilders.Clickable.Builder()
                    .setId("choice_${item.name}")
                    .setOnClick(
                        ActionBuilders.LaunchAction.Builder()
                            .setAndroidActivity(
                                ActionBuilders.AndroidActivity.Builder()
                                    .setClassName("org.openhab.habdroid.wear.ui.control.ChoicePickerActivity")
                                    .setPackageName("org.openhab.habdroid.wear")
                                    .addKeyToExtraMapping(
                                        "item_name",
                                        ActionBuilders.AndroidStringExtra.Builder()
                                            .setValue(tileItem.commandTargetName)
                                            .build()
                                    )
                                    .build()
                            )
                            .build()
                    )
                    .build()
            }
            is TapTarget.Command, is TapTarget.Toggle -> {
                // Switch/command item → toggle or send fixed command
                if (target is TapTarget.Command && target.confirm) {
                    // Needs confirmation → command was baked in by routeTileTap since the dialog shows before executing
                    val command = target.cmd
                    ModifiersBuilders.Clickable.Builder()
                        .setId("confirm_${item.name}")
                        .setOnClick(
                            ActionBuilders.LaunchAction.Builder()
                                .setAndroidActivity(
                                    ActionBuilders.AndroidActivity.Builder()
                                        .setClassName("org.openhab.habdroid.wear.tile.TileActionReceiver")
                                        .setPackageName("org.openhab.habdroid.wear")
                                        .addKeyToExtraMapping(
                                            "item_name",
                                            ActionBuilders.AndroidStringExtra.Builder()
                                                .setValue(tileItem.commandTargetName)
                                                .build()
                                        )
                                        .addKeyToExtraMapping(
                                            "command",
                                            ActionBuilders.AndroidStringExtra.Builder()
                                                .setValue(command)
                                                .build()
                                        )
                                        .addKeyToExtraMapping(
                                            "needs_confirmation",
                                            ActionBuilders.AndroidBooleanExtra.Builder()
                                                .setValue(true)
                                                .build()
                                        )
                                        .addKeyToExtraMapping(
                                            "label",
                                            ActionBuilders.AndroidStringExtra.Builder()
                                                .setValue(tileItem.effectiveLabel)
                                                .build()
                                        )
                                        .build()
                                )
                                .build()
                        )
                        .build()
                } else if (target is TapTarget.Command) {
                    // Fixed command → always send the same command regardless of state
                    ModifiersBuilders.Clickable.Builder()
                        .setId("cmd_${item.name}")
                        .setOnClick(
                            ActionBuilders.LaunchAction.Builder()
                                .setAndroidActivity(
                                    ActionBuilders.AndroidActivity.Builder()
                                        .setClassName("org.openhab.habdroid.wear.tile.TileActionReceiver")
                                        .setPackageName("org.openhab.habdroid.wear")
                                        .addKeyToExtraMapping(
                                            "item_name",
                                            ActionBuilders.AndroidStringExtra.Builder()
                                                .setValue(tileItem.commandTargetName)
                                                .build()
                                        )
                                        .addKeyToExtraMapping(
                                            "command",
                                            ActionBuilders.AndroidStringExtra.Builder()
                                                .setValue(target.cmd)
                                                .build()
                                        )
                                        .build()
                                )
                                .build()
                        )
                        .build()
                } else {
                    // Toggle item → don't bake in command; let TileActionReceiver
                    // fetch fresh state at tap time to avoid stale toggle direction
                    ModifiersBuilders.Clickable.Builder()
                        .setId("toggle_${item.name}")
                        .setOnClick(
                            ActionBuilders.LaunchAction.Builder()
                                .setAndroidActivity(
                                    ActionBuilders.AndroidActivity.Builder()
                                        .setClassName("org.openhab.habdroid.wear.tile.TileActionReceiver")
                                        .setPackageName("org.openhab.habdroid.wear")
                                        .addKeyToExtraMapping(
                                            "item_name",
                                            ActionBuilders.AndroidStringExtra.Builder()
                                                .setValue(tileItem.commandTargetName)
                                                .build()
                                        )
                                        .build()
                                )
                                .build()
                        )
                        .build()
                }
            }
            // routeTileTap never produces these (complication / quick-action targets). Render a
            // display-only button instead of failing the whole tile.
            TapTarget.ToggleControl, TapTarget.Detail, TapTarget.AutoControl -> {
                AppLog.w("TileNav", "Unexpected tile tap target $target for ${item.name}, rendering display-only")
                ModifiersBuilders.Clickable.Builder()
                    .setId("unrouted_${item.name}")
                    .build()
            }
        }
    }

    private fun formatRangeState(item: Item): String {
        val value = item.numericState
        val pattern = item.stateDescription?.pattern
        return when {
            value == null -> "\u2013"
            pattern != null -> {
                // openHAB stores QuantityType state in the item's own unit while the pattern may
                // target a different compatible unit; convert client-side (as MainUI does).
                QuantityFormatter.format(item.state, pattern)
                    ?: try {
                        String.format(pattern.replace("%unit%", ""), value.let {
                            if (it == it.toLong().toDouble()) it.toLong() else it
                        })
                    } catch (e: Exception) {
                        value.toInt().toString()
                    }
            }
            // Infer unit suffix from item type when no pattern is available
            item.type == "Dimmer" || item.type == "Rollershutter" -> "${value.toInt()}%"
            item.type.startsWith("Number:Temperature") -> "${String.format("%.0f", value)}°"
            value == value.toLong().toDouble() -> value.toLong().toString()
            else -> String.format("%.1f", value)
        }
    }

    private fun formatState(state: String): String {
        return when {
            state == "NULL" || state == "UNDEF" -> "\u2013"
            state.length > 6 -> state.take(6) + "\u2026"
            else -> state
        }
    }

    /**
     * Loads the mic SVG from assets and registers it as a tile image resource.
     * Renders the SVG as white-on-transparent at 16x16px for the pill button.
     */
    private fun loadMicIconResource(resources: ResourceBuilders.Resources.Builder) {
        try {
            val svgBytes = applicationContext.assets.open("ic_mic.svg").use { it.readBytes() }
            val size = MIC_ICON_SIZE
            val svg = com.caverock.androidsvg.SVG.getFromString(String(svgBytes, Charsets.UTF_8))
            val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            svg.documentWidth = size.toFloat()
            svg.documentHeight = size.toFloat()
            svg.renderToCanvas(canvas)

            val stream = java.io.ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
            bitmap.recycle()

            resources.addIdToImageMapping(
                RESOURCE_ID_MIC,
                ResourceBuilders.ImageResource.Builder()
                    .setInlineResource(
                        ResourceBuilders.InlineImageResource.Builder()
                            .setData(stream.toByteArray())
                            .setWidthPx(size)
                            .setHeightPx(size)
                            .setFormat(ResourceBuilders.IMAGE_FORMAT_UNDEFINED)
                            .build()
                    )
                    .build()
            )
        } catch (e: Exception) {
            AppLog.w("TileNav", "Failed to load mic icon: ${e.message}")
        }
    }

    /**
     * Loads the openHAB logo SVG from assets and registers it as an inline image
     * for the title area. Rendered at specified pixel size with optional alpha.
     */
    private fun loadLogoResource(resources: ResourceBuilders.Resources.Builder) {
        try {
            val svgBytes = applicationContext.assets.open("app_logo_gray.svg").use { it.readBytes() }
            val svg = com.caverock.androidsvg.SVG.getFromString(String(svgBytes, Charsets.UTF_8))
            // Square logo (1:1 aspect ratio)
            val height = LOGO_ICON_SIZE
            val width = height
            val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            svg.documentWidth = width.toFloat()
            svg.documentHeight = height.toFloat()
            svg.renderToCanvas(canvas)

            val stream = java.io.ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
            bitmap.recycle()

            resources.addIdToImageMapping(
                RESOURCE_ID_LOGO,
                ResourceBuilders.ImageResource.Builder()
                    .setInlineResource(
                        ResourceBuilders.InlineImageResource.Builder()
                            .setData(stream.toByteArray())
                            .setWidthPx(width)
                            .setHeightPx(height)
                            .setFormat(ResourceBuilders.IMAGE_FORMAT_UNDEFINED)
                            .build()
                    )
                    .build()
            )
        } catch (e: Exception) {
            AppLog.w("TileNav", "Failed to load logo icon: ${e.message}")
        }
    }

    private fun loadPlainLogoResource(resources: ResourceBuilders.Resources.Builder) {
        try {
            val size = LOGO_ICON_SIZE
            val svgBytes = applicationContext.assets.open("app_logo_gray.svg").use { it.readBytes() }
            val svg = com.caverock.androidsvg.SVG.getFromString(String(svgBytes, Charsets.UTF_8))
            val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            svg.documentWidth = size.toFloat()
            svg.documentHeight = size.toFloat()
            svg.renderToCanvas(canvas)

            val stream = java.io.ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
            bitmap.recycle()

            resources.addIdToImageMapping(
                RESOURCE_ID_PLAIN_LOGO,
                ResourceBuilders.ImageResource.Builder()
                    .setInlineResource(
                        ResourceBuilders.InlineImageResource.Builder()
                            .setData(stream.toByteArray())
                            .setWidthPx(size)
                            .setHeightPx(size)
                            .setFormat(ResourceBuilders.IMAGE_FORMAT_UNDEFINED)
                            .build()
                    )
                    .build()
            )
        } catch (e: Exception) {
            AppLog.w("TileNav", "Failed to load plain logo icon: ${e.message}")
        }
    }

    companion object {
        private const val RESOURCE_ID_MIC = "ic_mic"
        private const val MIC_ICON_SIZE = 16
        private const val RESOURCE_ID_LOGO = "ic_logo"
        private const val RESOURCE_ID_PLAIN_LOGO = "ic_plain_logo"
        private const val LOGO_ICON_SIZE = 108

        /** M3 Surface-Container color for button backgrounds on the tile. */
        private const val BUTTON_CONTAINER_COLOR = 0xFF2C2C2C.toInt()
    }
}

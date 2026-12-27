/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.browser.scrollbar

import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import mozilla.components.browser.state.selector.findTabOrCustomTabOrSelectedTab
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.concept.engine.EngineView
import mozilla.components.concept.engine.VerticalScrollState
import mozilla.components.support.base.feature.LifecycleAwareFeature

/**
 * Connects [EngineView] scroll updates and document metrics to [PageScrollbarView] when the scrollbar setting is
 * enabled.
 */
class PageScrollbarFeature(
    private val store: BrowserStore,
    private val engineView: EngineView,
    private val scrollbarView: PageScrollbarView,
    private val isEnabled: () -> Boolean,
    private val getTrackBounds: () -> Pair<Int, Int>,
    private val getPositionMode: () -> PageScrollbarPositionMode = { PageScrollbarPositionMode.RIGHT },
    private val getViewportHorizontalBounds: () -> Pair<Float, Float> = { 0f to 0f },
    private val customTabSessionId: String? = null,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val clockMs: () -> Long = SystemClock::uptimeMillis,
) : LifecycleAwareFeature {

    private var scope: CoroutineScope? = null

    private var currentTabId: String? = null
    private var currentUrl: String? = null
    private var wasLoading: Boolean = false
    private var isFullScreen: Boolean = false

    private var documentHeightCss: Float = 0f
    private var currentScrollXCss: Float = 0f
    private var currentScrollYCss: Float = 0f
    private var currentZoom: Float = 1f
    private var lastObservedScrollYCss: Float = 0f
    private var hasObservedScroll: Boolean = false
    private var lastDispatchedScrollYCss: Float = Float.NaN

    private var lastMetricsRequestMs: Long = 0L
    private var isMetricsRequestInFlight: Boolean = false
    private var pendingShowOnMetrics: Boolean = false

    override fun start() {
        scrollbarView.onDragStart = ::onDragStart
        scrollbarView.onDragScroll = ::onDragScroll
        scrollbarView.onDragEnd = ::onDragEnd
        updateScrollbarPosition(isUserScroll = false)

        if (!isEnabled()) {
            scrollbarView.hideImmediately()
        }

        val featureScope = CoroutineScope(mainDispatcher)
        scope = featureScope

        store.stateFlow
            .map { state ->
                val tab = state.findTabOrCustomTabOrSelectedTab(customTabSessionId)
                TabSnapshot(
                    id = tab?.id,
                    url = tab?.content?.url,
                    loading = tab?.content?.loading == true,
                    fullScreen = tab?.content?.fullScreen == true,
                )
            }
            .distinctUntilChanged()
            .onEach(::onTabSnapshotChanged)
            .launchIn(featureScope)

        engineView.verticalScrollState.onEach(::onScrollStateChanged).launchIn(featureScope)

        if (isEnabled()) {
            requestDocumentHeight(force = true)
        }
    }

    override fun stop() {
        scrollbarView.onDragStart = null
        scrollbarView.onDragScroll = null
        scrollbarView.onDragEnd = null
        scrollbarView.hideImmediately()

        isMetricsRequestInFlight = false
        pendingShowOnMetrics = false
        lastDispatchedScrollYCss = Float.NaN

        scope?.cancel()
        scope = null
    }

    private fun onTabSnapshotChanged(snapshot: TabSnapshot) {
        isFullScreen = snapshot.fullScreen
        val tabOrPageChanged = snapshot.id != currentTabId || snapshot.url != currentUrl
        val finishedLoading = wasLoading && !snapshot.loading

        currentTabId = snapshot.id
        currentUrl = snapshot.url
        wasLoading = snapshot.loading

        if (tabOrPageChanged) {
            resetPageScrollState()
            scrollbarView.hideImmediately()
        }

        if (isFullScreen || !isEnabled()) {
            scrollbarView.hideImmediately()
            return
        }

        if (tabOrPageChanged || finishedLoading) {
            requestDocumentHeight(force = true)
        }
    }

    private fun onScrollStateChanged(state: VerticalScrollState) {
        if (!isEnabled() || isFullScreen) {
            scrollbarView.hideImmediately()
            return
        }

        currentScrollXCss = state.scrollX
        currentZoom = state.zoom.takeIf { it > 0f } ?: 1f

        val (trackTop, trackBottom) = getTrackBounds()
        scrollbarView.updateTrackBounds(trackTop, trackBottom)

        val viewportHeightCss = computeViewportHeightCss()
        if (scrollbarView.isDragging) {
            if (documentHeightCss <= 0f || state.scrollY + viewportHeightCss > documentHeightCss) {
                requestDocumentHeight(force = false)
            }
            return
        }

        val scrollDelta = abs(state.scrollY - lastObservedScrollYCss)
        val scrollChanged = hasObservedScroll && scrollDelta > SCROLL_EPSILON_CSS
        hasObservedScroll = true
        lastObservedScrollYCss = state.scrollY
        currentScrollYCss = state.scrollY

        val shouldShow = state.isUserInteraction && scrollChanged
        updateScrollbarPosition(isUserScroll = shouldShow)
        if (shouldRefreshDocumentMetrics(state.scrollY, viewportHeightCss, shouldShow)) {
            if (shouldShow && documentHeightCss <= 0f) {
                pendingShowOnMetrics = true
            }
            requestDocumentHeight(force = false)
        }

        applyScrollMetrics(show = shouldShow)
    }

    private fun shouldRefreshDocumentMetrics(
        scrollY: Float,
        viewportHeightCss: Float,
        shouldShow: Boolean,
    ): Boolean {
        val missingMetrics = documentHeightCss <= 0f
        val contentGrew = viewportHeightCss > 0f && scrollY + viewportHeightCss > documentHeightCss
        val staleWhileScrolling = shouldShow && clockMs() - lastMetricsRequestMs >= METRICS_REFRESH_INTERVAL_MS
        return missingMetrics || contentGrew || staleWhileScrolling
    }

    private fun onDragStart() {
        lastDispatchedScrollYCss = Float.NaN
        val (trackTop, trackBottom) = getTrackBounds()
        scrollbarView.updateTrackBounds(trackTop, trackBottom)
        requestDocumentHeight(force = true)
    }

    private fun onDragScroll(fraction: Float) {
        if (!isEnabled() || isFullScreen) {
            return
        }

        val maxScrollYCss = computeMaxScrollYCss()
        if (maxScrollYCss <= 0f) {
            return
        }

        val clampedFraction = fraction.coerceIn(0f, 1f)
        val targetScrollYCss = clampedFraction * maxScrollYCss
        val isBoundary = clampedFraction == 0f || clampedFraction == 1f
        val movedEnough =
            lastDispatchedScrollYCss.isNaN() ||
                abs(targetScrollYCss - lastDispatchedScrollYCss) >= MIN_DISPATCH_DELTA_CSS

        if (!isBoundary && !movedEnough) {
            return
        }

        lastDispatchedScrollYCss = targetScrollYCss
        currentScrollYCss = targetScrollYCss
        lastObservedScrollYCss = targetScrollYCss
        engineView.scrollTo(currentScrollXCss, targetScrollYCss)
    }

    private fun onDragEnd() {
        lastDispatchedScrollYCss = Float.NaN
    }

    private fun requestDocumentHeight(force: Boolean) {
        if (isMetricsRequestInFlight) {
            return
        }
        val now = clockMs()
        if (!force && now - lastMetricsRequestMs < METRICS_REFRESH_INTERVAL_MS) {
            return
        }

        isMetricsRequestInFlight = true
        lastMetricsRequestMs = now
        val requestedTabId = currentTabId
        val requestedUrl = currentUrl

        engineView.requestDocumentHeight { heightCss ->
            isMetricsRequestInFlight = false
            if (scope == null || requestedTabId != currentTabId || requestedUrl != currentUrl) {
                return@requestDocumentHeight
            }
            if (heightCss != null && heightCss > 0) {
                documentHeightCss = heightCss.toFloat()
                val showNow = pendingShowOnMetrics
                pendingShowOnMetrics = false
                applyScrollMetrics(show = showNow)
            } else {
                pendingShowOnMetrics = false
            }
        }
    }

    private fun applyScrollMetrics(show: Boolean) {
        val viewportHeightCss = computeViewportHeightCss()
        if (documentHeightCss <= 0f || viewportHeightCss <= 0f) {
            return
        }

        val effectiveDocumentHeightCss = max(documentHeightCss, currentScrollYCss + viewportHeightCss)
        val maxScrollYCss = (effectiveDocumentHeightCss - viewportHeightCss).coerceAtLeast(0f)
        if (maxScrollYCss <= MIN_SCROLLABLE_DELTA_CSS) {
            scrollbarView.updateScrollState(
                scrollFraction = 0f,
                viewportToContentRatio = 1f,
                show = false,
            )
            return
        }

        val ratio = (viewportHeightCss / effectiveDocumentHeightCss).coerceIn(0f, 1f)
        val fraction = (currentScrollYCss / maxScrollYCss).coerceIn(0f, 1f)
        scrollbarView.updateScrollState(
            scrollFraction = fraction,
            viewportToContentRatio = ratio,
            show = show,
        )
    }

    private fun computeViewportHeightCss(): Float {
        val visibleHeightPx = engineView.getVisibleViewportHeight()
        if (visibleHeightPx <= 0 || currentZoom <= 0f) {
            return 0f
        }
        return visibleHeightPx / currentZoom
    }

    private fun computeMaxScrollYCss(): Float {
        val viewportHeightCss = computeViewportHeightCss()
        if (documentHeightCss <= 0f || viewportHeightCss <= 0f) {
            return 0f
        }
        val effectiveDocumentHeightCss = max(documentHeightCss, currentScrollYCss + viewportHeightCss)
        return (effectiveDocumentHeightCss - viewportHeightCss).coerceAtLeast(0f)
    }

    private fun updateScrollbarPosition(isUserScroll: Boolean) {
        val resolvedPosition =
            when (getPositionMode()) {
                PageScrollbarPositionMode.LEFT -> PageScrollbarPosition.LEFT
                PageScrollbarPositionMode.RIGHT -> PageScrollbarPosition.RIGHT
                PageScrollbarPositionMode.AUTO -> {
                    if (!isUserScroll) {
                        return
                    }
                    resolveAutoPosition()
                }
            }
        scrollbarView.setPosition(resolvedPosition)
    }

    private fun resolveAutoPosition(): PageScrollbarPosition {
        val touchPoint = engineView.getLastTouchPoint() ?: return scrollbarView.position
        val (viewportLeft, viewportRight) = getViewportHorizontalBounds()
        val viewportWidth = viewportRight - viewportLeft
        if (viewportWidth <= 0f) {
            return scrollbarView.position
        }

        val centerX = viewportLeft + viewportWidth / 2f
        val deadZoneHalfWidth = viewportWidth * AUTO_CENTER_DEAD_ZONE_HALF_RATIO
        return when {
            touchPoint.x < centerX - deadZoneHalfWidth -> PageScrollbarPosition.LEFT
            touchPoint.x > centerX + deadZoneHalfWidth -> PageScrollbarPosition.RIGHT
            else -> scrollbarView.position
        }
    }

    private fun resetPageScrollState() {
        documentHeightCss = 0f
        currentScrollXCss = 0f
        currentScrollYCss = 0f
        lastObservedScrollYCss = 0f
        hasObservedScroll = false
        lastDispatchedScrollYCss = Float.NaN
        lastMetricsRequestMs = 0L
        pendingShowOnMetrics = false
    }

    private data class TabSnapshot(
        val id: String?,
        val url: String?,
        val loading: Boolean,
        val fullScreen: Boolean,
    )

    companion object {
        private const val SCROLL_EPSILON_CSS = 0.5f
        private const val MIN_SCROLLABLE_DELTA_CSS = 16f
        private const val MIN_DISPATCH_DELTA_CSS = 1f
        private const val AUTO_CENTER_DEAD_ZONE_HALF_RATIO = 0.05f
        internal const val METRICS_REFRESH_INTERVAL_MS = 250L
    }
}

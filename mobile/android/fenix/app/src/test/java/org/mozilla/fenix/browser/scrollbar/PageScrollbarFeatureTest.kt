/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.browser.scrollbar

import android.graphics.Bitmap
import android.graphics.PointF
import android.os.Looper
import android.view.View
import androidx.core.view.OnApplyWindowInsetsListener
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import mozilla.components.browser.state.action.ContentAction
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.browser.state.state.createTab
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.concept.engine.EngineSession
import mozilla.components.concept.engine.EngineView
import mozilla.components.concept.engine.VerticalScrollState
import mozilla.components.concept.engine.selection.SelectionActionDelegate
import mozilla.components.support.test.robolectric.testContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PageScrollbarFeatureTest {

    private lateinit var store: BrowserStore
    private lateinit var engineView: FakeEngineView
    private lateinit var scrollbarView: PageScrollbarView
    private var scrollbarEnabled = true
    private var scrollbarPositionMode = PageScrollbarPositionMode.RIGHT
    private var viewportHorizontalBounds = 0f to 1000f
    private var currentTimeMs = 1000L

    @Before
    fun setUp() {
        val tab = createTab(url = "https://example.com", id = "tab-1")
        store = BrowserStore(BrowserState(tabs = listOf(tab), selectedTabId = tab.id))
        engineView = FakeEngineView(visibleHeightPx = 1000, documentHeightCss = 3000)
        scrollbarView =
            PageScrollbarView(testContext).apply {
                layout(0, 0, 36, 1000)
            }
        scrollbarEnabled = true
        scrollbarPositionMode = PageScrollbarPositionMode.RIGHT
        viewportHorizontalBounds = 0f to 1000f
        currentTimeMs = 1000L
    }

    @Test
    fun `GIVEN scrollbar option is disabled WHEN user scrolls THEN scrollbar remains hidden`() {
        scrollbarEnabled = false
        val feature = createFeature()
        feature.start()

        engineView.emitScroll(scrollY = 0f, isUserInteraction = false)
        engineView.emitScroll(scrollY = 200f, isUserInteraction = true)
        shadowOf(Looper.getMainLooper()).idleFor(200L, TimeUnit.MILLISECONDS)

        assertEquals(0f, scrollbarView.currentAlpha, 0.001f)
        feature.stop()
    }

    @Test
    fun `GIVEN scrollable document WHEN user scrolls THEN scrollbar appears with matching position`() {
        val feature = createFeature()
        feature.start()

        engineView.emitScroll(scrollY = 0f, zoom = 2f, isUserInteraction = false)
        engineView.emitScroll(scrollY = 1250f, zoom = 2f, isUserInteraction = true)
        shadowOf(Looper.getMainLooper()).idleFor(200L, TimeUnit.MILLISECONDS)

        // viewportHeightCss = 1000 / 2 = 500, maxScrollYCss = 3000 - 500 = 2500
        assertTrue(scrollbarView.currentAlpha > 0.5f)
        assertEquals(0.5f, scrollbarView.scrollFraction, 0.01f)
        assertEquals(500f / 3000f, scrollbarView.viewportToContentRatio, 0.01f)
        feature.stop()
    }

    @Test
    fun `GIVEN programmatic scroll WHEN scroll updates arrive THEN scrollbar stays hidden`() {
        val feature = createFeature()
        feature.start()

        engineView.emitScroll(scrollY = 0f, zoom = 2f, isUserInteraction = false)
        engineView.emitScroll(scrollY = 500f, zoom = 2f, isUserInteraction = false)
        shadowOf(Looper.getMainLooper()).idleFor(200L, TimeUnit.MILLISECONDS)

        assertEquals(0f, scrollbarView.currentAlpha, 0.001f)
        feature.stop()
    }

    @Test
    fun `GIVEN scrollbar drag WHEN dragging from top to bottom THEN scrolls full document body preserving scrollX`() {
        val feature = createFeature()
        feature.start()

        engineView.emitScroll(scrollX = 40f, scrollY = 0f, zoom = 2f, isUserInteraction = false)
        engineView.emitScroll(scrollX = 40f, scrollY = 100f, zoom = 2f, isUserInteraction = true)

        scrollbarView.onDragStart?.invoke()
        scrollbarView.onDragScroll?.invoke(0.5f)
        scrollbarView.onDragScroll?.invoke(1f)
        scrollbarView.onDragScroll?.invoke(0f)
        scrollbarView.onDragEnd?.invoke()

        // viewportHeightCss = 500, maxScrollYCss = 2500
        assertEquals(listOf(40f to 1250f, 40f to 2500f, 40f to 0f), engineView.scrollToCalls)
        feature.stop()
    }

    @Test
    fun `GIVEN visible scrollbar WHEN tab enters fullscreen THEN scrollbar hides immediately`() {
        val feature = createFeature()
        feature.start()

        engineView.emitScroll(scrollY = 0f, zoom = 2f, isUserInteraction = false)
        engineView.emitScroll(scrollY = 400f, zoom = 2f, isUserInteraction = true)
        shadowOf(Looper.getMainLooper()).idleFor(200L, TimeUnit.MILLISECONDS)
        assertTrue(scrollbarView.currentAlpha > 0.5f)

        store.dispatch(ContentAction.FullScreenChangedAction("tab-1", fullScreenEnabled = true))

        assertEquals(0f, scrollbarView.currentAlpha, 0.001f)
        feature.stop()
    }

    @Test
    fun `GIVEN delayed document metrics WHEN user scrolls first THEN scrollbar appears when metrics arrive`() {
        engineView.deferMetrics = true
        val feature = createFeature()
        feature.start()

        engineView.emitScroll(scrollY = 0f, zoom = 2f, isUserInteraction = false)
        engineView.emitScroll(scrollY = 500f, zoom = 2f, isUserInteraction = true)
        assertEquals(0f, scrollbarView.currentAlpha, 0.001f)

        engineView.deliverPendingMetrics(3000)
        shadowOf(Looper.getMainLooper()).idleFor(200L, TimeUnit.MILLISECONDS)

        assertTrue(scrollbarView.currentAlpha > 0.5f)
        assertEquals(500f / 2500f, scrollbarView.scrollFraction, 0.01f)
        feature.stop()
    }

    @Test
    fun `GIVEN left position preference WHEN feature starts and updates THEN positions scrollbar on left`() {
        scrollbarPositionMode = PageScrollbarPositionMode.LEFT
        val feature = createFeature()
        feature.start()

        assertEquals(PageScrollbarPosition.LEFT, scrollbarView.position)

        scrollbarPositionMode = PageScrollbarPositionMode.RIGHT
        engineView.emitScroll(scrollY = 100f, zoom = 2f, isUserInteraction = true)
        assertEquals(PageScrollbarPosition.RIGHT, scrollbarView.position)
        feature.stop()
    }

    @Test
    fun `GIVEN auto position mode WHEN user scrolls from left or right half THEN moves scrollbar to matching side`() {
        scrollbarPositionMode = PageScrollbarPositionMode.AUTO
        val feature = createFeature()
        feature.start()

        assertEquals(PageScrollbarPosition.RIGHT, scrollbarView.position)

        engineView.emitScroll(scrollY = 0f, zoom = 2f, isUserInteraction = false)

        engineView.recordedTouchPoint = PointF(200f, 500f)
        engineView.emitScroll(scrollY = 200f, zoom = 2f, isUserInteraction = true)
        assertEquals(PageScrollbarPosition.LEFT, scrollbarView.position)

        engineView.recordedTouchPoint = PointF(800f, 500f)
        engineView.emitScroll(scrollY = 400f, zoom = 2f, isUserInteraction = true)
        assertEquals(PageScrollbarPosition.RIGHT, scrollbarView.position)
        feature.stop()
    }

    @Test
    fun `GIVEN auto position mode WHEN user scrolls inside center dead zone THEN retains current side`() {
        scrollbarPositionMode = PageScrollbarPositionMode.AUTO
        val feature = createFeature()
        feature.start()

        engineView.emitScroll(scrollY = 0f, zoom = 2f, isUserInteraction = false)

        engineView.recordedTouchPoint = PointF(200f, 500f)
        engineView.emitScroll(scrollY = 200f, zoom = 2f, isUserInteraction = true)
        assertEquals(PageScrollbarPosition.LEFT, scrollbarView.position)

        engineView.recordedTouchPoint = PointF(510f, 500f)
        engineView.emitScroll(scrollY = 400f, zoom = 2f, isUserInteraction = true)
        assertEquals(PageScrollbarPosition.LEFT, scrollbarView.position)
        feature.stop()
    }

    @Test
    fun `GIVEN auto position mode WHEN programmatic scroll occurs THEN does not switch sides`() {
        scrollbarPositionMode = PageScrollbarPositionMode.AUTO
        val feature = createFeature()
        feature.start()

        engineView.emitScroll(scrollY = 0f, zoom = 2f, isUserInteraction = false)
        engineView.recordedTouchPoint = PointF(150f, 500f)
        engineView.emitScroll(scrollY = 300f, zoom = 2f, isUserInteraction = false)

        assertEquals(PageScrollbarPosition.RIGHT, scrollbarView.position)
        feature.stop()
    }

    @Test
    fun `GIVEN auto position mode in offset window WHEN user scrolls THEN compares against viewport midpoint`() {
        scrollbarPositionMode = PageScrollbarPositionMode.AUTO
        viewportHorizontalBounds = 400f to 1000f
        val feature = createFeature()
        feature.start()

        engineView.emitScroll(scrollY = 0f, zoom = 2f, isUserInteraction = false)

        // Midpoint of [400, 1000] is 700, so 550 is in the left half of the viewport.
        engineView.recordedTouchPoint = PointF(550f, 500f)
        engineView.emitScroll(scrollY = 200f, zoom = 2f, isUserInteraction = true)
        assertEquals(PageScrollbarPosition.LEFT, scrollbarView.position)

        engineView.recordedTouchPoint = PointF(850f, 500f)
        engineView.emitScroll(scrollY = 400f, zoom = 2f, isUserInteraction = true)
        assertEquals(PageScrollbarPosition.RIGHT, scrollbarView.position)
        feature.stop()
    }

    private fun createFeature() =
        PageScrollbarFeature(
            store = store,
            engineView = engineView,
            scrollbarView = scrollbarView,
            isEnabled = { scrollbarEnabled },
            getTrackBounds = { 0 to 1000 },
            getPositionMode = { scrollbarPositionMode },
            getViewportHorizontalBounds = { viewportHorizontalBounds },
            mainDispatcher = UnconfinedTestDispatcher(),
            clockMs = { currentTimeMs },
        )

    private class FakeEngineView(
        private val visibleHeightPx: Int,
        var documentHeightCss: Int?,
    ) : EngineView {
        private val scrollStateFlow = MutableStateFlow(VerticalScrollState())
        val scrollToCalls = mutableListOf<Pair<Float, Float>>()
        var deferMetrics: Boolean = false
        var recordedTouchPoint: PointF? = null
        private var pendingMetricsCallback: ((Int?) -> Unit)? = null

        override val verticalScrollPosition = MutableStateFlow(0f)
        override val verticalScrollDelta = MutableStateFlow(0f)
        override val verticalScrollState = scrollStateFlow
        override var selectionActionDelegate: SelectionActionDelegate? = null

        fun emitScroll(
            scrollX: Float = 0f,
            scrollY: Float = 0f,
            zoom: Float = 1f,
            isUserInteraction: Boolean = false,
        ) {
            scrollStateFlow.value =
                VerticalScrollState(
                    scrollX = scrollX,
                    scrollY = scrollY,
                    zoom = zoom,
                    isUserInteraction = isUserInteraction,
                )
        }

        fun deliverPendingMetrics(heightCss: Int?) {
            val callback = pendingMetricsCallback
            pendingMetricsCallback = null
            callback?.invoke(heightCss)
        }

        override fun getVisibleViewportHeight(): Int = visibleHeightPx

        override fun getLastTouchPoint(): PointF? = recordedTouchPoint?.let { PointF(it.x, it.y) }

        override fun requestDocumentHeight(onResult: (Int?) -> Unit) {
            if (deferMetrics) {
                pendingMetricsCallback = onResult
            } else {
                onResult(documentHeightCss)
            }
        }

        override fun scrollTo(scrollX: Float, scrollY: Float) {
            scrollToCalls.add(scrollX to scrollY)
        }

        override fun asView(): View = throw UnsupportedOperationException()

        override fun render(session: EngineSession) = Unit

        override fun release() = Unit

        override fun captureThumbnail(onFinish: (Bitmap?) -> Unit) = onFinish(null)

        override fun setVerticalClipping(clippingHeight: Int) = Unit

        override fun setDynamicToolbarMaxHeight(height: Int) = Unit

        override fun setActivityContext(context: android.content.Context?) = Unit

        override fun addWindowInsetsListener(key: String, listener: OnApplyWindowInsetsListener?) = Unit

        override fun removeWindowInsetsListener(key: String) = Unit
    }
}

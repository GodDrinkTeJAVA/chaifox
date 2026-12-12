/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.browser.scrollbar

import android.graphics.RectF
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.coordinatorlayout.widget.CoordinatorLayout
import java.util.concurrent.TimeUnit
import mozilla.components.support.test.robolectric.testContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PageScrollbarViewTest {

    private lateinit var view: PageScrollbarView

    @Before
    fun setUp() {
        view = PageScrollbarView(testContext)
        view.layout(0, 0, 36, 1000)
        view.updateTrackBounds(topPx = 100, bottomPx = 900)
    }

    @Test
    fun `GIVEN hidden scrollbar WHEN touch down occurs THEN touch is not intercepted`() {
        val event = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 18f, 150f, 0)

        assertFalse(view.onTouchEvent(event))
        assertFalse(view.isDragging)
        event.recycle()
    }

    @Test
    fun `GIVEN non-scrollable page WHEN scroll state updates THEN scrollbar stays hidden`() {
        view.updateScrollState(scrollFraction = 0f, viewportToContentRatio = 1f, show = true)
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(view.isScrollable)
        assertEquals(0f, view.currentAlpha, 0.001f)
    }

    @Test
    fun `GIVEN visible scrollbar WHEN touching outside thumb THEN touch passes through`() {
        view.updateScrollState(scrollFraction = 0f, viewportToContentRatio = 0.2f, show = true)
        shadowOf(Looper.getMainLooper()).idleFor(200L, TimeUnit.MILLISECONDS)

        val thumb = RectF()
        assertTrue(view.computeThumbRect(thumb))

        val farBelowThumbY = thumb.bottom + 300f
        val event = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 18f, farBelowThumbY, 0)

        assertFalse(view.onTouchEvent(event))
        assertFalse(view.isDragging)
        event.recycle()
    }

    @Test
    fun `GIVEN visible scrollbar WHEN dragging thumb across track THEN reports fractions from 0 to 1`() {
        var dragStarted = false
        var dragEnded = false
        val draggedFractions = mutableListOf<Float>()

        view.onDragStart = { dragStarted = true }
        view.onDragScroll = { draggedFractions.add(it) }
        view.onDragEnd = { dragEnded = true }

        view.updateScrollState(scrollFraction = 0f, viewportToContentRatio = 0.2f, show = true)
        shadowOf(Looper.getMainLooper()).idleFor(200L, TimeUnit.MILLISECONDS)

        val thumb = RectF()
        assertTrue(view.computeThumbRect(thumb))
        val grabY = thumb.centerY()

        val down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 18f, grabY, 0)
        assertTrue(view.onTouchEvent(down))
        assertTrue(dragStarted)
        assertTrue(view.isDragging)

        val moveBottom = MotionEvent.obtain(0L, 16L, MotionEvent.ACTION_MOVE, 18f, 950f, 0)
        assertTrue(view.onTouchEvent(moveBottom))
        assertEquals(1f, draggedFractions.last(), 0.001f)

        val moveTop = MotionEvent.obtain(0L, 32L, MotionEvent.ACTION_MOVE, 18f, 0f, 0)
        assertTrue(view.onTouchEvent(moveTop))
        assertEquals(0f, draggedFractions.last(), 0.001f)

        val up = MotionEvent.obtain(0L, 48L, MotionEvent.ACTION_UP, 18f, 0f, 0)
        assertTrue(view.onTouchEvent(up))
        assertFalse(view.isDragging)
        assertTrue(dragEnded)

        down.recycle()
        moveBottom.recycle()
        moveTop.recycle()
        up.recycle()
    }

    @Test
    fun `GIVEN visible scrollbar WHEN idle past auto-hide delay THEN fades out`() {
        view.updateScrollState(scrollFraction = 0.25f, viewportToContentRatio = 0.25f, show = true)
        shadowOf(Looper.getMainLooper()).idleFor(200L, TimeUnit.MILLISECONDS)
        assertTrue(view.currentAlpha > 0.5f)

        shadowOf(Looper.getMainLooper())
            .idleFor(
                PageScrollbarView.AUTO_HIDE_DELAY_MS + 500L,
                TimeUnit.MILLISECONDS,
            )
        assertEquals(0f, view.currentAlpha, 0.001f)
    }

    @Test
    fun `GIVEN left and right position settings WHEN setPosition is called THEN aligns thumb and gravity accordingly`() {
        view.layoutParams = CoordinatorLayout.LayoutParams(36, ViewGroup.LayoutParams.MATCH_PARENT)
        view.updateScrollState(scrollFraction = 0.5f, viewportToContentRatio = 0.2f, show = true)

        view.setPosition(PageScrollbarPosition.LEFT)
        val leftThumb = RectF()
        assertTrue(view.computeThumbRect(leftThumb))
        assertTrue(leftThumb.left < view.width / 2f)
        assertEquals(Gravity.LEFT, (view.layoutParams as CoordinatorLayout.LayoutParams).gravity)

        view.setPosition(PageScrollbarPosition.RIGHT)
        val rightThumb = RectF()
        assertTrue(view.computeThumbRect(rightThumb))
        assertTrue(rightThumb.left > view.width / 2f)
        assertEquals(Gravity.RIGHT, (view.layoutParams as CoordinatorLayout.LayoutParams).gravity)
    }

    @Test
    fun `GIVEN active drag WHEN hideImmediately is called THEN ends drag and hides thumb`() {
        var dragEnded = false
        view.onDragEnd = { dragEnded = true }

        view.updateScrollState(scrollFraction = 0f, viewportToContentRatio = 0.2f, show = true)
        shadowOf(Looper.getMainLooper()).idleFor(200L, TimeUnit.MILLISECONDS)

        val thumb = RectF()
        assertTrue(view.computeThumbRect(thumb))

        val down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 18f, thumb.centerY(), 0)
        assertTrue(view.onTouchEvent(down))
        assertTrue(view.isDragging)

        view.hideImmediately()

        assertFalse(view.isDragging)
        assertTrue(dragEnded)
        assertEquals(0f, view.currentAlpha, 0.001f)
        down.recycle()
    }
}

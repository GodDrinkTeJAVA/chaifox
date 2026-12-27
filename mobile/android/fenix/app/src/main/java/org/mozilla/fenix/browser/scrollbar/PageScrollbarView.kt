/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.browser.scrollbar

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.VisibleForTesting
import androidx.coordinatorlayout.widget.CoordinatorLayout
import com.google.android.material.R as materialR
import com.google.android.material.color.MaterialColors
import kotlin.math.roundToInt

/** Horizontal side of the browser viewport where the page scrollbar is displayed. */
enum class PageScrollbarPosition {
    LEFT,
    RIGHT,
}

/** User preference controlling which edge displays the page scrollbar. */
enum class PageScrollbarPositionMode {
    AUTO,
    LEFT,
    RIGHT,
}

/**
 * Overlay vertical scrollbar for web pages that fades in during scrolling and supports dragging to scrub across the
 * full document height.
 */
class PageScrollbarView
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val thumbWidthIdlePx = THUMB_WIDTH_IDLE_DP * density
    private val thumbWidthDraggingPx = THUMB_WIDTH_DRAGGING_DP * density
    private val thumbEndMarginPx = THUMB_END_MARGIN_DP * density
    private val minThumbHeightPx = MIN_THUMB_HEIGHT_DP * density
    private val verticalTrackPaddingPx = VERTICAL_TRACK_PADDING_DP * density
    private val touchVerticalSlopPx = TOUCH_VERTICAL_SLOP_DP * density

    private val fillBaseColor = MaterialColors.getColor(this, materialR.attr.colorOnSurface, DEFAULT_FILL_COLOR)
    private val strokeBaseColor = MaterialColors.getColor(this, materialR.attr.colorSurface, DEFAULT_STROKE_COLOR)

    private val fillPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillBaseColor
        }

    private val strokePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = THUMB_STROKE_WIDTH_DP * density
            color = strokeBaseColor
        }

    private val thumbRect = RectF()
    private var alphaAnimator: ValueAnimator? = null
    private var targetAlpha: Float = 0f

    private var trackTopPx: Int = 0
    private var trackBottomPx: Int = 0
    private var grabOffsetY: Float = 0f

    @VisibleForTesting internal var currentAlpha: Float = 0f

    @VisibleForTesting internal var scrollFraction: Float = 0f

    @VisibleForTesting internal var viewportToContentRatio: Float = 1f

    @VisibleForTesting internal var isScrollable: Boolean = false

    /** Side of the viewport where this scrollbar is positioned. */
    var position: PageScrollbarPosition = PageScrollbarPosition.RIGHT
        private set

    /** True while the user is actively dragging the scrollbar thumb. */
    var isDragging: Boolean = false
        private set

    var onDragStart: (() -> Unit)? = null
    var onDragScroll: ((fraction: Float) -> Unit)? = null
    var onDragEnd: (() -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    private val hideRunnable = Runnable {
        if (!isDragging) {
            animateAlphaTo(0f, FADE_OUT_DURATION_MS)
        }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Updates which horizontal edge of the viewport displays the scrollbar. */
    @SuppressLint("RtlHardcoded")
    fun setPosition(newPosition: PageScrollbarPosition) {
        val targetGravity =
            if (newPosition == PageScrollbarPosition.LEFT) {
                Gravity.LEFT
            } else {
                Gravity.RIGHT
            }

        var gravityChanged = false
        when (val params = layoutParams) {
            is CoordinatorLayout.LayoutParams -> {
                if (params.gravity != targetGravity) {
                    params.gravity = targetGravity
                    layoutParams = params
                    gravityChanged = true
                }
            }
            is FrameLayout.LayoutParams -> {
                if (params.gravity != targetGravity) {
                    params.gravity = targetGravity
                    layoutParams = params
                    gravityChanged = true
                }
            }
        }

        if (position == newPosition && !gravityChanged) {
            return
        }

        position = newPosition
        if (gravityChanged) {
            requestLayout()
        }
        invalidate()
    }

    /** Updates the vertical bounds (in parent coordinates) available for the scrollbar track. */
    fun updateTrackBounds(topPx: Int, bottomPx: Int) {
        if (trackTopPx == topPx && trackBottomPx == bottomPx) {
            return
        }
        trackTopPx = topPx
        trackBottomPx = bottomPx
        invalidate()
    }

    /** Updates thumb size and position from the current scroll state. */
    fun updateScrollState(
        scrollFraction: Float,
        viewportToContentRatio: Float,
        show: Boolean,
    ) {
        val clampedRatio = viewportToContentRatio.coerceIn(0f, 1f)
        this.viewportToContentRatio = clampedRatio
        this.isScrollable = clampedRatio < 1f

        if (!isDragging) {
            this.scrollFraction = scrollFraction.coerceIn(0f, 1f)
        }

        if (!isScrollable && !isDragging) {
            hideImmediately()
            return
        }

        if (show && isScrollable) {
            showTemporarily()
        }
        invalidate()
    }

    /** Immediately hides the scrollbar and cancels any active drag or fade animation. */
    fun hideImmediately() {
        mainHandler.removeCallbacks(hideRunnable)
        alphaAnimator?.cancel()
        alphaAnimator = null
        if (isDragging) {
            isDragging = false
            parent?.requestDisallowInterceptTouchEvent(false)
            onDragEnd?.invoke()
        }
        targetAlpha = 0f
        currentAlpha = 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (currentAlpha <= 0f || !computeThumbRect(thumbRect)) {
            return
        }

        val fillAlpha = if (isDragging) DRAG_FILL_ALPHA else IDLE_FILL_ALPHA
        fillPaint.alpha = (currentAlpha * fillAlpha).roundToInt().coerceIn(0, MAX_COLOR_ALPHA)
        strokePaint.alpha = (currentAlpha * STROKE_ALPHA).roundToInt().coerceIn(0, MAX_COLOR_ALPHA)

        val cornerRadius = thumbRect.width() / 2f
        canvas.drawRoundRect(thumbRect, cornerRadius, cornerRadius, fillPaint)
        canvas.drawRoundRect(thumbRect, cornerRadius, cornerRadius, strokePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean =
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> handleTouchDown(event)
            MotionEvent.ACTION_MOVE -> handleTouchMove(event)
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> handleTouchEnd()
            else -> false
        }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDetachedFromWindow() {
        mainHandler.removeCallbacks(hideRunnable)
        alphaAnimator?.cancel()
        alphaAnimator = null
        super.onDetachedFromWindow()
    }

    @VisibleForTesting
    internal fun computeThumbRect(outRect: RectF): Boolean {
        if (!isScrollable || width <= 0) {
            return false
        }

        val trackTop = effectiveTrackTop()
        val trackBottom = effectiveTrackBottom()
        val trackHeight = trackBottom - trackTop
        if (trackHeight <= 0f) {
            return false
        }

        val thumbHeight = computeThumbHeight(trackHeight)
        val maxTravel = (trackHeight - thumbHeight).coerceAtLeast(0f)
        val thumbTop = trackTop + scrollFraction * maxTravel
        val thumbWidth = if (isDragging) thumbWidthDraggingPx else thumbWidthIdlePx

        val left =
            if (position == PageScrollbarPosition.LEFT) {
                thumbEndMarginPx
            } else {
                width - thumbEndMarginPx - thumbWidth
            }
        val right = left + thumbWidth

        outRect.set(left, thumbTop, right, thumbTop + thumbHeight)
        return true
    }

    private fun handleTouchDown(event: MotionEvent): Boolean {
        if (!isScrollable || currentAlpha <= MIN_INTERACTIVE_ALPHA) {
            return false
        }
        if (!computeThumbRect(thumbRect)) {
            return false
        }

        val hitTop = thumbRect.top - touchVerticalSlopPx
        val hitBottom = thumbRect.bottom + touchVerticalSlopPx
        if (event.y !in hitTop..hitBottom) {
            return false
        }

        isDragging = true
        grabOffsetY = event.y - thumbRect.top
        mainHandler.removeCallbacks(hideRunnable)
        alphaAnimator?.cancel()
        alphaAnimator = null
        targetAlpha = 1f
        currentAlpha = 1f
        parent?.requestDisallowInterceptTouchEvent(true)
        onDragStart?.invoke()
        invalidate()
        return true
    }

    private fun handleTouchMove(event: MotionEvent): Boolean {
        if (!isDragging) {
            return false
        }

        val trackTop = effectiveTrackTop()
        val trackHeight = (effectiveTrackBottom() - trackTop).coerceAtLeast(0f)
        val thumbHeight = computeThumbHeight(trackHeight)
        val maxTravel = (trackHeight - thumbHeight).coerceAtLeast(0f)
        if (maxTravel <= 0f) {
            return true
        }

        val newTop = (event.y - grabOffsetY).coerceIn(trackTop, trackTop + maxTravel)
        val newFraction = ((newTop - trackTop) / maxTravel).coerceIn(0f, 1f)
        scrollFraction = newFraction
        onDragScroll?.invoke(newFraction)
        invalidate()
        return true
    }

    private fun handleTouchEnd(): Boolean {
        if (!isDragging) {
            return false
        }

        isDragging = false
        parent?.requestDisallowInterceptTouchEvent(false)
        onDragEnd?.invoke()
        scheduleAutoHide()
        invalidate()
        performClick()
        return true
    }

    private fun showTemporarily() {
        mainHandler.removeCallbacks(hideRunnable)
        if (currentAlpha < 1f && targetAlpha != 1f) {
            animateAlphaTo(1f, FADE_IN_DURATION_MS)
        }
        if (!isDragging) {
            scheduleAutoHide()
        }
    }

    private fun scheduleAutoHide() {
        mainHandler.removeCallbacks(hideRunnable)
        mainHandler.postDelayed(hideRunnable, AUTO_HIDE_DELAY_MS)
    }

    private fun animateAlphaTo(target: Float, durationMs: Long) {
        alphaAnimator?.cancel()
        targetAlpha = target
        if (durationMs <= 0L || currentAlpha == target) {
            currentAlpha = target
            invalidate()
            return
        }
        alphaAnimator =
            ValueAnimator.ofFloat(currentAlpha, target).apply {
                duration = durationMs
                addUpdateListener { animator ->
                    currentAlpha = animator.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    private fun effectiveTrackTop(): Float {
        val baseTop = if (trackBottomPx > trackTopPx) trackTopPx else paddingTop
        return baseTop + verticalTrackPaddingPx
    }

    private fun effectiveTrackBottom(): Float {
        val baseBottom = if (trackBottomPx > trackTopPx) trackBottomPx else (height - paddingBottom)
        return baseBottom - verticalTrackPaddingPx
    }

    private fun computeThumbHeight(trackHeight: Float): Float {
        val clampedMin = minThumbHeightPx.coerceAtMost(trackHeight)
        val maxThumbHeight = (trackHeight * MAX_THUMB_TRACK_RATIO).coerceIn(clampedMin, trackHeight)
        return (trackHeight * viewportToContentRatio).coerceIn(clampedMin, maxThumbHeight)
    }

    companion object {
        private const val THUMB_WIDTH_IDLE_DP = 5f
        private const val THUMB_WIDTH_DRAGGING_DP = 8f
        private const val THUMB_END_MARGIN_DP = 4f
        private const val THUMB_STROKE_WIDTH_DP = 1f
        private const val MIN_THUMB_HEIGHT_DP = 48f
        private const val VERTICAL_TRACK_PADDING_DP = 8f
        private const val TOUCH_VERTICAL_SLOP_DP = 16f
        private const val MAX_THUMB_TRACK_RATIO = 0.5f

        private const val IDLE_FILL_ALPHA = 140
        private const val DRAG_FILL_ALPHA = 220
        private const val STROKE_ALPHA = 90
        private const val MAX_COLOR_ALPHA = 255
        private const val MIN_INTERACTIVE_ALPHA = 0.05f

        private const val DEFAULT_FILL_COLOR = Color.DKGRAY
        private const val DEFAULT_STROKE_COLOR = Color.WHITE

        private const val FADE_IN_DURATION_MS = 120L
        private const val FADE_OUT_DURATION_MS = 300L
        internal const val AUTO_HIDE_DELAY_MS = 1500L
    }
}

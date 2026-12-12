/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.feature.contextmenu

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PointF
import android.graphics.Rect
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

private const val POPUP_ANIMATION_DURATION_MS = 120L
private const val POPUP_INITIAL_SCALE = 0.92f

/** Computed top-left coordinates of the floating context menu inside its container. */
internal data class MenuPosition(
    val x: Int,
    val y: Int,
)

/**
 * Calculates the top-left coordinates for a floating context menu positioned next to [anchor] while staying within
 * [safeBounds]. When [anchor] is null, the menu is centered inside [safeBounds].
 */
internal fun calculateMenuPosition(
    anchor: PointF?,
    safeBounds: Rect,
    menuWidth: Int,
    menuHeight: Int,
    horizontalOffset: Int,
    isRtl: Boolean = false,
): MenuPosition {
    val safeLeft = safeBounds.left
    val safeTop = safeBounds.top
    val safeRight = safeBounds.right
    val safeBottom = safeBounds.bottom
    val safeWidth = (safeRight - safeLeft).coerceAtLeast(0)
    val safeHeight = (safeBottom - safeTop).coerceAtLeast(0)
    val maxLeft = (safeRight - menuWidth).coerceAtLeast(safeLeft)
    val maxTop = (safeBottom - menuHeight).coerceAtLeast(safeTop)

    if (anchor == null) {
        val centeredX = safeLeft + ((safeWidth - menuWidth) / 2).coerceAtLeast(0)
        val centeredY = safeTop + ((safeHeight - menuHeight) / 2).coerceAtLeast(0)
        return MenuPosition(centeredX, centeredY)
    }

    val touchX = anchor.x.roundToInt()
    val touchY = anchor.y.roundToInt()

    val rightCandidate = touchX + horizontalOffset
    val leftCandidate = touchX - horizontalOffset - menuWidth

    val fitsRight = rightCandidate >= safeLeft && rightCandidate + menuWidth <= safeRight
    val fitsLeft = leftCandidate >= safeLeft && leftCandidate + menuWidth <= safeRight

    val x =
        when {
            !isRtl && fitsRight -> rightCandidate
            !isRtl && fitsLeft -> leftCandidate
            isRtl && fitsLeft -> leftCandidate
            isRtl && fitsRight -> rightCandidate
            else -> {
                val spaceRight = safeRight - touchX
                val spaceLeft = touchX - safeLeft
                val preferred =
                    if (spaceRight > spaceLeft || (spaceRight == spaceLeft && !isRtl)) {
                        rightCandidate
                    } else {
                        leftCandidate
                    }
                preferred.coerceIn(safeLeft, maxLeft)
            }
        }

    val fitsBelow = touchY >= safeTop && touchY + menuHeight <= safeBottom
    val fitsAbove = touchY - menuHeight >= safeTop && touchY <= safeBottom

    val y =
        when {
            fitsBelow -> touchY
            fitsAbove -> touchY - menuHeight
            else -> touchY.coerceIn(safeTop, maxTop)
        }

    return MenuPosition(x, y)
}

/**
 * Transparent full-window overlay container that measures and positions a single floating menu card beside an optional
 * screen-space touch anchor while keeping the card inside system bar and screen margins.
 */
internal class ContextMenuPopupContainer(
    context: Context,
    private val anchorScreenPoint: PointF?,
) : FrameLayout(context) {
    private val desiredPopupWidthPx =
        context.resources.getDimensionPixelSize(R.dimen.mozac_feature_contextmenu_popup_width)
    private val edgeMarginPx =
        context.resources.getDimensionPixelSize(R.dimen.mozac_feature_contextmenu_popup_edge_margin)
    private val horizontalOffsetPx =
        context.resources.getDimensionPixelSize(R.dimen.mozac_feature_contextmenu_popup_horizontal_offset)

    private var safeInsets: Insets = Insets.NONE
    private val safeBounds = Rect()
    private val screenLocation = IntArray(2)
    private var hasAnimated = false

    init {
        clipChildren = false
        clipToPadding = false
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val newInsets =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
            if (newInsets != safeInsets) {
                safeInsets = newInsets
                requestLayout()
            }
            insets
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)

        val safeLeft = safeInsets.left + edgeMarginPx
        val safeTop = safeInsets.top + edgeMarginPx
        val safeRight = (width - safeInsets.right - edgeMarginPx).coerceAtLeast(safeLeft)
        val safeBottom = (height - safeInsets.bottom - edgeMarginPx).coerceAtLeast(safeTop)
        safeBounds.set(safeLeft, safeTop, safeRight, safeBottom)

        val child = getChildAt(0)
        if (child != null) {
            val menuWidth = desiredPopupWidthPx.coerceAtMost(safeBounds.width())
            val childWidthSpec = MeasureSpec.makeMeasureSpec(menuWidth, MeasureSpec.EXACTLY)
            val childHeightSpec = MeasureSpec.makeMeasureSpec(safeBounds.height(), MeasureSpec.AT_MOST)
            child.measure(childWidthSpec, childHeightSpec)
        }

        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val child = getChildAt(0) ?: return

        getLocationOnScreen(screenLocation)
        val localAnchor =
            anchorScreenPoint?.let {
                PointF(it.x - screenLocation[0], it.y - screenLocation[1])
            }

        val position =
            calculateMenuPosition(
                anchor = localAnchor,
                safeBounds = safeBounds,
                menuWidth = child.measuredWidth,
                menuHeight = child.measuredHeight,
                horizontalOffset = horizontalOffsetPx,
                isRtl = layoutDirection == View.LAYOUT_DIRECTION_RTL,
            )

        child.layout(
            position.x,
            position.y,
            position.x + child.measuredWidth,
            position.y + child.measuredHeight,
        )

        if (!hasAnimated && child.measuredWidth > 0 && child.measuredHeight > 0) {
            hasAnimated = true
            animateEntrance(child, localAnchor, position)
        }
    }

    private fun animateEntrance(
        card: View,
        localAnchor: PointF?,
        position: MenuPosition,
    ) {
        if (!ValueAnimator.areAnimatorsEnabled()) return

        val pivotX =
            ((localAnchor?.x ?: (position.x + card.measuredWidth / 2f)) - position.x)
                .coerceIn(0f, card.measuredWidth.toFloat())
        val pivotY =
            ((localAnchor?.y ?: (position.y + card.measuredHeight / 2f)) - position.y)
                .coerceIn(0f, card.measuredHeight.toFloat())

        card.pivotX = pivotX
        card.pivotY = pivotY
        card.alpha = 0f
        card.scaleX = POPUP_INITIAL_SCALE
        card.scaleY = POPUP_INITIAL_SCALE
        card
            .animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(POPUP_ANIMATION_DURATION_MS)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }
}

/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.feature.contextmenu

import android.graphics.PointF
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContextMenuPopupContainerTest {

    private val wideBounds = Rect(12, 50, 688, 900)
    private val narrowBounds = Rect(12, 50, 378, 780)

    @Test
    fun `GIVEN null anchor WHEN calculateMenuPosition THEN menu is centered in safe bounds`() {
        val pos =
            calculateMenuPosition(
                anchor = null,
                safeBounds = wideBounds,
                menuWidth = 252,
                menuHeight = 400,
                horizontalOffset = 12,
            )

        assertEquals(12 + (676 - 252) / 2, pos.x)
        assertEquals(50 + (850 - 400) / 2, pos.y)
    }

    @Test
    fun `GIVEN LTR anchor with space on right and below WHEN calculateMenuPosition THEN menu opens to right and below`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(350f, 350f),
                safeBounds = wideBounds,
                menuWidth = 252,
                menuHeight = 400,
                horizontalOffset = 12,
                isRtl = false,
            )

        assertEquals(362, pos.x)
        assertEquals(350, pos.y)
    }

    @Test
    fun `GIVEN LTR anchor near right edge WHEN calculateMenuPosition THEN menu flips to left of anchor`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(550f, 350f),
                safeBounds = wideBounds,
                menuWidth = 252,
                menuHeight = 400,
                horizontalOffset = 12,
                isRtl = false,
            )

        assertEquals(550 - 12 - 252, pos.x)
        assertEquals(350, pos.y)
    }

    @Test
    fun `GIVEN anchor near bottom edge WHEN calculateMenuPosition THEN menu flips above anchor`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(350f, 700f),
                safeBounds = wideBounds,
                menuWidth = 252,
                menuHeight = 400,
                horizontalOffset = 12,
                isRtl = false,
            )

        assertEquals(362, pos.x)
        assertEquals(300, pos.y)
    }

    @Test
    fun `GIVEN narrow screen and center anchor WHEN calculateMenuPosition THEN menu clamps within safe bounds`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(150f, 410f),
                safeBounds = narrowBounds,
                menuWidth = 252,
                menuHeight = 400,
                horizontalOffset = 12,
                isRtl = false,
            )

        assertEquals(378 - 252, pos.x)
        assertEquals(780 - 400, pos.y)
    }

    @Test
    fun `GIVEN RTL layout with space on left WHEN calculateMenuPosition THEN menu opens to left of anchor`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(350f, 350f),
                safeBounds = wideBounds,
                menuWidth = 252,
                menuHeight = 400,
                horizontalOffset = 12,
                isRtl = true,
            )

        assertEquals(350 - 12 - 252, pos.x)
        assertEquals(350, pos.y)
    }
}

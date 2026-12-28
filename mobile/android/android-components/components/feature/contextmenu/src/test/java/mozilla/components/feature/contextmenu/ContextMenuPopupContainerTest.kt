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
            )

        assertEquals(12 + (676 - 252) / 2, pos.x)
        assertEquals(50 + (850 - 400) / 2, pos.y)
    }

    @Test
    fun `GIVEN anchor with room on all sides WHEN calculateMenuPosition THEN menu is centered on anchor`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(350f, 350f),
                safeBounds = wideBounds,
                menuWidth = 252,
                menuHeight = 400,
            )

        assertEquals(224, pos.x)
        assertEquals(150, pos.y)
    }

    @Test
    fun `GIVEN anchor near left edge WHEN calculateMenuPosition THEN menu clamps to left of safe bounds`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(80f, 350f),
                safeBounds = wideBounds,
                menuWidth = 252,
                menuHeight = 400,
            )

        assertEquals(12, pos.x)
        assertEquals(150, pos.y)
    }

    @Test
    fun `GIVEN anchor near right edge WHEN calculateMenuPosition THEN menu clamps to right of safe bounds`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(620f, 350f),
                safeBounds = wideBounds,
                menuWidth = 252,
                menuHeight = 400,
            )

        assertEquals(688 - 252, pos.x)
        assertEquals(150, pos.y)
    }

    @Test
    fun `GIVEN anchor in lower third of screen WHEN calculateMenuPosition THEN menu stays centered on anchor`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(350f, 650f),
                safeBounds = wideBounds,
                menuWidth = 252,
                menuHeight = 400,
            )

        assertEquals(224, pos.x)
        assertEquals(450, pos.y)
    }

    @Test
    fun `GIVEN anchor near bottom edge WHEN calculateMenuPosition THEN menu clamps to bottom of safe bounds`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(350f, 820f),
                safeBounds = wideBounds,
                menuWidth = 252,
                menuHeight = 400,
            )

        assertEquals(224, pos.x)
        assertEquals(500, pos.y)
    }

    @Test
    fun `GIVEN anchor near top edge WHEN calculateMenuPosition THEN menu clamps to top of safe bounds`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(350f, 100f),
                safeBounds = wideBounds,
                menuWidth = 252,
                menuHeight = 400,
            )

        assertEquals(224, pos.x)
        assertEquals(50, pos.y)
    }

    @Test
    fun `GIVEN narrow screen and center-left anchor WHEN calculateMenuPosition THEN menu centers on anchor instead of pushing right`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(150f, 410f),
                safeBounds = narrowBounds,
                menuWidth = 252,
                menuHeight = 400,
            )

        assertEquals(24, pos.x)
        assertEquals(210, pos.y)
    }

    @Test
    fun `GIVEN narrow screen and left anchor WHEN calculateMenuPosition THEN menu clamps to left edge`() {
        val pos =
            calculateMenuPosition(
                anchor = PointF(100f, 410f),
                safeBounds = narrowBounds,
                menuWidth = 252,
                menuHeight = 400,
            )

        assertEquals(12, pos.x)
        assertEquals(210, pos.y)
    }
}

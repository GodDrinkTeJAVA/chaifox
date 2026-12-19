/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.compose.base.snackbar

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import mozilla.components.compose.base.theme.AcornTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SnackbarTest {
    @get:Rule val composeTestRule = createComposeRule()

    @Test
    fun `WHEN snackbar has actionLabel THEN tapping snackbar performs action and shows tap hint`() {
        var actionCount = 0
        composeTestRule.setContent {
            AcornTheme {
                Snackbar(
                    snackbarData =
                        SnackbarData(
                            visuals =
                                SnackbarVisuals(
                                    message = "Tab closed",
                                    actionLabel = "UNDO",
                                ),
                            dismiss = {},
                            performAction = { actionCount++ },
                        )
                )
            }
        }

        composeTestRule.onNodeWithText("Tap: Undo", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag(SNACKBAR_TEST_TAG).performClick()

        assertEquals(1, actionCount)
    }

    @Test
    fun `WHEN snackbar has actionLabel and dismiss button THEN dismiss icon dismisses without performing action`() {
        var actionCount = 0
        var dismissCount = 0
        composeTestRule.setContent {
            AcornTheme {
                Snackbar(
                    snackbarData =
                        SnackbarData(
                            visuals =
                                SnackbarVisuals(
                                    message = "Download failed",
                                    actionLabel = "Details",
                                    withDismissAction = true,
                                ),
                            dismiss = { dismissCount++ },
                            performAction = { actionCount++ },
                        )
                )
            }
        }

        composeTestRule.onNodeWithText("Tap: Details", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Dismiss message").performClick()

        assertEquals(0, actionCount)
        assertEquals(1, dismissCount)
    }

    @Test
    fun `WHEN formatting action label THEN all-uppercase labels are capitalized and mixed-case preserved`() {
        assertEquals("Undo", formatActionLabel("UNDO"))
        assertEquals("Edit", formatActionLabel("EDIT"))
        assertEquals("Retry", formatActionLabel("RETRY"))
        assertEquals("Try again", formatActionLabel("Try again"))
        assertEquals("Manage settings", formatActionLabel("Manage settings"))
        assertEquals("Details", formatActionLabel("Details"))
    }

    @Test
    fun `WHEN snackbar has no actionLabel THEN tapping snackbar does not perform action and hides hint`() {
        var actionCount = 0
        composeTestRule.setContent {
            AcornTheme {
                Snackbar(
                    snackbarData =
                        SnackbarData(
                            visuals =
                                SnackbarVisuals(
                                    message = "Link copied",
                                ),
                            dismiss = {},
                            performAction = { actionCount++ },
                        )
                )
            }
        }

        composeTestRule.onNodeWithTag(SNACKBAR_BUTTON_TEST_TAG, useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag(SNACKBAR_TEST_TAG).performClick()

        assertEquals(0, actionCount)
    }
}

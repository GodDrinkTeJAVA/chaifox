/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.compose.base.snackbar

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
    fun `WHEN snackbar is clickable without actionLabel THEN tapping snackbar performs action and hides button`() {
        var actionCount = 0
        composeTestRule.setContent {
            AcornTheme {
                Snackbar(
                    snackbarData =
                        SnackbarData(
                            visuals =
                                SnackbarVisuals(
                                    message = "New tab opened",
                                    isClickable = true,
                                ),
                            dismiss = {},
                            performAction = { actionCount++ },
                        )
                )
            }
        }

        composeTestRule.onNodeWithTag(SNACKBAR_BUTTON_TEST_TAG).assertDoesNotExist()
        composeTestRule.onNodeWithTag(SNACKBAR_TEST_TAG).performClick()

        assertEquals(1, actionCount)
    }

    @Test
    fun `WHEN snackbar is not clickable THEN tapping snackbar does not perform action`() {
        var actionCount = 0
        composeTestRule.setContent {
            AcornTheme {
                Snackbar(
                    snackbarData =
                        SnackbarData(
                            visuals =
                                SnackbarVisuals(
                                    message = "Link copied",
                                    isClickable = false,
                                ),
                            dismiss = {},
                            performAction = { actionCount++ },
                        )
                )
            }
        }

        composeTestRule.onNodeWithTag(SNACKBAR_TEST_TAG).performClick()

        assertEquals(0, actionCount)
    }
}

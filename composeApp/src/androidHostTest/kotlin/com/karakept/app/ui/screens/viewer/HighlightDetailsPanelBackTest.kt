package com.karakept.app.ui.screens.viewer

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performTextInput
import com.karakept.app.data.model.Highlight
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class HighlightDetailsPanelBackTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `leaving with Back saves the note`() {
        val saved = mutableListOf<Triple<String, String?, String?>>()
        var dismissed = false
        composeTestRule.setContent {
            MaterialTheme {
                HighlightDetailsPanel(
                    visible = true,
                    highlight = Highlight(
                        id = "h1", bookmarkId = "b1", text = "word", startOffset = 0, endOffset = 4,
                        note = null, color = "blue", createdAt = 0L
                    ),
                    onUpdateHighlight = { id, note, color -> saved += Triple(id, note, color) },
                    onDeleteHighlight = {},
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeTestRule.onNode(hasSetTextAction()).performTextInput("my note")
        composeTestRule.runOnUiThread { composeTestRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeTestRule.waitForIdle()

        assertEquals(listOf<Triple<String, String?, String?>>(Triple("h1", "my note", "blue")), saved)
        assertTrue(dismissed)
    }
}

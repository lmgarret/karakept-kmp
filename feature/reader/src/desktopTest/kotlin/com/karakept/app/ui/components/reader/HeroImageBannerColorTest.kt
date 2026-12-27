package com.karakept.app.ui.components.reader

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import kotlin.test.Test
import kotlin.test.assertEquals

/** The title is white for the scrim over an image, and unreadable in white without one. */
@OptIn(ExperimentalTestApi::class)
class HeroImageBannerColorTest {
    private val scheme = lightColorScheme()

    private fun titleColor(localPath: String?): Color {
        val layouts = mutableListOf<TextLayoutResult>()
        runComposeUiTest {
            setContent {
                MaterialTheme(colorScheme = scheme) {
                    HeroImageBanner(title = "A title", bannerImageLocalPath = localPath)
                }
            }
            onNodeWithText("A title").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        }
        return layouts.single().layoutInput.style.color
    }

    @Test
    fun withoutAnImage_theTitleTakesTheThemeColor() {
        assertEquals(scheme.onSurfaceVariant, titleColor(localPath = null))
    }

    @Test
    fun overAnImage_theTitleIsWhite() {
        assertEquals(Color.White, titleColor(localPath = "/nonexistent.jpg"))
    }
}

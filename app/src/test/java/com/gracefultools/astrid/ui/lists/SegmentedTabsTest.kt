package com.gracefultools.astrid.ui.lists

import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.gracefultools.astrid.ui.theme.AstridTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The segmented control's words are looked at as pixels: the text node is there even when covered. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp")
class SegmentedTabsTest {
    @get:Rule val compose = createComposeRule()

    private fun darkPixels(label: String): Int {
        val pixels = compose.onNodeWithText(label).captureToImage().toPixelMap()
        return (0 until pixels.width).sumOf { x ->
            (0 until pixels.height).count { y -> pixels[x, y].let { it.red < 0.4f && it.green < 0.4f && it.blue < 0.4f } }
        }
    }

    @Test
    fun `ADEV-718 the chosen tab's label is drawn on its thumb, not under it`() {
        compose.setContent { AstridTheme { SegmentedTabs(listOf(null to "Filters", null to "Members"), selected = 0, onSelect = {}) } }
        assertTrue("the other tab is the control for this check", darkPixels("Members") > 20)
        assertTrue("the chosen tab is blank", darkPixels("Filters") > 20)
    }
}

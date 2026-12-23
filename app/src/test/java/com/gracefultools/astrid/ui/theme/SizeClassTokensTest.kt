package com.gracefultools.astrid.ui.theme

import com.astrid.design.AstridTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/** ADEV-1093: the widths the layout changes at are the shared ones, not Android's own. */
class SizeClassTokensTest {
    @Test
    fun `ADEV-1093 the size classes are the shared widths`() {
        assertEquals(744f, SizeClass.regularMinWidth.value)
        assertEquals(1100f, SizeClass.wideMinWidth.value)
        assertEquals(AstridTokens.Layout.threeColumnBreakpoint, SizeClass.wideMinWidth)
    }

    @Test
    fun `ADEV-1093 the hand-written width goes once the pinned core has the token`() {
        val tokens = File("src/main/java/com/astrid/design/AstridTokens.kt").readText()
        val sizes = File("src/main/java/com/gracefultools/astrid/ui/theme/PaneSizes.kt").readText()
        assertFalse(
            "AstridTokens now has sizeClassRegularMinWidth: read SizeClass from AstridTokens.Layout and delete this test (ADEV-1055)",
            "sizeClassRegularMinWidth" in tokens && "744.dp" in sizes,
        )
    }
}

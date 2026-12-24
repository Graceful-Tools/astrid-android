package com.gracefultools.astrid.ui.theme

import com.astrid.design.AstridTokens
import org.junit.Assert.assertEquals
import org.junit.Test

/** ADEV-1093: the widths the layout changes at are the shared ones, not Android's own. */
class SizeClassTokensTest {
    @Test
    fun `ADEV-1093 the size classes are the shared widths`() {
        assertEquals(744f, SizeClass.regularMinWidth.value)
        assertEquals(1100f, SizeClass.wideMinWidth.value)
        assertEquals(AstridTokens.Layout.sizeClassRegularMinWidth, SizeClass.regularMinWidth)
        assertEquals(AstridTokens.Layout.sizeClassWideMinWidth, SizeClass.wideMinWidth)
    }
}

package com.gracefultools.astrid.ui.tasks

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import com.gracefultools.astrid.model.LeadingControl
import com.gracefultools.astrid.model.ListChip
import com.gracefultools.astrid.model.TaskRow
import com.gracefultools.astrid.ui.theme.AstridTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ADEV-1095: a task row whose change has not reached the server looks like any other row, as on iOS.
 * No "Waiting to send" line and no dimming (Jon, 2026-12-22; core `design/EXCEPTIONS.md` AN10).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp", sdk = [35])
class UnsentRowTest {
    @get:Rule val compose = createComposeRule()

    private val sent = TaskRow(id = "t1", title = "Water plants", priority = 2, leading = LeadingControl(kind = "checkbox"))
    private var row by mutableStateOf(sent)
    private var embedded by mutableStateOf(false)

    private fun drawn(next: TaskRow): Bitmap {
        row = next
        compose.waitForIdle()
        return compose.onNodeWithTag("host").captureToImage().asAndroidBitmap()
    }

    private fun assertUnsentLooksSent(row: TaskRow) {
        val before = drawn(row)
        assertFalse("the capture drew something", before.sameAs(drawn(row.copy(title = "Another title"))))
        val unsent = drawn(row.copy(isPending = true))
        compose.onAllNodesWithText("Waiting to send", substring = true, useUnmergedTree = true).fetchSemanticsNodes()
            .let { assertEquals("rows saying Waiting to send", 0, it.size) }
        assertTrue("an unsent row draws exactly as a sent one", before.sameAs(unsent))
    }

    private fun show() = compose.setContent {
        AstridTheme { Box(Modifier.testTag("host")) { TaskRowView(row, onLeading = {}, onOpen = {}, embedded = embedded) } }
    }

    @Test
    fun `ADEV-1095 an unsent row with nothing under its title looks like a sent one`() {
        show()
        assertUnsentLooksSent(sent)
    }

    @Test
    fun `ADEV-1095 an unsent row with a list chip looks like a sent one`() {
        show()
        assertUnsentLooksSent(sent.copy(listChips = listOf(ListChip(name = "Garden"))))
    }

    @Test
    fun `ADEV-1095 an unsent board card looks like a sent one`() {
        embedded = true
        show()
        assertUnsentLooksSent(sent)
    }
}

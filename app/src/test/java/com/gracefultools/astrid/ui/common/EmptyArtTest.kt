package com.gracefultools.astrid.ui.common

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.gracefultools.astrid.ui.theme.AstridTheme
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ADEV-1359 (core ADEV-1356): beside an empty state's speech bubble, the character gives way on a
 * narrow phone, so a long word fits the bubble. She was a fixed 160 at every width.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w600dp-h900dp-xhdpi")
class EmptyArtTest {
    @get:Rule val compose = createComposeRule()

    /** The bubble as [EmptyState] lays it out on a phone [phone] wide: 24 on each side. */
    private fun show(phone: Int, message: String) = compose.setContent {
        AstridTheme { AstridSpeechBubble(message, Modifier.width((phone - 48).dp)) }
    }

    /** The words a line break cuts in two. */
    private fun splitWords(message: String): List<String> {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(message).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        val layout = results.single()
        return (0 until layout.lineCount - 1).map { layout.getLineEnd(it) }
            .filter { message[it - 1].isLetter() && message[it].isLetter() }
            .map { end -> message.substring(message.lastIndexOf(' ', end - 1) + 1).substringBefore(' ') }
    }

    @Test
    fun `ADEV-1359 every fixture case is the width the core's rule answers`() {
        val fixture = Json.parseToJsonElement(File("src/test/resources/core-contracts/empty-art.json").readText()).jsonObject
        val cases = fixture.getValue("cases").jsonArray.map { it.jsonObject }
        assertTrue("the fixture has cases", cases.size >= 5)
        for (case in cases) {
            val row = case.getValue("request").jsonObject.getValue("rowWidth").jsonPrimitive.float
            val want = case.getValue("answer").jsonObject.getValue("value").jsonObject.getValue("art").jsonPrimitive.float
            assertEquals(case.getValue("name").jsonPrimitive.content, want, emptyArtWidth(row.dp).value, 0.01f)
        }
    }

    @Test
    fun `ADEV-1359 on a 412 phone the character is drawn 136 wide`() {
        show(412, "Hi")
        val art = compose.onNodeWithTag(CHARACTER_TAG, useUnmergedTree = true).getBoundsInRoot()
        assertEquals(136f, (art.right - art.left).value, 0.5f)
    }

    @Test
    fun `ADEV-1359 the longest German word is whole on a 412 phone`() {
        val message = "Lass uns anfangen zusammenzuarbeiten!"
        show(412, message)
        assertEquals(emptyList<String>(), splitWords(message))
    }
}

package com.gracefultools.astrid.ui.common

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.astrid.design.AstridBrand
import com.astrid.design.AstridTokens
import com.gracefultools.astrid.ui.theme.AstridColors
import com.gracefultools.astrid.ui.theme.LocalAstridColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * ADEV-342: with no photo, a person's face is their initials **on the accent fill, in accent-text**,
 * the rule astrid-core settled as register DS38 (ADEV-404, core 3502619) and iOS draws. Web's
 * neutral surface is the stray. A partner brand whose accent needs dark text must get dark
 * initials, so the palette here has accent-text that isn't white.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp-mdpi")
class AvatarInitialsDs38Test {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val accent = Color(0xFFFFC107)
    private val accentText = Color(0xFF1A1A1A)
    private val partner = AstridColors(
        AstridTokens.light(
            AstridBrand(accent = accent, accentHover = accent, accentInk = Color(0xFF6B4E00), accentInkDark = accent, accentText = accentText),
        ),
    )

    private fun SemanticsNodeInteraction.textColor(): Color {
        val results = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single().layoutInput.style.color
    }

    @Test
    fun `ADEV-342 initials without a photo sit on the accent fill in accent-text (DS38)`() {
        compose.setContent {
            CompositionLocalProvider(LocalAstridColors provides partner) {
                Box(Modifier.testTag("face")) { Avatar(image = null, initials = "JP", size = 100.dp, shape = RowFaceShape) }
            }
        }
        compose.waitForIdle()
        assertEquals("initials are drawn in accent-text", accentText, compose.onNodeWithText("JP").textColor())

        val bounds = compose.onNodeWithTag("face").fetchSemanticsNode().boundsInWindow
        val decor = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(bitmap))
        // Left of the glyphs, clear of the rounded corner.
        val fill = bitmap.getPixel((bounds.left + bounds.width * 0.1f).toInt(), (bounds.top + bounds.height * 0.5f).toInt())
        assertEquals("the face is filled with the accent", accent.toArgb(), fill)
    }

    @Test
    fun `ADEV-342 no screen draws its own initials fallback, every face goes through Avatar`() {
        val root = File("src/main/java/com/gracefultools/astrid/ui")
        assertTrue("sources not found from ${File(".").absolutePath}", root.isDirectory)
        // A Text whose content is someone's initials, outside Faces.kt.
        val handRolled = Regex("""\bText\(\s*[\w.?]*initials\b""")
        val offenders = root.walkTopDown().filter { it.extension == "kt" && it.name != "Faces.kt" }.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line -> if (handRolled.containsMatchIn(line)) "${file.name}:${i + 1}" else null }
        }.toList()
        assertTrue("draw a face with Avatar (DS38):\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }
}

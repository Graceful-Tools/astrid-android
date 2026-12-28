package com.gracefultools.astrid.ui.detail

import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.TouchSize
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** iOS ADEV-1361: the comment field is as tall as the add-task field, and so are the buttons beside it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp")
class CommentFieldHeightTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `ADEV-1361 the attach button is the add-task field's height`() {
        val core = FakeCore().apply {
            answer("taskDetail", """{"task":{"id":"t1","title":"Plan","description":""},"fieldOrder":[],"descriptionBlocks":[],"comments":[],"subtasks":[]}""")
        }
        val vm = TaskDetailViewModel(core, "t1", Dispatchers.Unconfined)
        compose.setContent { AstridTheme { TaskDetailScreen(vm, onBack = {}) } }
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("detail:comment")).fetchSemanticsNodes().isNotEmpty() }
        val button = compose.onNode(hasContentDescription("Attach a file")).getBoundsInRoot()
        assertEquals(TouchSize.hitTarget, button.bottom - button.top)
    }
}

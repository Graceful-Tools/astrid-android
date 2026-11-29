package com.gracefultools.astrid.ui.agentsconnections

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.ui.theme.AstridTheme
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ADEV-443 slice 2: the screen's Add opens the catalog's list, and a tool's steps end with the test. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h1600dp")
class ConnectionFlowsScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun vm() = AgentsConnectionsViewModel(
        FakeCore().apply {
            answer("agents", """{"agents":[{"id":"claude","name":"Claude","mode":"off"}],"credentials":[],"copilot":{"connected":false}}""")
            answer("connections", """{"connections":[],"sections":[],"reviewCount":0}""")
        },
        UnconfinedTestDispatcher(),
    )

    @Test
    fun `ADEV-443 Add under Can access shows the catalog, then a tool's steps`() {
        val vm = vm()
        compose.setContent { AstridTheme { AgentsConnectionsScreen(vm, onBack = {}, onOpen = {}) } }
        compose.waitForIdle()
        vm.startAdd(DIRECTION_INBOUND)
        compose.onNodeWithTag("ac-picker").assertIsDisplayed()
        compose.onNodeWithText("Something else").assertIsDisplayed()
        compose.onNodeWithText("REST API").assertDoesNotExist()
        compose.onNodeWithText("Cursor").performScrollTo().performClick()
        // Cursor works as you or as claude@: the question comes first.
        compose.onNodeWithText("Works as me").performClick()
        compose.onNodeWithTag("ac-steps-cursor").assertIsDisplayed()
        compose.onNodeWithText("Ask the tool to list your lists.").assertIsDisplayed()
    }

    @Test
    fun `ADEV-443 Connect on a Not connected agent asks who runs it`() {
        val vm = vm()
        compose.setContent { AstridTheme { AgentsConnectionsScreen(vm, onBack = {}, onOpen = {}) } }
        compose.waitForIdle()
        compose.onNodeWithTag("ac-agent-claude").performClick()
        compose.onNodeWithTag("ac-connect-choose").assertIsDisplayed()
        compose.onNodeWithText("I run it").assertIsDisplayed()
    }
}

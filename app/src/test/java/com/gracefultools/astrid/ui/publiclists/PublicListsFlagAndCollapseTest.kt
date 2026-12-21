package com.gracefultools.astrid.ui.publiclists

import androidx.compose.runtime.collectAsState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.Preferences
import com.gracefultools.astrid.ui.sidebar.SidebarDrawer
import com.gracefultools.astrid.ui.sidebar.SidebarSection
import com.gracefultools.astrid.ui.sidebar.SidebarViewModel
import com.gracefultools.astrid.ui.tasks.TaskListViewModel
import com.gracefultools.astrid.ui.theme.AstridTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ADEV-891, the Android half of web ADEV-884 and core D79 (ADEV-885). The server's `public_lists`
 * flag, read as the core's `features.publicLists`: off, no public list shows anywhere (sidebar,
 * browser, copy); null or on, they show, as the other flags do. And both public sidebar sections
 * hide and show from their heading, remembered per device.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp")
class PublicListsFlagAndCollapseTest {
    @get:Rule val compose = createComposeRule()

    private val catalogue = """[
        {"id":"p1","name":"Reading","taskCount":12,"memberCount":3,"publicListType":"collaborative"},
        {"id":"p2","name":"Recipes","taskCount":4,"memberCount":1}
    ]"""

    private fun core(flag: String?) = FakeCore().apply {
        answer("sidebar", """{"myTasks":{"id":"my-tasks","name":"My Tasks","isVirtual":true},"lists":[{"id":"l1","name":"Home"}]}""")
        answer("publicLists", catalogue)
        if (flag != null) answer("features", """{"showListImages":true,"publicLists":$flag}""")
        answer("copyList", """{"id":"mine","name":"Reading"}""")
        answer("featuredRows", """{"total":0,"rows":[]}""")
    }

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun `ADEV-891 with the flag on or never sent, the sidebar shows both public sections`() = runTest {
        for (flag in listOf(null, "true", "null")) {
            val vm = SidebarViewModel(core(flag), UnconfinedTestDispatcher())
            vm.load()
            assertEquals("flag $flag", listOf("p1"), vm.state.value.collaborativeLists.map { it.id })
            assertEquals("flag $flag", listOf("p2"), vm.state.value.suggestedLists.map { it.id })
        }
    }

    @Test
    fun `ADEV-891 with the flag off, the sidebar shows no public list and never asks for the catalogue`() = runTest {
        val core = core("false")
        val vm = SidebarViewModel(core, UnconfinedTestDispatcher())
        vm.load()
        assertTrue(vm.state.value.collaborativeLists.isEmpty())
        assertTrue(vm.state.value.suggestedLists.isEmpty())
        assertFalse(core.kinds().contains("publicLists"))
    }

    @Test
    fun `ADEV-891 with the flag off, the browser is empty and Copy is refused without calling the core`() = runTest {
        val core = core("false")
        val browser = PublicListsViewModel(core, UnconfinedTestDispatcher())
        browser.load()
        assertTrue(browser.state.value.lists.isEmpty())
        browser.copy("p2")
        assertTrue(browser.state.value.copyFailed)

        val list = TaskListViewModel(core, UnconfinedTestDispatcher(), locale = { "en-US" })
        list.open("p1", featured = PublicListSummary(id = "p1", name = "Reading"))
        assertFalse(list.copyList())
        assertTrue(list.state.value.copyListFailed)
        assertFalse(core.kinds().contains("copyList"))
    }

    @Test
    fun `ADEV-891 with the flag on, the browser still copies`() = runTest {
        val core = core("true")
        val browser = PublicListsViewModel(core, UnconfinedTestDispatcher())
        browser.load()
        assertEquals(2, browser.state.value.lists.size)
        browser.copy("p2")
        assertFalse(browser.state.value.copyFailed)
        assertTrue(core.kinds().contains("copyList"))
    }

    @Test
    fun `ADEV-891 a section is shown until hidden, and only hidden is stored, per device`() {
        val prefs = Preferences(context)
        assertFalse(prefs.isSidebarSectionHidden(SidebarSection.PUBLIC_SHARED_LISTS))
        prefs.setSidebarSectionHidden(SidebarSection.PUBLIC_SHARED_LISTS, true)
        assertTrue(Preferences(context).isSidebarSectionHidden(SidebarSection.PUBLIC_SHARED_LISTS))
        assertFalse(Preferences(context).isSidebarSectionHidden(SidebarSection.PUBLIC_LISTS))
        val raw = context.getSharedPreferences("astrid", 0)
        assertTrue(raw.getBoolean("astrid.sidebarSectionHidden.publicSharedLists", false))
        prefs.setSidebarSectionHidden(SidebarSection.PUBLIC_SHARED_LISTS, false)
        assertFalse(raw.contains("astrid.sidebarSectionHidden.publicSharedLists"))
    }

    @Test
    fun `ADEV-891 the view model collapses and expands a section, and a reload keeps it`() = runTest {
        val core = core(null)
        val prefs = Preferences(context)
        val vm = SidebarViewModel(core, UnconfinedTestDispatcher(), sections = prefs)
        vm.load()
        assertTrue(vm.state.value.hiddenSections.isEmpty())
        vm.toggleSection(SidebarSection.PUBLIC_LISTS)
        assertEquals(setOf(SidebarSection.PUBLIC_LISTS), vm.state.value.hiddenSections)
        core.emit("synced")
        vm.load()
        assertEquals(setOf(SidebarSection.PUBLIC_LISTS), vm.state.value.hiddenSections)
        // A new view model (the next launch) reads it back from this device.
        assertEquals(setOf(SidebarSection.PUBLIC_LISTS), SidebarViewModel(core, UnconfinedTestDispatcher(), sections = prefs).state.value.hiddenSections)
        vm.toggleSection(SidebarSection.PUBLIC_LISTS)
        assertTrue(vm.state.value.hiddenSections.isEmpty())
        assertFalse(prefs.isSidebarSectionHidden(SidebarSection.PUBLIC_LISTS))
    }

    @Test
    fun `ADEV-891 hiding a section keeps its heading and drops its rows, and the heading says so`() = runTest {
        val vm = SidebarViewModel(core(null), UnconfinedTestDispatcher(), sections = Preferences(context))
        vm.load()
        compose.setContent {
            val state = vm.state.collectAsState().value
            AstridTheme { SidebarDrawer(state, onSelect = {}, onSettings = {}, onToggleSection = vm::toggleSection) }
        }
        val toggle = compose.onNodeWithTag("sidebar:section-toggle:publicSharedLists")
        toggle.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))
        toggle.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Hide Public Shared Lists")))
        compose.onNodeWithText("Reading").assertIsDisplayed()

        toggle.performClick()
        compose.waitForIdle()
        assertNull(compose.onAllNodesWithTextCount("Reading"))
        compose.onNodeWithTag("sidebar:section-toggle:publicSharedLists")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Show Public Shared Lists")))
        // The other section is untouched.
        compose.onNodeWithText("Recipes").assertIsDisplayed()

        compose.onNodeWithTag("sidebar:section-toggle:publicSharedLists").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Reading").assertIsDisplayed()
    }

    /** Null when no node has the text: hidden rows are not composed at all. */
    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String): Int? =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size.takeIf { it > 0 }
}

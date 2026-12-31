package com.gracefultools.astrid.ui.lists

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.FailureKind
import com.gracefultools.astrid.ui.theme.AstridTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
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
 * ADEV-1586 and ADEV-1641: the people a list has through its project, on the Members tab
 * (astrid-web's PROJECT_MEMBERSHIP.md, *Screens*). Who is in which group, every role and what the
 * reader may do are the core's `roster`; these hold what the app draws, asks first and sends.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h2000dp", sdk = [35])
class ProjectPeopleTest {
    @get:Rule val compose = createComposeRule()

    private var gone = false

    private fun FakeCore.arg(kind: String, name: String) = (last(kind)?.get(name) as? JsonPrimitive)?.contentOrNull
    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size
    private fun waitFor(text: String) = compose.waitUntil(5_000) { count(text) > 0 }
    private fun tap(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    /** The menu of the [index]th person who has one. */
    private fun openMenu(index: Int) {
        compose.onAllNodesWithContentDescription("Member options")[index].performScrollTo().performClick()
        compose.waitForIdle()
    }

    private val olive = """{"userId":"u-olive","role":"admin","projectRole":"owner","initials":"O","user":{"id":"u-olive","name":"Olive","email":"olive@x.io"}}"""

    private fun cathy(adminOnList: Boolean = false) =
        """{"userId":"u-cathy","role":"${if (adminOnList) "admin" else "member"}","projectRole":"member","adminOnList":$adminOnList,"initials":"C",
            "projectRoleChoices":["member","admin"],"listRoleChoices":[{"role":"member","seat":null},{"role":"admin","seat":"admin"}],
            "canRemoveFromProject":true,"user":{"id":"u-cathy","name":"Cathy","email":"cathy@x.io"}}"""

    private val sam =
        """{"userId":"u-sam","role":"member","listRole":"member","listRoleChoices":[{"role":"member","seat":"member"},{"role":"admin","seat":"admin"}],
            "canRemove":true,"initials":"S","user":{"id":"u-sam","name":"Sam","email":"sam@x.io"}}"""

    private fun settings(
        fromProject: String = "$olive,${cathy()}", onlyOnList: String = sam, project: String? = "Apollo",
        leave: String? = null, manages: Boolean = true,
    ) = """{"listId":"l1","name":"Design","ownerId":"u-lee","projectId":"p1","privacy":"SHARED","currentUserId":"u-me",
            "canManageMembers":$manages,"canManageList":$manages,"canLeave":false,
            "members":[{"userId":"u-sam","role":"member","user":{"id":"u-sam","name":"Sam","email":"sam@x.io"}}],
            "roster":{"projectName":${project?.let { "\"$it\"" }},"fromProject":[$fromProject],"onlyOnList":[$onlyOnList],
            "canAddToList":$manages,"canAddToProject":$manages,"leave":${leave?.let { "\"$it\"" }}}}"""

    private fun open(answer: String = settings(), flag: String = "true", tab: String = "Members", script: FakeCore.() -> Unit = {}): FakeCore {
        val core = FakeCore().apply {
            answer("features", """{"projectMembers":$flag}""")
            answer("listMembers", answer)
            answer("projectMembers", """{"projectId":"p1","canManage":true,"invitations":[{"id":"i1","email":"new@x.io","role":"member"}]}""")
            script()
        }
        val vm = ListSettingsViewModel(core, "l1", Dispatchers.Unconfined)
        compose.setContent { AstridTheme { ListSettingsScreen(vm, onBack = {}, onGone = { gone = true }) } }
        compose.waitForIdle()
        compose.onAllNodesWithText(tab)[0].performClick()
        compose.waitForIdle()
        return core
    }

    // ── The two groups ────────────────────────────────────────────────────────────────────────

    @Test
    fun `ADEV-1586 people from the project and people only on this list are two groups, each person once`() {
        open(settings(fromProject = "$olive,${cathy(adminOnList = true)}"))
        val project = compose.onNodeWithText("FROM APOLLO").fetchSemanticsNode().positionInRoot.y
        val list = compose.onNodeWithText("ONLY ON THIS LIST").fetchSemanticsNode().positionInRoot.y
        val sam = compose.onNodeWithText("Sam").fetchSemanticsNode().positionInRoot.y
        assertTrue("the project's people first", project < list && list < sam)
        for (name in listOf("Olive", "Cathy", "Sam")) assertEquals(name, 1, count(name))
        assertEquals("Cathy's own seat is said beside her project role", 1, count("Admin on this list"))
        assertEquals("the pending project invitation", 1, count("new@x.io"))
    }

    @Test
    fun `ADEV-1586 until the server says the flag is on, the tab is the list's own members`() {
        open(flag = "null")
        assertEquals(1, count("Sam"))
        assertEquals(0, count("FROM APOLLO"))
        assertEquals(0, count("Olive"))
    }

    @Test
    fun `ADEV-1586 a guest is told nobody's address, and nothing false in its place`() {
        val hidden = """{"userId":"u-olive","role":"admin","projectRole":"owner","initials":"O","user":{"id":"u-olive","name":"Olive"}}"""
        val nameless = """{"userId":"u-nameless","role":"member","projectRole":"member","initials":"?","user":{"id":"u-nameless"}}"""
        open(settings(fromProject = "$hidden,$nameless", manages = false))
        assertEquals(1, count("Olive"))
        assertEquals("she has an address; this reader may not see it", 0, count("No email"))
        assertEquals("an id is not a name", 0, count("u-nameless"))
    }

    // ── Adding ────────────────────────────────────────────────────────────────────────────────

    private fun openAdd() {
        compose.onNodeWithText("Add Member").performScrollTo().performClick()
        waitFor("Only this list")
        compose.onNode(hasSetTextAction()).performTextInput("pat@x.io")
    }

    @Test
    fun `ADEV-1586 adding somebody is to only this list unless the whole project is chosen`() {
        val core = open()
        openAdd()
        tap("Add")
        assertEquals("pat@x.io", core.arg("inviteToList", "email"))
        assertFalse("inviteToProject" in core.kinds())
    }

    @Test
    fun `ADEV-1586 the whole project says what it opens, and invites to the project`() {
        val core = open()
        openAdd()
        tap("The whole project")
        waitFor("They'll see every list in Apollo, including lists added later.")
        tap("Add")
        assertEquals("p1", core.arg("inviteToProject", "projectId"))
        assertEquals("pat@x.io", core.arg("inviteToProject", "email"))
        assertEquals("member", core.arg("inviteToProject", "role"))
        assertFalse("inviteToList" in core.kinds())
    }

    // ── Roles ─────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `ADEV-1586 a project role is changed in the project`() {
        val core = open()
        openMenu(0)
        compose.onAllNodesWithText("Admin").let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        compose.waitForIdle()
        assertEquals("u-cathy", core.arg("setProjectMemberRole", "userId"))
        assertEquals("admin", core.arg("setProjectMemberRole", "role"))
    }

    @Test
    fun `ADEV-1586 a project member is made admin of one list by a seat on it`() {
        val core = open()
        openMenu(0)
        tap("Admin on this list")
        assertEquals("u-cathy", core.arg("setMemberRole", "userId"))
        assertEquals("admin", core.arg("setMemberRole", "role"))
        assertFalse("setProjectMemberRole" in core.kinds())
    }

    @Test
    fun `ADEV-1586 set back to member, that seat is taken away`() {
        val core = open(settings(fromProject = "$olive,${cathy(adminOnList = true)}"))
        openMenu(0)
        compose.onAllNodesWithText("Admin on this list").let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        compose.waitForIdle()
        assertEquals("u-cathy", core.arg("removeMember", "userId"))
        assertFalse("setMemberRole" in core.kinds())
    }

    // ── Losing access is said first ───────────────────────────────────────────────────────────

    private val departure = """{"loses":[{"id":"l2","name":"Launch"},{"id":"l3","name":"Budget"}],"stillOnLists":[{"id":"l1","name":"Design"},{"id":"l4","name":"Press"}],
        "alsoRemovable":[{"id":"l1","name":"Design"}],"notRemovable":[{"id":"l4","name":"Press"}]}"""

    @Test
    fun `ADEV-1586 removing from the project names the lists lost and kept, and removes only when agreed`() {
        val core = open { answer("previewProjectDeparture", departure) }
        openMenu(0)
        tap("Remove from Apollo")
        assertEquals("u-cathy", core.arg("previewProjectDeparture", "userId"))
        waitFor("They'll lose access to: Launch, Budget")
        assertEquals(1, count("They'll still be on: Design"))
        assertEquals(1, count("Still on: Press. Only an admin of a list can remove them there."))
        assertFalse("nothing before it is agreed", "removeProjectMember" in core.kinds())
        tap("Remove from those too")
        tap("Remove from Apollo")
        assertEquals("u-cathy", core.arg("removeProjectMember", "userId"))
        assertEquals("true", core.arg("removeProjectMember", "alsoFromLists"))
    }

    @Test
    fun `ADEV-1586 somebody here through the project leaves the project, told what they keep`() {
        val core = open(settings(leave = "project", manages = false)) { answer("previewProjectDeparture", departure) }
        compose.onNodeWithText("Leave project").performScrollTo().performClick()
        waitFor("You'll still be on: Design, Press")
        assertFalse("leaveProject" in core.kinds())
        compose.onAllNodesWithText("Leave project").let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        compose.waitForIdle()
        assertEquals("p1", core.arg("leaveProject", "projectId"))
        assertTrue("the list may be gone, so the screen closes", gone)
    }

    @Test
    fun `ADEV-1586 disabling the board says how many people lose its lists`() {
        val core = open(tab = "Admin") {
            answer("previewProjectDeletion", """{"gains":[],"loses":[{"userId":"a"},{"userId":"b"}],"namesShown":3}""")
        }
        compose.onNodeWithText("Disable Board").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("People who will lose access to its lists: 2", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertFalse("deleteProject" in core.kinds())
    }

    @Test
    fun `ADEV-1586 a refusal is said in the shared words, and offline is not taken for done`() {
        var failure = CoreFailure(FailureKind.REFUSED, "409", 409, code = "PROJECT_OWNER_FIXED")
        val core = open { answer("setProjectMemberRole") { throw failure } }
        fun promote() {
            openMenu(0)
            compose.onAllNodesWithText("Admin").let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
            compose.waitForIdle()
        }
        promote()
        waitFor("The project's owner can't be changed or removed, and can't leave")
        failure = CoreFailure(FailureKind.OFFLINE, "You are offline")
        promote()
        waitFor("You are offline")
        assertEquals(2, core.kinds().count { it == "setProjectMemberRole" })
    }

    // ── Changes made elsewhere (ADEV-1641) ────────────────────────────────────────────────────

    @Test
    fun `ADEV-1641 somebody who joins the project elsewhere shows on the open screen without a sync`() {
        val core = open()
        val pat = """{"userId":"u-pat","role":"member","projectRole":"member","initials":"P","user":{"id":"u-pat","name":"Pat"}}"""
        core.answer("listMembers", settings(fromProject = "$olive,${cathy()},$pat"))
        core.emit("synced", """{"change":"synced","taskIds":[],"listIds":["l1"]}""")
        waitFor("Pat")
        assertFalse("sync" in core.kinds())
    }

    @Test
    fun `ADEV-1641 a guest is given the project's name when the list's people are read again`() {
        val core = open(settings(project = null, manages = false))
        assertEquals("an older server does not name it", 1, count("PROJECT"))
        core.answer("listMembers", settings(manages = false))
        core.emit("list", """{"change":"list","id":"l1"}""")
        waitFor("FROM APOLLO")
    }

    @Test
    fun `ADEV-1641 the reader taken out of the project does not stay on a list they lost`() {
        val core = open()
        core.answer("listMembers") { throw CoreFailure(FailureKind.NOT_FOUND, "no such list") }
        core.emit("synced", """{"change":"synced","taskIds":[],"listIds":[]}""")
        compose.waitUntil(5_000) { gone }
    }
}

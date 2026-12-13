package com.gracefultools.astrid.ui.notifications

import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.FailureKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ADEV-794: the inbox, so a task that starts waiting on the reader reaches them. The server
 * writes an `assigned` notification when an agent hands a task back (web ADEV-792), and the core
 * keeps the inbox in its cache (`notifications`, `refreshNotifications`, `markNotificationsRead`,
 * `markAllNotificationsRead`), as astrid-windows' NotificationsViewModel reads it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModelTest {
    private val waitingOnYou = """
        {"notifications":[
          {"id":"n1","kind":"assigned","taskId":"t1","task":{"id":"t1","identifier":"ADEV-9","title":"Pick a colour","completed":false}},
          {"id":"n2","kind":"commented","taskId":"t2","readAt":"2026-12-10T09:00:00Z","task":{"id":"t2","title":"Ship it","completed":false}}
        ],"unreadCount":1}
    """.trimIndent()

    private fun vm(core: FakeCore) = NotificationsViewModel(core, UnconfinedTestDispatcher())

    @Test
    fun `ADEV-794 the inbox draws from the cache with its unread count`() = runTest {
        val core = FakeCore().apply { answer("notifications", waitingOnYou) }
        val vm = vm(core)
        vm.load()
        val state = vm.state.value
        assertEquals(listOf("n1", "n2"), state.items.map { it.id })
        assertEquals(1, state.unreadCount)
        assertEquals("1", state.badge)
        assertFalse(state.items[0].isRead)
        assertTrue(state.items[1].isRead)
        assertEquals("Pick a colour", state.items[0].task?.title)
    }

    @Test
    fun `ADEV-794 a badge is capped the way a badge is`() = runTest {
        val core = FakeCore().apply { answer("notifications", """{"notifications":[],"unreadCount":137}""") }
        val vm = vm(core)
        vm.load()
        assertEquals("99+", vm.state.value.badge)
        val empty = vm(FakeCore().apply { answer("notifications", """{"notifications":[],"unreadCount":0}""") })
        empty.load()
        assertNull(empty.state.value.badge)
        assertTrue(empty.state.value.isEmpty)
    }

    @Test
    fun `ADEV-794 refresh asks the server and draws its answer`() = runTest {
        val core = FakeCore().apply { answer("refreshNotifications", waitingOnYou) }
        val vm = vm(core)
        vm.refresh()
        assertEquals(listOf("refreshNotifications"), core.kinds())
        assertEquals(2, vm.state.value.items.size)
    }

    @Test
    fun `ADEV-794 a refresh the server refuses keeps what the cache had`() = runTest {
        val core = FakeCore().apply {
            answer("notifications", waitingOnYou)
            answer("refreshNotifications") { throw CoreFailure(FailureKind.OFFLINE, "offline") }
        }
        val vm = vm(core)
        vm.load()
        vm.refresh()
        assertEquals(2, vm.state.value.items.size)
    }

    @Test
    fun `ADEV-794 opening a notification marks it read and opens its task`() = runTest {
        val core = FakeCore().apply {
            answer("notifications", waitingOnYou)
            answer("markNotificationsRead", """{"notifications":[],"unreadCount":0}""")
        }
        val vm = vm(core)
        vm.load()
        var opened: String? = null
        vm.open(vm.state.value.items[0]) { opened = it }
        assertEquals("t1", opened)
        assertEquals(JsonArray(listOf(JsonPrimitive("n1"))), core.last("markNotificationsRead")!!["ids"])
        assertEquals(0, vm.state.value.unreadCount)
    }

    @Test
    fun `ADEV-794 opening one already read does not ask the server again`() = runTest {
        val core = FakeCore().apply { answer("notifications", waitingOnYou) }
        val vm = vm(core)
        vm.load()
        var opened: String? = null
        vm.open(vm.state.value.items[1]) { opened = it }
        assertEquals("t2", opened)
        assertNull(core.last("markNotificationsRead"))
    }

    @Test
    fun `ADEV-794 mark all read clears the badge, and is not sent when nothing is unread`() = runTest {
        val core = FakeCore().apply {
            answer("notifications", waitingOnYou)
            answer("markAllNotificationsRead", """{"notifications":[],"unreadCount":0}""")
        }
        val vm = vm(core)
        vm.load()
        vm.markAllRead()
        assertEquals(0, vm.state.value.unreadCount)
        vm.markAllRead()
        assertEquals(1, core.kinds().count { it == "markAllNotificationsRead" })
    }

    @Test
    fun `ADEV-794 the inbox re-reads when the core says it moved`() = runTest {
        val core = FakeCore().apply { answer("notifications", """{"notifications":[],"unreadCount":0}""") }
        val vm = vm(core)
        vm.load()
        core.answer("notifications", waitingOnYou)
        core.emit("notifications")
        assertEquals(1, vm.state.value.unreadCount)
    }
}

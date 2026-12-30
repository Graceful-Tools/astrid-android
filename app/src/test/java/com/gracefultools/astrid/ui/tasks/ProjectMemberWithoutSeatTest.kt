package com.gracefultools.astrid.ui.tasks

import com.gracefultools.astrid.LocalAstrid
import com.gracefultools.astrid.MemoryCredentials
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.CoreSession
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.model.TaskDetail
import com.gracefultools.astrid.signInLocally
import com.gracefultools.astrid.startLocalCore
import com.gracefultools.astrid.ui.common.SelectionActions
import com.gracefultools.astrid.ui.common.SelectionNotice
import com.gracefultools.astrid.ui.common.SelectionReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * ADEV-1513 (d1bf233e) and ADEV-1529 (a62516b1): somebody in a project works on its lists without a
 * seat of their own on them, as the server lets them: they edit several tasks at once and add one.
 *
 * Over the real core, because the answer is the pinned core's, from the projects its sync cached.
 */
class ProjectMemberWithoutSeatTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `ADEV-1513 a project member sets the priority of two tasks and it stays after a sync`() =
        onTheList(projectMember = "me", seats = "[]") { core, vm, server ->
            val detail = core.run(command("taskDetail", "taskId" to "a"))
            assertFalse("offered only a copy", CoreJson.decodeFromJsonElement(TaskDetail.serializer(), detail).isCopyOnly)

            vm.selection.apply(listOf("a", "b"), SelectionActions.priority(3))

            assertNull("nothing was skipped", vm.selection.notice.value)
            core.syncUntil("both changes reached the server") { server.priorities() == mapOf("a" to 3, "b" to 3) }
            core.run(command("sync"))
            vm.reload()
            withTimeout(10_000) { vm.state.first { open -> open.rows.map { it.priority } == listOf(3, 3) } }
        }

    @Test
    fun `ADEV-1529 a project member adds a task and it is still there after a sync`() =
        onTheList(projectMember = "me", seats = "[]") { core, vm, server ->
            assertTrue("quick add is offered", vm.state.value.canAdd)

            vm.create("Buy film")

            core.syncUntil("the new task reached the server") { server.tasks.size == 3 }
            assertEquals(JsonArray(listOf(JsonPrimitive("l1"))), server.tasks.getValue("new")["listIds"])
            core.run(command("sync"))
            vm.reload()
            withTimeout(10_000) { vm.state.first { open -> open.rows.any { it.id == "new" && !it.isPending } } }
            assertEquals(1, vm.state.value.rows.count { it.title == "Buy film" })
        }

    @Test
    fun `ADEV-1513 ADEV-1529 a read-only seat with no project role changes nothing and is not offered adding`() =
        onTheList(projectMember = "them", seats = """[{"userId":"me","role":"viewer"}]""") { core, vm, server ->
            assertFalse("quick add is not offered", vm.state.value.canAdd)

            vm.selection.apply(listOf("a", "b"), SelectionActions.priority(3))

            assertEquals(SelectionNotice(2, listOf(SelectionReason("cannotEdit", 2))), vm.selection.notice.value)
            core.run(command("sync"))
            assertEquals(emptyList<String>(), server.writes.toList())
        }

    /** Signed in as `me` and synced, with the project's list open: two tasks somebody else wrote. */
    private fun onTheList(projectMember: String, seats: String, check: suspend (CoreSession, TaskListViewModel, Server) -> Unit) = runBlocking {
        Server(projectMember, seats).use { server ->
            val core = startLocalCore(folder.root.resolve("astrid.db").path, MemoryCredentials(), server.origin)
            core.signInLocally()
            core.run(command("sync"))
            val vm = TaskListViewModel(core, Dispatchers.Default, locale = { "en-US" })
            vm.open("l1")
            withTimeout(10_000) { vm.state.first { it.rows.size == 2 } }
            check(core, vm, server)
            core.stop()
        }
    }

    private suspend fun CoreSession.syncUntil(what: String, done: () -> Boolean) {
        for (attempt in 1..100) {
            if (done()) return
            run(command("sync"))
            delay(100)
        }
        throw AssertionError("never: $what")
    }

    /** One project and its list, both somebody else's, and the tasks as the last write left them. */
    private class Server(private val projectMember: String, private val seats: String) : AutoCloseable {
        val tasks = ConcurrentHashMap(listOf("a", "b").associateWith { task(it, "Task $it", "owner") })
        val writes = ConcurrentLinkedQueue<String>()
        private val local = LocalAstrid(answer = ::answer)
        val origin get() = local.origin

        fun priorities() = tasks.mapValues { (_, task) -> (task["priority"] as JsonPrimitive).content.toInt() }

        override fun close() = local.close()

        private fun answer(route: String, body: String): Pair<String, String>? {
            if (!route.startsWith("GET ")) writes += route
            val id = route.substringAfter(" /api/v1/tasks/", "")
            return when {
                route == "GET /api/v1/lists" -> ok(
                    """{"lists":[{"id":"l1","name":"Web","ownerId":"owner","projectId":"p1","privacy":"PRIVATE","listMembers":$seats}]}""",
                )
                route == "GET /api/v1/projects" -> ok(
                    """{"projects":[{"id":"p1","name":"Launch","ownerId":"owner","members":[{"userId":"$projectMember","role":"member"}]}]}""",
                )
                route == "GET /api/v1/tasks" -> ok("""{"tasks":${JsonArray(tasks.values.toList())}}""")
                route == "POST /api/v1/tasks" -> ok(save("new", task("new", "", "me"), body))
                route == "GET /api/v1/tasks/$id" -> tasks[id]?.let { ok("""{"task":$it}""") }
                route == "PUT /api/v1/tasks/$id" -> tasks[id]?.let { ok(save(id, it, body)) }
                else -> null
            }
        }

        private fun ok(body: String) = "200 OK" to body

        private fun save(id: String, task: JsonObject, body: String): String {
            val sent = CoreJson.parseToJsonElement(body).jsonObject.filterKeys { it in task }
            val saved = JsonObject(task + sent + ("updatedAt" to JsonPrimitive("2030-01-01T00:00:00Z")))
            tasks[id] = saved
            return """{"task":$saved}"""
        }

        private fun task(id: String, title: String, creator: String): JsonObject = CoreJson.parseToJsonElement(
            """{"id":"$id","title":"$title","priority":0,"completed":false,"creatorId":"$creator","listIds":["l1"],
                "createdAt":"2026-12-01T00:00:00Z","updatedAt":"2026-12-01T00:00:00Z"}""",
        ).jsonObject
    }
}

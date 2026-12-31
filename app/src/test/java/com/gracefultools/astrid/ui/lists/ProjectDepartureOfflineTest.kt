package com.gracefultools.astrid.ui.lists

import com.gracefultools.astrid.LocalAstrid
import com.gracefultools.astrid.MemoryCredentials
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.FailureKind
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.signInLocally
import com.gracefultools.astrid.startLocalCore
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * ADEV-1586 (rows L1, L2 and L9 of astrid-web's PROJECT_MEMBERSHIP.md): somebody taken out of a
 * project while their device was offline loses its lists there too, and keeps the one they have a
 * seat of their own on. Over the real core, because the answer is the pinned core's.
 */
class ProjectDepartureOfflineTest {
    @get:Rule val folder = TemporaryFolder()

    @Volatile private var removed = false

    private suspend fun Core.roster(listId: String): JsonObject? = try {
        run(command("listMembers", "listId" to listId)).jsonObject["roster"] as? JsonObject
    } catch (failure: CoreFailure) {
        assertEquals(FailureKind.NOT_FOUND, failure.kind)
        null
    }

    @Test
    fun `ADEV-1586 a person removed from a project while offline loses its lists`() = runBlocking {
        val server = LocalAstrid(answer = ::answer)
        val port = server.origin.substringAfterLast(':').toInt()
        val core = startLocalCore(folder.root.resolve("astrid.db").path, MemoryCredentials(), server.origin)
        core.signInLocally()
        core.run(command("sync"))
        val before = core.roster("through")
        assertNotNull("the roster, while in the project", before)
        assertEquals(2, (before!!["fromProject"] as JsonArray).size)
        assertEquals(JsonPrimitive("project"), before["leave"])

        // Removed on another device while this one cannot be told.
        server.close()
        removed = true
        runCatching { core.run(command("sync")) }
        assertNotNull("offline, nothing is known to have changed", core.roster("through"))

        LocalAstrid(port, ::answer).use {
            core.run(command("sync"))
            assertNull("the project's list is gone", core.roster("through"))
            val own = core.roster("own")
            assertNotNull("a seat of their own stays", own)
            assertEquals(JsonArray(emptyList()), own!!["fromProject"])
            assertEquals(JsonPrimitive("list"), own["leave"] ?: JsonNull)
        }
        core.stop()
    }

    private fun answer(route: String, body: String): Pair<String, String>? {
        val own = list("own", """[{"userId":"me","role":"member"}]""")
        return when (route) {
            "GET /api/v1/lists" ->
                if (removed) """{"lists":[$own],"deletedIds":["through"]}""" else """{"lists":[${list("through", "[]")},$own]}"""
            "GET /api/v1/projects" ->
                if (removed) """{"projects":[]}"""
                else """{"projects":[{"id":"p1","name":"Apollo","ownerId":"sam","members":[{"userId":"sam","role":"owner"},{"userId":"me","role":"member"}]}]}"""
            "GET /api/v1/tasks" -> """{"tasks":[]}"""
            else -> null
        }?.let { "200 OK" to it }
    }

    private fun list(id: String, seats: String) =
        """{"id":"$id","name":"$id","ownerId":"sam","projectId":"p1","privacy":"SHARED","listMembers":$seats,"updatedAt":"2026-12-30T12:00:00Z"}"""
}

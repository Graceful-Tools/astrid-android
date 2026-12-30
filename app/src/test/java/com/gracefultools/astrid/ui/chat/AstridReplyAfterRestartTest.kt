package com.gracefultools.astrid.ui.chat

import com.gracefultools.astrid.LocalAstrid
import com.gracefultools.astrid.MemoryCredentials
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.CoreSession
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.signInLocally
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * ADEV-1298 (c6818bbe): a message to Astrid is answered, even one delivered by a later launch.
 *
 * Over the real core, because the promise spans both halves: this app has to say `askAstrid`, and
 * the core has to keep the question in its Outbox. Either alone passes its own tests while nobody
 * answers.
 */
class AstridReplyAfterRestartTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `ADEV-1298 Astrid is asked once about a message delivered after a restart`() = runBlocking {
        val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val origin = "http://127.0.0.1:$port"
        val cache = folder.root.resolve("astrid.db").path
        val credentials = MemoryCredentials()

        val core = CoreSession.start(cache, credentials, background = false, baseUrl = origin)
        val vm = Server(port).use {
            core.signInLocally()
            ChatViewModel(core, "virtual:my-tasks", Dispatchers.Default).also { vm ->
                withTimeout(10_000) { vm.state.first { it.chat.channelId == "c7" } }
            }
        }
        // The server is gone: written offline, and still waiting when the app closes.
        vm.send("what is due?")
        val written = withTimeout(10_000) { vm.state.first { it.chat.messages.isNotEmpty() } }
        assertTrue(written.chat.messages.single().isPending)
        core.stop()

        Server(port).use { server ->
            val restarted = CoreSession.start(cache, credentials, background = false, baseUrl = origin)
            restarted.runOrOffline("networkRestored")
            for (attempt in 1..100) {
                if (server.asked.isNotEmpty()) break
                restarted.runOrOffline("drain")
                delay(100)
            }
            // Another pass, which must not ask again.
            restarted.runOrOffline("drain")
            restarted.stop()

            assertEquals(1, server.posted.size)
            assertEquals("asked for Astrid's reply", 1, server.asked.size)
            val asked = CoreJson.parseToJsonElement(server.asked.single()).jsonObject
            assertEquals(JsonPrimitive("m1"), asked["message_id"])
            assertEquals(JsonPrimitive("what is due?"), asked["content"])
        }
    }

    private suspend fun CoreSession.runOrOffline(kind: String) {
        try { run(command(kind)) } catch (failure: CoreFailure) { if (!failure.isStillPending) throw failure }
    }

    /** The few routes this conversation needs. */
    private class Server(port: Int) : AutoCloseable {
        /** The body of each request for Astrid's reply. */
        val asked = ConcurrentLinkedQueue<String>()
        val posted = ConcurrentLinkedQueue<String>()
        private val local = LocalAstrid(port, ::answer)

        override fun close() = local.close()

        private fun answer(route: String, body: String): Pair<String, String>? = when (route) {
            "POST /api/v1/chat/channels" -> "200 OK" to """{"channel":{"id":"c7","virtualKey":"virtual-chat:me:my-tasks"}}"""
            "GET $CHANNEL/messages" -> "200 OK" to """{"messages":[],"hasMore":false}"""
            "POST $CHANNEL/messages" -> {
                posted += body
                "200 OK" to """{"message":{"id":"m1","channelId":"c7","content":"what is due?"}}"""
            }
            "POST $CHANNEL/astrid-response" -> {
                asked += body
                "202 Accepted" to """{"accepted":true}"""
            }
            else -> null
        }
    }

    private companion object {
        const val CHANNEL = "/api/v1/chat/channels/c7"
    }
}

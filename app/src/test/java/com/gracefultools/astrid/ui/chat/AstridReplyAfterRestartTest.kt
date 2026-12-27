package com.gracefultools.astrid.ui.chat

import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.CoreSession
import com.gracefultools.astrid.core.command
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
import uniffi.astrid_uniffi.CredentialStore
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread

/**
 * ADEV-1298 (c6818bbe): a message to Astrid is answered, even one delivered by a later launch.
 *
 * Over the real core, because the promise spans both halves: this app has to say `askAstrid`, and
 * the core has to keep the question in its Outbox. Either alone passes its own tests while nobody
 * answers.
 */
class AstridReplyAfterRestartTest {
    @get:Rule val folder = TemporaryFolder()

    private class Memory : CredentialStore {
        val map = ConcurrentHashMap<String, String>()
        override fun get(key: String) = map[key]
        override fun set(key: String, value: String): Boolean { map[key] = value; return true }
        override fun delete(key: String): Boolean { map.remove(key); return true }
    }

    @Test
    fun `ADEV-1298 Astrid is asked once about a message delivered after a restart`() = runBlocking {
        val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val origin = "http://127.0.0.1:$port"
        val cache = folder.root.resolve("astrid.db").path
        val credentials = Memory()

        val core = CoreSession.start(cache, credentials, background = false, baseUrl = origin)
        val vm = Server(port).use {
            signIn(core)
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

    /** Signed in through the browser hand-off, which is who My Tasks belongs to. */
    private suspend fun signIn(core: CoreSession) {
        val url = (core.run(command("beginSignIn")).jsonObject["authorizeUrl"] as JsonPrimitive).content
        val state = url.substringAfter("state=").substringBefore('&')
        core.run(command("completeSignIn", "callbackUrl" to "astrid://auth/callback?code=abc&state=$state"))
    }

    /**
     * The few routes this conversation needs, while it exists. Closed is offline. On a plain socket:
     * the JDK's own HTTP server is not on an Android compile classpath.
     */
    private class Server(port: Int) : AutoCloseable {
        /** The body of each request for Astrid's reply. */
        val asked = ConcurrentLinkedQueue<String>()
        val posted = ConcurrentLinkedQueue<String>()
        private val listener = ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"))

        init {
            thread(isDaemon = true) {
                while (true) {
                    val socket = runCatching { listener.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) { runCatching { socket.use(::serve) } }
                }
            }
        }

        override fun close() = listener.close()

        private fun serve(socket: Socket) {
            val input = socket.getInputStream().buffered()
            fun line(): String {
                val bytes = ByteArrayOutputStream()
                while (true) {
                    val next = input.read()
                    if (next < 0 || next == '\n'.code) break
                    bytes.write(next)
                }
                return bytes.toString("UTF-8").trimEnd('\r')
            }
            val (method, target) = line().split(' ')
            var length = 0
            while (true) {
                val header = line()
                if (header.isEmpty()) break
                if (header.startsWith("content-length:", ignoreCase = true)) length = header.substringAfter(':').trim().toInt()
            }
            val request = ByteArray(length)
            var read = 0
            while (read < length) read += input.read(request, read, length - read).also { check(it > 0) }
            val (status, answer) = answer("$method ${target.substringBefore('?')}", String(request))
            val body = answer.toByteArray()
            socket.getOutputStream().run {
                write("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                write(body)
                flush()
            }
        }

        private fun answer(route: String, body: String): Pair<String, String> = when (route) {
            "POST /api/v1/auth/desktop/exchange" -> "200 OK" to
                """{"sessionToken":"not-a-real-session","expiresAt":"2099-01-01T00:00:00Z",
                    "sessionCookieName":"next-auth.session-token",
                    "user":{"id":"me","name":"Jon","email":"jon@x.io"}}"""
            "GET /api/v1/users/me" -> "200 OK" to """{"user":{"id":"me","name":"Jon","email":"jon@x.io"}}"""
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
            else -> "404 Not Found" to """{"error":"no such route in this test"}"""
        }
    }

    private companion object {
        const val CHANNEL = "/api/v1/chat/channels/c7"
    }
}

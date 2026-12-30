package com.gracefultools.astrid.ui.chat

import com.gracefultools.astrid.Brand
import com.gracefultools.astrid.LocalAstrid
import com.gracefultools.astrid.MemoryCredentials
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.CoreSession
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.signInLocally
import com.gracefultools.astrid.startLocalCore
import com.gracefultools.astrid.ui.common.ReplyLine
import com.gracefultools.astrid.ui.common.ReplyStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * ADEV-1563 (7b06eb36): Astrid answers without a mention in a list of one, and straight after a
 * question of hers in any list.
 *
 * Over the real core, because who answers is its decision: each test checks that the server is asked
 * about the message and that the line says she is working on it, which must agree.
 */
class AstridReplyInListsTest {
    @get:Rule val folder = TemporaryFolder()

    private val working = ReplyLine(ReplyStage.WORKING, Brand.appName)

    @Test
    fun `ADEV-1563 a message in a list of one is answered`() =
        assertEquals(Outcome(listOf("what is due?"), working), said("what is due?", members = JUST_ME))

    @Test
    fun `ADEV-1563 a message straight after her question is answered in a shared list`() =
        assertEquals(Outcome(listOf("Yes"), working), said("Yes", members = WITH_ANN, history = HER_QUESTION))

    @Test
    fun `ADEV-1563 any other message in a shared list is not hers`() =
        assertEquals(Outcome(emptyList(), null), said("morning all", members = WITH_ANN))

    /** What the server was asked about, and the line over the message box. */
    private data class Outcome(val asked: List<String>, val line: ReplyLine?)

    /** Say [text] in a list with these [members], after this [history]. */
    private fun said(text: String, members: String, history: String = "[]"): Outcome = runBlocking {
        Server(history).use { server ->
            val core = startLocalCore(folder.root.resolve("astrid.db").path, MemoryCredentials(), server.origin)
            core.signInLocally()
            core.run(
                command(
                    "seedCache",
                    "users" to CoreJson.parseToJsonElement(AGENTS),
                    "lists" to CoreJson.parseToJsonElement("""[{"id":"l1","name":"Health","ownerId":"me","privacy":"PRIVATE","listMembers":$members}]"""),
                    "channels" to CoreJson.parseToJsonElement("""[{"id":"c1","listId":"l1"}]"""),
                    "messages" to CoreJson.parseToJsonElement(history),
                ),
            )
            val vm = ChatViewModel(core, "l1", Dispatchers.Default)
            withTimeout(10_000) { vm.state.first { it.chat.channelId == "c1" } }

            vm.send(text)
            val line = withTimeoutOrNull(3_000) { vm.state.first { it.reply != null } }?.reply

            for (attempt in 1..100) {
                if (server.posted.isNotEmpty()) break
                core.drain()
                delay(100)
            }
            assertEquals("the message was delivered", 1, server.posted.size)
            // The question follows its message out.
            repeat(3) { core.drain() }
            core.stop()
            Outcome(server.asked.toList(), line)
        }
    }

    private suspend fun CoreSession.drain() {
        try { run(command("drain")) } catch (failure: CoreFailure) { if (!failure.isStillPending) throw failure }
    }

    /** The routes of one list's conversation. */
    private class Server(private val history: String) : AutoCloseable {
        /** The question in each request for Astrid's reply. */
        val asked = ConcurrentLinkedQueue<String>()
        val posted = ConcurrentLinkedQueue<String>()
        private val local = LocalAstrid(answer = ::answer)
        val origin get() = local.origin

        override fun close() = local.close()

        private fun answer(route: String, body: String): Pair<String, String>? = when (route) {
            "GET $CHANNEL/messages" -> "200 OK" to """{"messages":$history,"hasMore":false}"""
            "POST $CHANNEL/messages" -> {
                posted += body
                val saved = mapOf("id" to "m1", "channelId" to "c1", "authorId" to "me", "createdAt" to "2030-01-01T00:00:00Z")
                val sent = CoreJson.parseToJsonElement(body).jsonObject
                "200 OK" to """{"message":${JsonObject(sent + saved.mapValues { JsonPrimitive(it.value) })}}"""
            }
            "POST $CHANNEL/astrid-response" -> {
                asked += (CoreJson.parseToJsonElement(body).jsonObject["content"] as JsonPrimitive).content
                "202 Accepted" to """{"accepted":true}"""
            }
            else -> null
        }
    }

    private companion object {
        const val CHANNEL = "/api/v1/chat/channels/c1"

        /** An agent is not a person, so a list with one in it is still a list of one. */
        const val AGENTS = """[{"id":"claude","isAIAgent":true},{"id":"astrid","isAIAgent":true,"aiAgentType":"astrid_agent"}]"""
        const val JUST_ME = """[{"userId":"claude"}]"""
        const val WITH_ANN = """[{"userId":"claude"},{"userId":"ann"}]"""
        const val HER_QUESTION = """[{"id":"a1","channelId":"c1","authorId":"astrid","content":"Want me to add **Plank**?",
            "createdAt":"2026-12-01T10:30:00Z"}]"""
    }
}

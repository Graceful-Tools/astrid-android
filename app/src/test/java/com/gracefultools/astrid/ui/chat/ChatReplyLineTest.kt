package com.gracefultools.astrid.ui.chat

import com.gracefultools.astrid.Brand
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.FailureKind
import com.gracefultools.astrid.ui.common.ReplyLine
import com.gracefultools.astrid.ui.common.ReplyStage
import com.gracefultools.astrid.ui.theme.ScreenTiming
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * ADEV-1287: the one line over the message box that says where an agent's answer is. Whether Astrid
 * answers a message comes back with the send (AstridReplyInListsTest has the real core decide it);
 * the computer's state is the core's `chatComputer`. Tests run in [chatTest], which closes every
 * chat they open: an open message is read again for ever, so a failed test would hang instead of
 * failing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatReplyLineTest {
    private val mine = """{"id":"m0","content":"hi","isMine":true}"""

    private fun FakeCore.computer(state: String?, agent: String? = "Claude") = answer(
        "chatComputer",
        """{"enabled":true,"computer":{"online":true,"lastSeenAt":null,"name":"PC"},"status":${
            state?.let { """{"state":"$it","agentName":${agent?.let { name -> "\"$name\"" }}}""" }
        }}""",
    )

    private fun core(state: String? = null) = FakeCore().apply {
        answer("chat", """{"channelId":"c1","messages":[$mine]}""")
        computer(state)
        sendAnsweredBy("server")
    }

    private fun FakeCore.sendAnsweredBy(responder: String) =
        answer("sendChatMessage", """{"id":"temp_1","astridReply":{"responder":"$responder","prompt":""}}""")

    private fun TestScope.open(core: FakeCore, listId: String = "virtual:my-tasks") =
        ChatViewModel(core, listId, UnconfinedTestDispatcher(testScheduler)).apply { opened() }.also { chats += it }

    private val chats = mutableListOf<ChatViewModel>()

    private fun chatTest(body: suspend TestScope.() -> Unit) = runTest {
        try { body() } finally { chats.forEach { it.closed() } }
    }

    private val ChatViewModel.reply get() = state.value.reply
    private fun FakeCore.reads() = kinds().count { it == "chatComputer" }

    @Test
    fun `ADEV-1287 a message Astrid will answer shows her working at once`() = chatTest {
        val vm = open(core())
        assertNull(vm.reply)
        vm.send("what is due?")
        assertEquals(ReplyLine(ReplyStage.WORKING, Brand.appName), vm.reply)
    }

    @Test
    fun `ADEV-1563 only a message the core says is hers shows her working`() = chatTest {
        val core = core()
        val vm = open(core, "l1")
        core.sendAnsweredBy("nobody")
        vm.send("hello all")
        assertNull(vm.reply)
        core.sendAnsweredBy("server")
        vm.send("Yes")
        assertEquals(ReplyStage.WORKING, vm.reply?.stage)
    }

    @Test
    fun `ADEV-1287 nobody is working on a message written offline, or refused`() = chatTest {
        val core = core()
        val vm = open(core)
        vm.send("what is due?", online = false)
        assertNull(vm.reply)
        core.answer("sendChatMessage") { throw CoreFailure(FailureKind.REFUSED, "nope") }
        vm.send("what is due?")
        assertNull(vm.reply)
    }

    @Test
    fun `ADEV-1287 opening a conversation shows the state the server saved`() = chatTest {
        for ((state, stage) in listOf("waiting" to ReplyStage.WAITING, "working" to ReplyStage.WORKING, "offline" to ReplyStage.OFFLINE)) {
            val core = core(state)
            val vm = open(core)
            assertEquals(ReplyLine(stage, "Claude"), vm.reply)
            assertEquals(JsonPrimitive("c1"), core.last("chatComputer")!!["channelId"])
            vm.closed()
        }
    }

    @Test
    fun `ADEV-1287 the computer's state takes over from working, and its end brings nothing back`() = chatTest {
        val core = core()
        val vm = open(core)
        vm.send("what is due?")
        core.computer("waiting")
        core.emit("chatComputer", """{"change":"chatComputer","channelId":"c2"}""")
        assertEquals("another conversation's change", ReplyStage.WORKING, vm.reply?.stage)
        core.emit("chatComputer", """{"change":"chatComputer","channelId":"c1"}""")
        assertEquals(ReplyStage.WAITING, vm.reply?.stage)
        core.computer(null)
        core.emit("chatComputer", """{"change":"chatComputer","channelId":"c1"}""")
        assertNull(vm.reply)
    }

    @Test
    fun `ADEV-1287 a waiting message is read again until it is answered, and a failed read keeps the line`() = chatTest {
        val core = core("working")
        val vm = open(core)
        core.computer("offline")
        advanceTimeBy(ScreenTiming.chatComputerReadMillis + 1)
        assertEquals(ReplyStage.OFFLINE, vm.reply?.stage)
        core.answer("chatComputer") { throw CoreFailure(FailureKind.OFFLINE, "offline") }
        advanceTimeBy(ScreenTiming.chatComputerReadMillis + 1)
        assertEquals(ReplyStage.OFFLINE, vm.reply?.stage)
        core.computer(null)
        advanceTimeBy(ScreenTiming.chatComputerReadMillis + 1)
        assertNull(vm.reply)
        val reads = core.reads()
        advanceTimeBy(ScreenTiming.chatComputerReadMillis * 3)
        assertEquals(reads, core.reads())
    }

    @Test
    fun `ADEV-1287 a conversation nobody is looking at is not read, and is read again on return`() = chatTest {
        val core = core("waiting")
        val vm = open(core)
        vm.closed()
        val reads = core.reads()
        advanceTimeBy(ScreenTiming.chatComputerReadMillis * 3)
        assertEquals(reads, core.reads())
        core.computer("offline")
        vm.opened()
        assertEquals(ReplyStage.OFFLINE, vm.reply?.stage)
    }

    @Test
    fun `ADEV-1287 working ends on the answer, or when it is not renewed`() = chatTest {
        val core = core()
        val vm = open(core)
        val typing = """{"change":"agentTyping","channelId":"c1","agentName":"Claude","active":true}"""
        core.emit("agentTyping", typing)
        core.answer("chat", """{"channelId":"c1","messages":[$mine,{"id":"m1","content":"mine again","isMine":true}]}""")
        core.emit("chat", """{"change":"chat","channelId":"c1"}""")
        assertEquals("the reader's own message is not the answer", ReplyLine(ReplyStage.WORKING, "Claude"), vm.reply)
        core.answer("chat", """{"channelId":"c1","messages":[$mine,{"id":"m2","content":"done","isMine":false}]}""")
        core.emit("chat", """{"change":"chat","channelId":"c1"}""")
        assertNull(vm.reply)

        core.emit("agentTyping", typing)
        advanceTimeBy(30_000)
        core.emit("agentTyping", typing) // renewed
        advanceTimeBy(30_000)
        assertEquals(ReplyStage.WORKING, vm.reply?.stage)
        advanceTimeBy(16_000)
        assertNull(vm.reply)
    }
}

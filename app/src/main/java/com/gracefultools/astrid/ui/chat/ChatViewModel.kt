package com.gracefultools.astrid.ui.chat

import com.gracefultools.astrid.Brand
import com.gracefultools.astrid.core.agentTyping
import com.gracefultools.astrid.core.concernsChat
import com.gracefultools.astrid.core.concernsChatComputer
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.model.Chat
import com.gracefultools.astrid.model.ChatComputerStatus
import com.gracefultools.astrid.model.OpenMessage
import com.gracefultools.astrid.ui.common.CoreViewModel
import com.gracefultools.astrid.ui.common.ReplyLine
import com.gracefultools.astrid.ui.common.ReplyStage
import com.gracefultools.astrid.ui.detail.TypingAgent
import com.gracefultools.astrid.ui.theme.ScreenTiming
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class ChatState(
    val chat: Chat = Chat(),
    val error: String? = null,
    /** An agent working in this channel, from the live stream (`agentTyping`, AATD-62) or a message just sent to Astrid. */
    val typingAgent: TypingAgent? = null,
    /** A message the person's own computer has yet to answer (`chatComputer`, ADEV-1287). */
    val computer: OpenMessage? = null,
) {
    /**
     * The one line over the message box. The computer's state is saved on the server, where typing
     * events only pass by, so it is the better answer and is the one drawn while there is one.
     */
    val reply: ReplyLine?
        get() {
            val stage = when (computer?.state) {
                "working" -> ReplyStage.WORKING
                "waiting" -> ReplyStage.WAITING
                "offline" -> ReplyStage.OFFLINE
                else -> return typingAgent?.let { ReplyLine(ReplyStage.WORKING, it.name) }
            }
            return ReplyLine(stage, computer?.agentName)
        }
}

/**
 * A list's chat (iOS's ChatView): the core holds the channel, the messages and their order, and
 * journals a send so one written offline goes later. A list with no channel yet gets one on the
 * first send (resolveChatChannel).
 */
class ChatViewModel(private val core: Core, private val listId: String, dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate) :
    CoreViewModel(dispatcher) {
    private val _state = MutableStateFlow(ChatState())
    val state: StateFlow<ChatState> = _state.asStateFlow()

    /** The conversation is on screen, so its line is kept current. */
    private var isOpen = false
    private var typingEnds: Job? = null
    private var computerReads: Job? = null

    init {
        load()
        work { runCatching { core.run(command("refreshChat", "listId" to listId)) }; load() }
        work {
            core.changes.collect { change ->
                val channel = _state.value.chat.channelId
                change.agentTyping?.let { typing ->
                    if (channel != null && typing.channelId == channel) {
                        if (typing.active) {
                            startWorking(typing.agentName)
                        } else {
                            // Perhaps because the person's computer took it, not because it was answered.
                            stopWorking()
                            readComputer()
                        }
                    }
                }
                if (channel != null && change.concernsChatComputer(channel)) readComputer()
                if (change.concernsChat()) load()
            }
        }
    }

    fun load() = work {
        runCatching { CoreJson.decodeFromJsonElement(Chat.serializer(), core.run(command("chat", "listId" to listId))) }
            .onSuccess { chat ->
                val before = _state.value.chat
                val known = before.messages.mapTo(mutableSetOf()) { it.id }
                _state.update { it.copy(chat = chat) }
                // Somebody else's new message is the answer the line was waiting for.
                val answered = before.channelId == chat.channelId && known.isNotEmpty() &&
                    chat.messages.any { !it.isMine && !it.isSystem && it.id !in known }
                if (answered) stopWorking()
                if (answered || before.channelId != chat.channelId) readComputer()
            }
    }

    /** [online] false: the message is only written down, so nobody is said to be working on it. */
    fun send(text: String, online: Boolean = true) = work {
        val content = text.trim()
        if (content.isEmpty()) return@work
        try {
            val channel = _state.value.chat.channelId ?: (
                (core.run(command("resolveChatChannel", "listId" to listId)) as? JsonObject)
                    ?.let { (it["channelId"] ?: it["id"]) as? JsonPrimitive }?.contentOrNull
                )
            if (channel == null) return@work
            // The core decides whether Astrid answers, and asks once the message is delivered, on a
            // later launch if need be (ADEV-1298). Empty: Android has no on-device model.
            val sent = core.run(command("sendChatMessage", "channelId" to channel, "content" to content, "askAstrid" to emptyMap<String, Any>()))
            // The send is written down, not waited for, so this still shows at once (ADEV-1287).
            if (online && isForAstrid(sent)) startWorking(Brand.appName)
        } catch (failure: CoreFailure) {
            if (!failure.isStillPending) _state.update { it.copy(error = failure.message) }
        }
        load()
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    // ── Where an agent's answer is (ADEV-1287) ────────────────────────────────────────────────

    /** The conversation came on screen: what the server saved is read, not only live events. */
    fun opened() {
        isOpen = true
        readComputer()
    }

    /** It left the screen: stop reading for nobody. */
    fun closed() {
        isOpen = false
        computerReads?.cancel()
    }

    /**
     * Whether the server is asked to answer [sent] as Astrid: the decision the core made while
     * sending it. Asking the `astridReply` rule again here could differ, because the core knows who
     * is in the list and what was said last (ADEV-1563).
     */
    private fun isForAstrid(sent: JsonElement): Boolean {
        val reply = (sent as? JsonObject)?.get("astridReply") as? JsonObject
        return (reply?.get("responder") as? JsonPrimitive)?.contentOrNull == "server"
    }

    private fun startWorking(name: String?) {
        typingEnds?.cancel()
        _state.update { it.copy(typingAgent = TypingAgent(name)) }
        typingEnds = work { delay(ScreenTiming.agentWorkingMillis); stopWorking() }
    }

    private fun stopWorking() {
        _state.update { it.copy(typingAgent = null) }
        typingEnds?.cancel()
    }

    /**
     * Read what the person's own computer is doing here, and keep reading while a message is with
     * it. Only the newest read counts: an older one would bring an answered message back. A read
     * that fails keeps what is drawn, and the next one tries again.
     */
    private fun readComputer() {
        computerReads?.cancel()
        val channel = _state.value.chat.channelId ?: return
        if (!isOpen) return
        computerReads = work {
            while (true) {
                val read = runCatching {
                    CoreJson.decodeFromJsonElement(ChatComputerStatus.serializer(), core.run(command("chatComputer", "channelId" to channel)))
                }
                ensureActive()
                read.onSuccess { answer ->
                    // Answered: the dots from sending it must not come back in its place.
                    if (_state.value.computer != null && answer.status == null) stopWorking()
                    _state.update { it.copy(computer = answer.status) }
                }
                if (_state.value.computer == null) break
                delay(ScreenTiming.chatComputerReadMillis)
            }
        }
    }
}

package com.gracefultools.astrid.ui.chat

import com.gracefultools.astrid.ui.theme.MaxSize
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gracefultools.astrid.R
import com.gracefultools.astrid.ui.markdown.MarkdownView
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.Radius
import com.gracefultools.astrid.ui.theme.Spacing
import com.gracefultools.astrid.ui.theme.TypeSize

@Composable
fun ChatScreen(vm: ChatViewModel, title: String, onBack: () -> Unit) {
    val colors = AstridTheme.colors
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(colors.bgPrimary)) {
        com.gracefultools.astrid.ui.common.FloatingTextHeader(title, onBack = onBack)
        ChatPanel(vm, Modifier.weight(1f))
    }
}

/** A list's messages, in place of its rows (iOS's ChatPanelView, chosen with the view rotator). */
@Composable
fun ChatPanel(vm: ChatViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = AstridTheme.colors
    val list = rememberLazyListState()
    // Under reduced motion (DS17) a new message jumps into view instead of scrolling there.
    val still = com.gracefultools.astrid.ui.theme.LocalReducedMotion.current
    LaunchedEffect(state.chat.messages.size) {
        val last = state.chat.messages.lastIndex
        if (last >= 0) { if (still) list.scrollToItem(last) else list.animateScrollToItem(last) }
    }
    val online by com.gracefultools.astrid.ui.common.rememberIsOnline()
    // Read the computer's state on every return to the conversation, and for nobody while it is away.
    LifecycleResumeEffect(vm) {
        vm.opened()
        onPauseOrDispose { vm.closed() }
    }
    Column(modifier.fillMaxSize()) {
        // iOS's ChatPanelView: the offline strip over the messages (AATD-62).
        if (!online) com.gracefultools.astrid.ui.common.OfflineStrip()
        if (state.chat.messages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.chat_empty), color = colors.textSecondary)
            }
        } else {
            LazyColumn(
                state = list, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(Spacing.s12), verticalArrangement = Arrangement.spacedBy(Spacing.s8),
            ) {
                items(state.chat.messages, key = { it.id }) { message ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.isMine) Arrangement.End else Arrangement.Start) {
                        Column(
                            Modifier.widthIn(max = MaxSize.bubble).clip(RoundedCornerShape(Radius.xLarge))
                                .background(if (message.isMine) colors.accent.copy(alpha = 0.16f) else colors.sheet)
                                .padding(horizontal = Spacing.s12, vertical = Spacing.s8),
                        ) {
                            if (!message.isMine) Text(message.authorName ?: message.initials, fontSize = TypeSize.footnote, fontWeight = FontWeight.SemiBold, color = colors.textSecondary)
                            if (message.blocks.isNotEmpty()) MarkdownView(message.blocks) else Text(message.content, color = colors.textPrimary, fontSize = TypeSize.callout)
                            if (message.isPending) Text(stringResource(R.string.tasks_waiting_to_send), fontSize = TypeSize.caption1, color = colors.textMuted)
                        }
                    }
                }
            }
        }
        // Where an agent's answer is: working (AATD-62), or waiting for the person's computer (ADEV-1287).
        state.reply?.let { com.gracefultools.astrid.ui.common.AgentReplyLine(it) }
        var text by rememberSaveable { mutableStateOf("") }
        Row(Modifier.fillMaxWidth().background(colors.headerBg).navigationBarsPadding().imePadding().padding(Spacing.s8), verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = text, onValueChange = { text = it }, placeholder = { Text(stringResource(R.string.chat_placeholder)) },
                shape = RoundedCornerShape(Radius.large), maxLines = 4,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = colors.inputBg, unfocusedContainerColor = colors.inputBg,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { vm.send(text, online); text = "" }, enabled = text.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.detail_send), tint = colors.accentInk)
            }
        }
    }
}

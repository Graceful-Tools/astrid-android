package com.gracefultools.astrid.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.gracefultools.astrid.R
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.Spacing
import com.gracefultools.astrid.ui.theme.TextStyles

/** Where an agent's answer is (ADEV-1287). The last two are about the person's own computer. */
enum class ReplyStage { WORKING, WAITING, OFFLINE }

/** The one line a conversation shows about it. Agents only: nothing here is ever said about a person. */
data class ReplyLine(val stage: ReplyStage, val agentName: String? = null)

/** The dots while an agent works; plain words while the message waits, as nobody is on it yet. */
@Composable
fun AgentReplyLine(line: ReplyLine, modifier: Modifier = Modifier) {
    when (line.stage) {
        ReplyStage.WORKING -> AgentTypingIndicator(line.agentName, modifier)
        ReplyStage.WAITING -> ComputerLine(stringResource(R.string.chat_computer_waiting), modifier)
        ReplyStage.OFFLINE -> ComputerLine(stringResource(R.string.chat_computer_offline), modifier)
    }
}

@Composable
private fun ComputerLine(words: String, modifier: Modifier) = Text(
    words, style = TextStyles.caption2, color = AstridTheme.colors.textMuted,
    modifier = modifier.padding(horizontal = Spacing.s12, vertical = Spacing.s8).semantics { liveRegion = LiveRegionMode.Polite },
)

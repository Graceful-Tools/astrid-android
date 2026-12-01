package com.gracefultools.astrid.ui.board

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import com.gracefultools.astrid.R
import com.gracefultools.astrid.model.CardAttention
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.IconSize
import com.gracefultools.astrid.ui.theme.Spacing
import com.gracefultools.astrid.ui.theme.TextStyles
import java.time.Duration
import java.time.Instant

/**
 * Why an Inbox card needs the person it is assigned to, under its title (ADEV-509, web's
 * `board-attention-line.tsx`, iOS's `BoardAttentionLine`). Which cards have one, and that they come
 * first, are the core's (`attention` on the row); a reason this build does not know draws nothing.
 */
@Composable
internal fun BoardAttentionLine(attention: CardAttention) {
    val age = attentionAge(attention.at)
    val reason = attentionReason(attention)?.let { stringResource(it, age) } ?: return
    val line = reason.removeSuffix(" · ")
    val spoken = "${stringResource(R.string.board_card_attention_label)}: $line"
    val ink = AstridTheme.colors.warningInk
    Row(
        Modifier.testTag("boardAttention").clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(Spacing.s4), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, tint = ink, modifier = Modifier.size(IconSize.xs))
        Text(line, style = TextStyles.caption, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("boardAttentionText"))
    }
}

private fun attentionReason(attention: CardAttention): Int? = when (attention.reason) {
    "agent_stalled" -> R.string.board_card_attention_agent_stalled
    "agent_wake_capped" -> R.string.board_card_attention_agent_wake_capped
    else -> null
}

/** How long ago, as web's `ageLabel` and the core's `age_label` word it: "3d", else "5h", else at least "1m". Empty with no readable time. */
internal fun attentionAge(at: String?, now: Instant = Instant.now()): String {
    val then = at?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return ""
    val age = Duration.between(then, now)
    return when {
        age.toDays() >= 1 -> "${age.toDays()}d"
        age.toHours() >= 1 -> "${age.toHours()}h"
        else -> "${maxOf(1, age.toMinutes())}m"
    }
}

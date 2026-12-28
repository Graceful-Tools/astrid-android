package com.gracefultools.astrid.ui.agents

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gracefultools.astrid.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The agent settings say what iOS says, in the person's language, naming the board's own Ready column. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, qualifiers = "de")
class AgentModeWordsTest {
    @Test
    fun `the polling sentence names the agent and the Ready column in German`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(
            "Deine eigene Claude-App übernimmt Aufgaben, die du als Bereit markierst.",
            context.getString(R.string.settings_agents_polling_description, "Claude", context.getString(R.string.board_status_ready)),
        )
    }
}

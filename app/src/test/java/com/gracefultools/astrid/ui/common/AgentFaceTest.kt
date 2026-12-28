package com.gracefultools.astrid.ui.common

import com.gracefultools.astrid.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** ADEV-1383: the server's agent icons are SVG, which the image loader cannot draw, so the app's own marks stand in. */
class AgentFaceTest {
    @Test
    fun `ADEV-1383 an agent icon address is drawn from the bundled marks`() {
        assertEquals(R.drawable.ai_claude, agentMark("/api/v1/agent-icon/claude"))
        assertEquals(R.drawable.ai_openai, agentMark("https://astrid.cc/api/v1/agent-icon/codex"))
        assertEquals(R.drawable.ai_openclaw, agentMark("/images/ai-agents/openclaw.svg"))
    }

    @Test
    fun `ADEV-1383 a photo is still a photo`() {
        assertNull(agentMark("https://blob.example.com/photos/claude.png"))
        assertNull(agentMark("/api/v1/agent-icon/unheard-of"))
        assertNull(agentMark(null))
    }
}

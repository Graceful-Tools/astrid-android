package com.gracefultools.astrid

import com.gracefultools.astrid.core.CoreRules
import com.gracefultools.astrid.core.command
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalAstridTest {
    /**
     * ADEV-1513: the native core keeps one callback table per process, and each copy of the binding
     * that loads writes its own over it. Robolectric loads a copy per sandbox, so whether a test over
     * the real core could read its credentials depended on which tests had run before it.
     */
    @Test
    fun `ADEV-1513 a real core reads its credentials after another copy of the binding loaded`() = runBlocking {
        CoreRules.ask(command("renderMarkdown", "text" to "this copy is loaded", "origin" to "https://nowhere.invalid"))
        Class.forName("uniffi.astrid_uniffi.UniffiLib", true, SecondCopy(javaClass.classLoader!!))

        LocalAstrid { _, _ -> null }.use { server ->
            val credentials = MemoryCredentials()
            val core = startLocalCore(":memory:", credentials, server.origin)
            core.signInLocally()
            val me = core.run(command("currentUser")).jsonObject
            core.stop()
            assertEquals(JsonPrimitive("me"), me["id"] ?: me["user"]?.jsonObject?.get("id"))
        }
    }

    /** Loads the binding again instead of asking its parent for it, as a Robolectric sandbox does. */
    private class SecondCopy(parent: ClassLoader) : ClassLoader(parent) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (!name.startsWith("uniffi.")) return super.loadClass(name, resolve)
            findLoadedClass(name)?.let { return it }
            val bytes = parent.getResourceAsStream(name.replace('.', '/') + ".class")!!.use { it.readBytes() }
            return defineClass(name, bytes, 0, bytes.size)
        }
    }
}

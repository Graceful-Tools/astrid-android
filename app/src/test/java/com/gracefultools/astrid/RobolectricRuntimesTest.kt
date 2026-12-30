package com.gracefultools.astrid

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.plugins.DefaultSdkProvider
import org.robolectric.plugins.LegacyDependencyResolver

/**
 * ADEV-1542: Robolectric's Android runtimes come from Gradle (locked, checksummed, cached), never
 * from a download while the tests run, which turned CI red with no code at fault. A test that asks
 * for an SDK nobody declared fails here, by name, instead of as `<TestClass> > classMethod FAILED`.
 */
class RobolectricRuntimesTest {
    private val runtimes: String? = System.getProperty("robolectric.dependency.dir")

    /** Every SDK a test asks for, plus the one Robolectric uses for the rest: the app's targetSdk. */
    private fun sdksInUse(): Set<Int> {
        val target = Regex("""targetSdk\s*=\s*(\d+)""").find(File("build.gradle.kts").readText())!!.groupValues[1].toInt()
        val asked = File("src/test").walkTopDown().filter { it.extension == "kt" }
            .flatMap { Regex("""\bsdk\s*=\s*\[([\d,\s]+)]""").findAll(it.readText()) }
            .flatMap { it.groupValues[1].split(',') }
            .mapNotNull { it.trim().toIntOrNull() }
        return asked.toSet() + target
    }

    @Test
    fun `ADEV-1542 Robolectric never downloads a runtime`() {
        assertEquals("true", System.getProperty("robolectric.offline"))
        assertTrue("robolectric.dependency.dir is not a folder: $runtimes", runtimes != null && File(runtimes).isDirectory)
    }

    @Test
    fun `ADEV-1542 every SDK the tests use has its runtime declared`() {
        // Robolectric's own table, so an upgrade that moves a runtime's version fails here too.
        val table = DefaultSdkProvider(LegacyDependencyResolver(System.getProperties())).sdks.associateBy { it.apiLevel }
        val sdks = sdksInUse()
        assertTrue("found no test that names an SDK: has the way they do it changed?", sdks.size > 1)
        val missing = sdks.sorted().mapNotNull { sdk ->
            val entry = table[sdk] ?: return@mapNotNull "SDK $sdk: this Robolectric does not know it"
            runCatching { entry.jarPath.toFile().canonicalFile.parentFile }.fold(
                { found -> if (found == runtimes?.let { File(it).canonicalFile }) null else "SDK $sdk: its runtime came from $found" },
                { "SDK $sdk: ${it.message}" },
            )
        }
        assertTrue(
            "Declare these in gradle/libs.versions.toml and robolectricRuntimes in app/build.gradle.kts, " +
                "then run scripts/write-dependency-locks.sh (docs/DEPENDENCIES.md): $missing",
            missing.isEmpty(),
        )
    }
}

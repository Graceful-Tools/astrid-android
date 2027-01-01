package com.gracefultools.astrid

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AATD-19: the Play listing draft lives in `src/main/play/` (Gradle Play Publisher's layout) and
 * stays inside Play Console's limits, so the first upload pastes it as it is. Every permission the
 * manifest asks for is explained in `permissions.md`, which the Play declarations are copied from.
 */
class PlayListingTest {
    private val play = File("src/main/play")
    private fun text(path: String) = File(play, path).readText().trimEnd()

    @Test
    fun `AATD-19 the English listing fits Play's limits`() {
        val limits = mapOf(
            "listings/en-US/title.txt" to 30,
            "listings/en-US/short-description.txt" to 80,
            "listings/en-US/full-description.txt" to 4000,
            "release-notes/en-US/default.txt" to 500,
        )
        for ((path, limit) in limits) {
            val body = text(path)
            assertTrue("$path is empty", body.isNotBlank())
            assertTrue("$path is ${body.length} characters; Play allows $limit", body.length <= limit)
        }
        assertEquals("Astrid", text("listings/en-US/title.txt").substringBefore(':').trim())
    }

    @Test
    fun `AATD-19 every language the app speaks has a listing that fits Play's limits`() {
        // Play's own locale for each `res/values-<language>` the app ships.
        val locales = mapOf(
            "de" to "de-DE", "es" to "es-ES", "fr" to "fr-FR", "it" to "it-IT", "ja" to "ja-JP", "ko" to "ko-KR",
            "nl" to "nl-NL", "pt" to "pt-BR", "ru" to "ru-RU", "b+zh+Hans" to "zh-CN", "b+zh+Hant" to "zh-TW",
        )
        val shipped = File("src/main/res").list()!!
            .filter { it.startsWith("values-") && File("src/main/res/$it/strings.xml").exists() }
            .map { it.removePrefix("values-") }.toSet()
        assertEquals(shipped, locales.keys)
        for (locale in locales.values) {
            val limits = mapOf(
                "listings/$locale/title.txt" to 30,
                "listings/$locale/short-description.txt" to 80,
                "listings/$locale/full-description.txt" to 4000,
                "release-notes/$locale/default.txt" to 500,
            )
            for ((path, limit) in limits) {
                val body = text(path)
                assertTrue("$path is empty", body.isNotBlank())
                assertTrue("$path is ${body.length} characters; Play allows $limit", body.length <= limit)
            }
        }
    }

    @Test
    fun `AATD-19 no listing claims there is no tracking, and each links the privacy policy`() {
        // The privacy policy says usage data is collected, so the listing may not say otherwise.
        val listings = File(play, "listings").listFiles()!!.map { File(it, "full-description.txt") }
        for (file in listings) {
            assertTrue("$file", "https://astrid.cc/privacy" in file.readText())
            assertTrue("$file", "no tracking" !in file.readText())
        }
        // Each translation keeps every point of the English one.
        val points = listings.associate { it.parentFile!!.name to it.readLines().count { line -> line.startsWith("•") } }
        assertEquals(setOf(points.getValue("en-US")), points.values.toSet())
    }

    @Test
    fun `AATD-19 every permission the manifest asks for is declared`() {
        val asked = Regex("""uses-permission\s+android:name="([^"]+)"""")
            .findAll(File("src/main/AndroidManifest.xml").readText())
            .map { it.groupValues[1].substringAfterLast('.') }
            .toList()
        assertTrue(asked.isNotEmpty())
        val declared = text("permissions.md")
        for (permission in asked) {
            assertTrue("$permission is not explained in src/main/play/permissions.md", "`$permission`" in declared)
        }
    }
}

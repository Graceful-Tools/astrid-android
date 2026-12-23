package com.gracefultools.astrid.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** A reversible stand-in for the keystore, so the store's own logic is what is tested (AATD-5). */
private class XorSealer(private val key: Byte = 0x5A) : Sealer {
    override fun seal(plain: ByteArray) = byteArrayOf(1) + plain.map { (it.toInt() xor key.toInt()).toByte() }
    override fun open(sealed: ByteArray) =
        if (sealed.firstOrNull() != 1.toByte()) null else sealed.drop(1).map { (it.toInt() xor key.toInt()).toByte() }.toByteArray()
}

/**
 * ADEV-644: a Windows JVM cannot rename over an existing file, and `AtomicFile` only logs that
 * failure, so every write after the first was silently lost there. On that host alone the tests
 * replace the file with `Files.move`. Everywhere else, Linux CI included, they run the real
 * [AtomicSealedFile], the one a device uses.
 */
private class MovedSealedFile(private val file: File) : SealedFile {
    override fun exists() = file.exists()
    override fun read() = file.readBytes()
    override fun write(bytes: ByteArray): Boolean = runCatching {
        file.parentFile?.mkdirs()
        val side = File(file.path + ".new").apply { writeBytes(bytes) }
        Files.move(side.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }.isSuccess
}

private val renameCannotReplace = System.getProperty("os.name").orEmpty().startsWith("Windows")

// A plain Application: the real one starts the native core, which a JVM test has no business doing.
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class KeystoreCredentialStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private fun store(sealer: Sealer = XorSealer()): KeystoreCredentialStore {
        val file = folder.root.resolve("creds.bin")
        return KeystoreCredentialStore(if (renameCannotReplace) MovedSealedFile(file) else AtomicSealedFile(file), sealer)
    }

    @Test
    fun `AATD-5 a written credential reads back after a restart`() {
        assertTrue(store().set("astrid.session-cookie", "next-auth.session-token=abc"))
        assertEquals("next-auth.session-token=abc", store().get("astrid.session-cookie"))
    }

    @Test
    fun `AATD-5 writing one key keeps the others`() {
        val store = store()
        store.set("astrid.session-cookie", "c")
        store.set("astrid.current-user-id", "u1")
        assertEquals("c", store.get("astrid.session-cookie"))
        assertEquals("u1", store.get("astrid.current-user-id"))
    }

    @Test
    fun `AATD-5 deleting removes only that key, and deleting nothing succeeds`() {
        val store = store()
        store.set("a", "1"); store.set("b", "2")
        assertTrue(store.delete("a"))
        assertNull(store.get("a"))
        assertEquals("2", store.get("b"))
        assertTrue(store.delete("never-there"))
    }

    @Test
    fun `AATD-5 the file on disk is sealed, not the plain cookie`() {
        store().set("astrid.session-cookie", "next-auth.session-token=secret")
        val bytes = folder.root.resolve("creds.bin").readBytes().decodeToString()
        assertFalse(bytes.contains("secret"))
    }

    @Test
    fun `AATD-5 a file another key sealed reads as signed out, not a crash`() {
        store().set("astrid.session-cookie", "c")
        val foreign = object : Sealer {
            override fun seal(plain: ByteArray) = plain
            override fun open(sealed: ByteArray): ByteArray? = null
        }
        assertNull(store(foreign).get("astrid.session-cookie"))
    }
}

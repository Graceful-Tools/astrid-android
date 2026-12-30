package com.gracefultools.astrid

import com.gracefultools.astrid.core.CoreSession
import com.gracefultools.astrid.core.command
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import uniffi.astrid_uniffi.CredentialStore
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * The server a test over the real core talks to, while it exists: closed is offline. Sign-in is
 * answered here for the person `me`; every other route is [answer]'s, null being a 404. On a plain
 * socket: the JDK's own HTTP server is not on an Android compile classpath.
 */
class LocalAstrid(port: Int = 0, private val answer: (route: String, body: String) -> Pair<String, String>?) : AutoCloseable {
    private val listener = ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"))
    val origin = "http://127.0.0.1:${listener.localPort}"

    init {
        thread(isDaemon = true) {
            while (true) {
                val socket = runCatching { listener.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { socket.use(::serve) } }
            }
        }
    }

    override fun close() = listener.close()

    private fun serve(socket: Socket) {
        val input = socket.getInputStream().buffered()
        fun line(): String {
            val bytes = ByteArrayOutputStream()
            while (true) {
                val next = input.read()
                if (next < 0 || next == '\n'.code) break
                bytes.write(next)
            }
            return bytes.toString("UTF-8").trimEnd('\r')
        }
        val (method, target) = line().split(' ')
        var length = 0
        while (true) {
            val header = line()
            if (header.isEmpty()) break
            if (header.startsWith("content-length:", ignoreCase = true)) length = header.substringAfter(':').trim().toInt()
        }
        val request = ByteArray(length)
        var read = 0
        while (read < length) read += input.read(request, read, length - read).also { check(it > 0) }
        val route = "$method ${target.substringBefore('?')}"
        val (status, answer) = signIn(route) ?: answer(route, String(request))
            ?: ("404 Not Found" to """{"error":"no such route in this test"}""")
        val body = answer.toByteArray()
        socket.getOutputStream().run {
            write("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
            write(body)
            flush()
        }
    }

    private fun signIn(route: String): Pair<String, String>? = when (route) {
        "POST /api/v1/auth/desktop/exchange" -> "200 OK" to
            """{"sessionToken":"not-a-real-session","expiresAt":"2099-01-01T00:00:00Z",
                "sessionCookieName":"next-auth.session-token",
                "user":{"id":"me","name":"Jon","email":"jon@x.io"}}"""
        "GET /api/v1/users/me" -> "200 OK" to """{"user":{"id":"me","name":"Jon","email":"jon@x.io"}}"""
        else -> null
    }
}

/** The keystore of a test over the real core. */
class MemoryCredentials : CredentialStore {
    private val map = ConcurrentHashMap<String, String>()
    override fun get(key: String) = map[key]
    override fun set(key: String, value: String): Boolean { map[key] = value; return true }
    override fun delete(key: String): Boolean { map.remove(key); return true }
}

/** Signed in as `me` through the browser hand-off, which is who My Tasks belongs to. */
suspend fun CoreSession.signInLocally() {
    val url = (run(command("beginSignIn")).jsonObject["authorizeUrl"] as JsonPrimitive).content
    val state = url.substringAfter("state=").substringBefore('&')
    run(command("completeSignIn", "callbackUrl" to "astrid://auth/callback?code=abc&state=$state"))
}

/** A real core over [cachePath] that talks to [origin], with no background loops. */
fun startLocalCore(cachePath: String, credentials: CredentialStore, origin: String): CoreSession {
    claimCallbacks()
    return CoreSession.start(cachePath, credentials, background = false, baseUrl = origin)
}

/**
 * Points the native core's callbacks back at this test's copy of the binding. They are one table per
 * process, written by whichever copy loaded last, and each Robolectric sandbox loads one of its own
 * (LocalAstridTest). An app loads the binding once. By reflection: the generated names are internal.
 */
private fun claimCallbacks() {
    val library = Class.forName("uniffi.astrid_uniffi.UniffiLib")
    val instance = library.getField("INSTANCE").get(null)
    for (callback in listOf("CredentialStore", "ChangeListener")) {
        val table = Class.forName("uniffi.astrid_uniffi.uniffiCallbackInterface$callback")
        table.methods.single { it.name.startsWith("register") && it.parameterTypes.contentEquals(arrayOf(library)) }
            .invoke(table.getField("INSTANCE").get(null), instance)
    }
}

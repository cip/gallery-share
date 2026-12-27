package at.cip.galleryshare.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Uses real sockets, because a kept connection that the server closed cannot be modelled by an interceptor. */
class StaleConnectionTest {
    private val requests = AtomicInteger()

    /** Promises to keep the connection, but closes it after one answer. */
    private fun serve(socket: Socket) = socket.use {
        val input = it.getInputStream().bufferedReader()
        while (input.readLine().orEmpty().isNotEmpty()) Unit
        requests.incrementAndGet()
        val body = """{"ocs":{"data":{"id":"user"}}}"""
        it.getOutputStream().write(("HTTP/1.1 200 OK\r\nConnection: keep-alive\r\nContent-Length: ${body.length}\r\n\r\n$body").toByteArray())
        it.getOutputStream().flush()
        Thread.sleep(50)
    }

    @Test fun connectionClosedByTheServerDoesNotFailTheNextAttempt() {
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            thread(isDaemon = true) { runCatching { while (true) serve(server.accept()) } }
            val local = "http://127.0.0.1:${server.localPort}/".toHttpUrl()
            val http = ShareClient.defaultClient.newBuilder()
                .addInterceptor { it.proceed(it.request().newBuilder().url(local).build()) }.build()
            val settings = NextcloudSettings("https://example.org", "user", "secret", "/Photos", "/Shares")
            repeat(3) {
                ShareClient(settings, http).signIn()
                Thread.sleep(200)
            }
            assertEquals(3, requests.get())
        }
    }
}

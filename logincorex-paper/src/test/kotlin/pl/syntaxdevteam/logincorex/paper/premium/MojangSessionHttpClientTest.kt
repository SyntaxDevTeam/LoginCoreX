package pl.syntaxdevteam.logincorex.paper.premium

import com.mojang.authlib.exceptions.AuthenticationUnavailableException
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpHeaders
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Optional
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MojangSessionHttpClientTest {
    private val officialId = "248e508c28de4a8fa2842c73cf917d15"
    private val budget = TimeUnit.SECONDS.toNanos(12)

    @Test
    fun `checks the official session with the supplied digest and preserves signed properties`() {
        val address = InetAddress.getByAddress(byteArrayOf(192.toByte(), 0, 2, 1))
        MojangSessionHttpClient(send = { request ->
            assertEquals("sessionserver.mojang.com", request.uri().host)
            assertEquals("/session/minecraft/hasJoined", request.uri().path)
            assertEquals("username=SomePlayer&serverId=-123abc&ip=192.0.2.1", request.uri().query)
            assertEquals(Duration.ofSeconds(3), request.timeout().orElseThrow())
            CompletableFuture.completedFuture(reply(request, 200,
                """{"id":"$officialId","properties":[{"name":"textures","value":"value","signature":"signature"}]}"""))
        }).use { client ->
            val profile = checkNotNull(client.verify("SomePlayer", "-123abc", address, budget))
            assertEquals(UUID.fromString("248e508c-28de-4a8f-a284-2c73cf917d15"), profile.id())
            assertEquals("SomePlayer", profile.name())
            assertEquals("signature", profile.properties().get("textures").single().signature())
        }
    }

    @Test
    fun `only an affirmative response with a profile ID can produce a profile`() {
        val cases = listOf(204 to "", 200 to "{}", 200 to """{"id":"$officialId","name":"OtherPlayer"}""",
            302 to "", 403 to "", 503 to "")
        for ((status, body) in cases) MojangSessionHttpClient(send = { request ->
            assertEquals("username=SomePlayer&serverId=-123abc", request.uri().query)
            CompletableFuture.completedFuture(reply(request, status, body))
        }).use { client ->
            when (status) {
                204 -> assertNull(client.verify("SomePlayer", "-123abc", null, budget))
                503 -> assertFailsWith<AuthenticationUnavailableException> {
                    client.verify("SomePlayer", "-123abc", null, budget)
                }
                else -> assertFailsWith<IllegalStateException> {
                    client.verify("SomePlayer", "-123abc", null, budget)
                }
            }
        }
    }

    @Test
    fun `stalled response is cancelled at the remaining deadline`() {
        val unfinished = CompletableFuture<HttpResponse<String>>()
        MojangSessionHttpClient(send = { request ->
            assertEquals(Duration.ofMillis(10), request.timeout().orElseThrow())
            unfinished
        }).use { client ->
            assertFailsWith<AuthenticationUnavailableException> {
                client.verify("SomePlayer", "-123abc", null, TimeUnit.MILLISECONDS.toNanos(10))
            }
            assertTrue(unfinished.isCancelled)
        }
    }

    @Test
    fun `rate limit pauses requests across connections`() {
        var calls = 0
        MojangSessionHttpClient(send = { request ->
            calls++
            CompletableFuture.completedFuture(reply(request, 429, "", mapOf("Retry-After" to listOf("60"))))
        }).use { client ->
            repeat(2) {
                assertFailsWith<IllegalStateException> { client.verify("SomePlayer", "-123abc", null, budget) }
            }
            assertEquals(1, calls)
        }
    }

    private fun reply(request: HttpRequest, status: Int, body: String, headers: Map<String, List<String>> = emptyMap()) =
        object : HttpResponse<String> {
            override fun statusCode(): Int = status
            override fun request(): HttpRequest = request
            override fun previousResponse(): Optional<HttpResponse<String>> = Optional.empty()
            override fun headers(): HttpHeaders = HttpHeaders.of(headers) { _, _ -> true }
            override fun body(): String = body
            override fun sslSession(): Optional<SSLSession> = Optional.empty()
            override fun uri(): URI = request.uri()
            override fun version() = HttpClient.Version.HTTP_2
        }
}

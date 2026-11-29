package pl.syntaxdevteam.logincorex.paper.premium

import com.mojang.authlib.GameProfile
import com.mojang.authlib.exceptions.AuthenticationUnavailableException
import com.mojang.authlib.minecraft.client.ObjectMapper
import com.mojang.authlib.properties.PropertyMap
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit.NANOSECONDS
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference

/** Uses Mojang's official session check without waiting for Authlib's discovery supplier. */
internal class MojangSessionHttpClient(
    private val client: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NEVER)
        .connectTimeout(MAX_ATTEMPT)
        .build(),
    private val send: (HttpRequest) -> CompletableFuture<HttpResponse<String>> = { request ->
        client.sendAsync(request, HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofString(UTF_8), 65_536))
    },
) : AutoCloseable {
    private val mapper = ObjectMapper.create()
    private val retryAfter = AtomicReference(Instant.MIN)

    fun verify(username: String, digest: String, address: InetAddress?, remainingNanos: Long): GameProfile? {
        if (remainingNanos <= 0) throw TimeoutException()
        check(!Instant.now().isBefore(retryAfter.get())) { "Mojang session request rate limited" }
        val timeout = minOf(Duration.ofNanos(remainingNanos), MAX_ATTEMPT)
        val request = request(username, digest, address, timeout)
        val future = send(request)
        val response = try {
            future.get(timeout.toNanos(), NANOSECONDS)
        } catch (failure: InterruptedException) {
            future.cancel(true)
            throw failure
        } catch (_: TimeoutException) {
            future.cancel(true)
            throw AuthenticationUnavailableException("Mojang session request timed out")
        } catch (failure: ExecutionException) {
            if (failure.cause is IOException) {
                throw AuthenticationUnavailableException("Mojang session transport failed")
            }
            throw IllegalStateException("Mojang session request failed")
        }
        return when (val status = response.statusCode()) {
            200 -> decodeProfile(username, response.body())
            204 -> null
            429 -> {
                val now = Instant.now()
                val wait = retryDelay(response.headers().firstValue("Retry-After").orElse(null), now)
                retryAfter.accumulateAndGet(now.plus(wait), ::maxOf)
                error("Mojang session request rate limited")
            }
            503 -> {
                val retry = response.headers().firstValue("Retry-After")
                if (retry.isPresent) {
                    val now = Instant.now()
                    retryAfter.accumulateAndGet(now.plus(retryDelay(retry.get(), now)), ::maxOf)
                    error("Mojang session service asked clients to retry later")
                }
                throw AuthenticationUnavailableException("Mojang session HTTP 503")
            }
            in 500..599 -> throw AuthenticationUnavailableException("Mojang session HTTP $status")
            else -> error("Unexpected Mojang session HTTP status $status")
        }
    }

    private fun decodeProfile(username: String, body: String): GameProfile {
        val profile = try {
            mapper.readValue(body, JoinedProfile::class.java)
        } catch (_: RuntimeException) {
            error("Malformed Mojang session response")
        }
        val id = checkNotNull(profile?.id) { "Mojang session response has no profile ID" }
        check(profile.name == null || profile.name.equals(username, ignoreCase = true)) {
            "Mojang session name does not match the requested profile"
        }
        return GameProfile(id, username, profile.properties ?: PropertyMap.EMPTY)
    }

    override fun close() = client.shutdownNow()

    private data class JoinedProfile(val id: UUID?, val name: String?, val properties: PropertyMap?)

    companion object {
        private val MAX_ATTEMPT = Duration.ofSeconds(3)
        private const val VERIFY_URL = "https://sessionserver.mojang.com/session/minecraft/hasJoined"

        private fun request(username: String, digest: String, address: InetAddress?, timeout: Duration): HttpRequest {
            val query = buildString {
                append("username=").append(URLEncoder.encode(username, UTF_8))
                append("&serverId=").append(URLEncoder.encode(digest, UTF_8))
                if (address != null) append("&ip=").append(URLEncoder.encode(address.hostAddress, UTF_8))
            }
            return HttpRequest.newBuilder(URI.create("$VERIFY_URL?$query"))
                .timeout(timeout).header("Accept", "application/json").GET().build()
        }

        private fun retryDelay(value: String?, now: Instant): Duration {
            val delay = value?.trim()?.let { header ->
                header.toLongOrNull()?.takeIf { it >= 0 }?.let(Duration::ofSeconds)
                    ?: runCatching {
                        Duration.between(now, ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant())
                    }.getOrNull()
            } ?: Duration.ofSeconds(60)
            return delay.coerceIn(Duration.ofSeconds(1), Duration.ofHours(24))
        }
    }
}

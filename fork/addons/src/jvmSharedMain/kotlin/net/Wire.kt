package org.simpmusic.fork.addons.net

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One answer: at most the bytes asked for, and [truncated] when there were more. */
internal class Reply(
    val url: String,
    val status: Int,
    private val headerOf: (String) -> String?,
    val body: ByteArray = ByteArray(0),
    val truncated: Boolean = false,
) {
    fun header(name: String): String? = headerOf(name)
}

/** One GET, no redirect followed. An interface so tests can answer for https hosts. */
internal fun interface Wire {
    /** A name that resolves to this machine fails to connect. */
    suspend fun get(url: String, headers: Map<String, String>, maxBytes: Int): Reply
}

/**
 * [Wire] on OkHttp and not Ktor: signed addresses must go out exactly as given, every redirect must be
 * judged before it is followed, and a name must be checked where it is resolved.
 *
 * @param plain a plain client, for its proxy, DNS and connection pool. It must not have interceptors
 *   that add the app's own sign-ins.
 */
internal class OkHttpWire(plain: OkHttpClient) : Wire {
    private val client = plain.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .cookieJar(CookieJar.NO_COOKIES)
        .cache(null)
        .connectTimeout(20, TimeUnit.SECONDS)
        // Debrid-backed addons can be silent for 30 s; SafeGet ends the call as a whole.
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .dns(
            object : Dns {
                override fun lookup(hostname: String) = plain.dns.lookup(hostname).also { found ->
                    if (!Links.localTestServer && found.any { ThisMachine.holds(it) }) throw UnknownHostException(Links.THIS_MACHINE)
                }
            },
        )
        .build()

    override suspend fun get(url: String, headers: Map<String, String>, maxBytes: Int): Reply {
        val request = Request.Builder().url(url).apply { headers.forEach { (name, value) -> header(name, value) } }.build()
        val call = client.newCall(request)
        return suspendCancellableCoroutine { waiting ->
            waiting.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) {
                    val reply = runCatching { response.use { read(it, url, maxBytes) } }
                    reply.fold({ waiting.resume(it) }, { waiting.resumeWithException(it) })
                }
            })
        }
    }

    private fun read(response: Response, url: String, maxBytes: Int): Reply {
        val source = response.body.source()
        val truncated = source.request(maxBytes + 1L)
        val body = source.buffer.readByteArray(minOf(source.buffer.size, maxBytes.toLong()))
        return Reply(url, response.code, { response.header(it) }, body, truncated)
    }
}

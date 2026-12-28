package io.github.adamroach.alarmpanel.panel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.ConnectionSpec
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.coroutines.executeAsync
import okio.BufferedSink
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import okhttp3.Credentials as OkHttpCredentials

/**
 * dscd's HTTP API.
 *
 * Signing in:
 * - Token: an `Authorization: Bearer` header on each request.
 * - Basic: an `Authorization: Basic` header on each request.
 * - Both: they'd need the same header, so Basic uses it, and dscd gets the session cookie that
 *   api/v1/login returns for the token.
 *
 * Credentials go only to [address], because redirects aren't followed.
 *
 * @param timeout how long to wait for each answer. dscd gives the panel 15 seconds to acknowledge
 *   a command, so commands need more.
 * @param streamTimeout how long the event stream may be silent. dscd sends something at least
 *   every 25 seconds.
 */
public class HttpPanelClient(
    public val address: ServerAddress,
    private val credentials: Credentials,
    timeout: Duration = 20.seconds,
    streamTimeout: Duration = 60.seconds,
    base: OkHttpClient = sharedClient,
) : PanelClient {
    private val http = base
        .newBuilder()
        .connectionSpecs(connectionSpecs(address))
        .cookieJar(MemoryCookieJar())
        .readTimeout(timeout)
        .callTimeout(timeout * 2)
        .build()
    private val streamHttp = http
        .newBuilder()
        .readTimeout(streamTimeout)
        .callTimeout(Duration.ZERO)
        .build()

    private val loginLock = Mutex()

    /** Counts sessions that api/v1/login gave us; 0 means none yet. */
    @Volatile private var session = 0

    /** Counts finished logins, so that requests waiting for one share its failure. */
    @Volatile private var logins = 0
    private var loginFailure: PanelException? = null

    override suspend fun state(): PanelState = get("api/v1/state")

    override suspend fun activity(): List<Activity> = get("api/v1/activity")

    override suspend fun send(command: PanelCommand) {
        signedIn {
            val answer = http.exchange(post(address, command.path, command.body)).orThrow()
            // Whatever else says yes, such as a proxy's sign-in page, isn't dscd acknowledging it.
            if (answer.status != ACCEPTED) throw PanelException(PanelError.NotDscd)
        }
    }

    override fun events(): Flow<PanelEvent> = callbackFlow {
        val (call, response) = signedIn { openStream() }
        launch {
            val error = try {
                response.use {
                    val reader = SseReader(it.body.source())
                    while (true) {
                        val item = reader.next() ?: break
                        PanelEvent.decode(item)?.let(::trySend)
                    }
                }
                // The server closed the stream, e.g. because dscd is restarting.
                PanelException(PanelError.Unreachable(PanelError.Reason.ConnectionLost))
            } catch (e: IllegalArgumentException) {
                // Not JSON, or a value that makes no sense, such as a bad date.
                PanelException(PanelError.NotDscd, e)
            } catch (e: IOException) {
                e.toPanelException(reachedServer = true)
            }
            close(error)
        }
        // Also ends a read that is waiting for data.
        awaitClose { call.cancel() }
    }.buffer(Channel.UNLIMITED).flowOn(Dispatchers.IO)

    private suspend fun openStream(): Pair<Call, Response> {
        val request = Request
            .Builder()
            .url(address.endpoint("api/v1/events"))
            .withCredentials()
            .build()
        val call = streamHttp.newTrackedCall(request)
        val response = call.await()
        try {
            response.check { response.body.string() }
            if (response.body.contentType()?.run { "$type/$subtype" } != "text/event-stream") {
                throw PanelException(PanelError.NotDscd)
            }
        } catch (e: IOException) {
            response.close()
            throw e.toPanelException(reachedServer = true)
        }
        return call to response
    }

    private suspend inline fun <reified T> get(path: String): T {
        val answer = signedIn {
            val request = Request
                .Builder()
                .url(address.endpoint(path))
                .withCredentials()
                .build()
            http.exchange(request).orThrow()
        }
        return decode(answer.text)
    }

    private fun post(address: ServerAddress, path: String, body: JsonObject): Request =
        Request
            .Builder()
            .url(address.endpoint(path))
            .post(OneShotJson(body))
            .withCredentials()
            .build()

    private fun Request.Builder.withCredentials(): Request.Builder = apply {
        when {
            credentials.basic != null -> authorize(credentials.basic)
            credentials.token != null -> header("Authorization", "Bearer ${credentials.token}")
        }
    }

    /**
     * Runs [request], first getting a session if one is needed. If dscd turns the session down (it
     * expired, or dscd's token changed), signs in again and repeats the request once: a request
     * answered with 401 did nothing.
     */
    private suspend fun <T> signedIn(request: suspend () -> T): T {
        val token = credentials.token
        if (token == null || credentials.basic == null) return request()
        val used = signIn(token, replacing = 0)
        return try {
            request()
        } catch (e: PanelException) {
            if (e.error != PanelError.Unauthorized(PanelError.SignIn.Token)) throw e
            signIn(token, replacing = used)
            request()
        }
    }

    /** Gets a session newer than [replacing], unless another request already has. */
    private suspend fun signIn(token: String, replacing: Int): Int {
        val before = logins
        return loginLock.withLock {
            if (session > replacing) return session
            // dscd allows few failures, so one bad token mustn't cost one for each request.
            if (logins > before) loginFailure?.let { throw it }
            loginFailure = null
            try {
                http.exchange(post(address, "api/v1/login", buildJsonObject { put("token", token) })).orThrow()
                ++session
            } catch (e: PanelException) {
                // However this failed, what we were signing in for was never sent.
                throw PanelException(e.error, e, mayHaveWorked = false).also { loginFailure = it }
            } finally {
                logins++
            }
        }
    }

    /**
     * What a server needs to sign in.
     *
     * @property address where the server really is, after any redirects.
     * @property needsToken whether dscd needs its token, or null if that's unknown because Basic
     *   auth comes first.
     */
    public data class Probe(val address: ServerAddress, val needsBasic: Boolean, val needsToken: Boolean?)

    public companion object {
        private const val SESSION_PATH = "api/v1/session"
        private const val MAX_REDIRECTS = 5

        /** What dscd answers once the IT-100 has acknowledged a command. */
        private const val ACCEPTED = 202

        /** Shares threads and connections. Commands must never be repeated, nor silently redirected. */
        private val sharedClient: OkHttpClient by lazy {
            OkHttpClient
                .Builder()
                .retryOnConnectionFailure(false)
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(10.seconds)
                .addNetworkInterceptor(NoteConnection)
                .build()
        }

        /** Even a mistake elsewhere can't send anything in the clear to an https address. */
        private fun connectionSpecs(address: ServerAddress) =
            listOf(if (address.url.isHttps) ConnectionSpec.MODERN_TLS else ConnectionSpec.CLEARTEXT)

        /**
         * Finds out how to sign in to the server at [address]. Pass [basic] once it is known, to
         * see whether dscd also needs its token.
         */
        public suspend fun probe(
            address: ServerAddress,
            basic: Credentials.Basic? = null,
            base: OkHttpClient = sharedClient,
        ): Probe {
            val http = base
                .newBuilder()
                .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT))
                .readTimeout(20.seconds)
                .build()
            var url = address.endpoint(SESSION_PATH)
            repeat(MAX_REDIRECTS + 1) {
                val sameOrigin = url.hasOrigin(address.url)
                val request = Request.Builder().url(url)
                // The password goes only to the origin asked for.
                if (basic != null && sameOrigin) request.authorize(basic)
                val answer = http.exchange(request.build())
                val next = answer.location?.let(url::resolve)
                if (next == null) {
                    val found = url
                        .toString()
                        .removeSuffix(SESSION_PATH)
                        .takeIf { it != url.toString() }
                        ?.let(ServerAddress::parseOrNull) ?: throw PanelException(PanelError.NotDscd)
                    // Redirected to https: ask again there, now with the password.
                    if (basic != null && !sameOrigin) return probe(found, basic, base)
                    return answer.toProbe(found, basic)
                }
                val upgrade = !url.isHttps && next.isHttps
                if (next.host != address.url.host || !(next.hasOrigin(url) || upgrade)) {
                    throw PanelException(PanelError.NotDscd)
                }
                url = next
            }
            throw PanelException(PanelError.NotDscd)
        }

        private fun Answer.toProbe(found: ServerAddress, basic: Credentials.Basic?): Probe {
            failure?.let {
                if (it == PanelError.Unauthorized(PanelError.SignIn.Basic) && basic == null) {
                    return Probe(found, needsBasic = true, needsToken = null)
                }
                throw PanelException(it)
            }
            val s = decode<Session>(text)
            return Probe(found, needsBasic = basic != null, needsToken = s.authRequired && !s.authenticated)
        }

        @Serializable
        private data class Session(
            @SerialName("auth_required") val authRequired: Boolean,
            val authenticated: Boolean,
        )
    }
}

private fun HttpUrl.hasOrigin(other: HttpUrl) = scheme == other.scheme && host == other.host && port == other.port

private fun Request.Builder.authorize(basic: Credentials.Basic) = apply {
    header("Authorization", OkHttpCredentials.basic(basic.username, basic.password, Charsets.UTF_8))
}

private inline fun <reified T> decode(text: String): T = try {
    DscdJson.decodeFromString(text)
} catch (e: IllegalArgumentException) {
    // Not JSON, or a value that makes no sense, such as a bad date.
    throw PanelException(PanelError.NotDscd, e)
}

private class Answer(val status: Int, val text: String, val location: String?, val failure: PanelError?) {
    fun orThrow(): Answer = if (failure == null) this else throw PanelException(failure)
}

/** Sends [request] and reads the whole answer, whatever its status. */
private suspend fun OkHttpClient.exchange(request: Request): Answer {
    val response = newTrackedCall(request).await()
    return withContext(Dispatchers.IO) {
        try {
            response.use {
                val text = it.body.string()
                Answer(it.code, text, if (it.isRedirect) it.header("Location") else null, it.failure { text })
            }
        } catch (e: IOException) {
            throw e.toPanelException(reachedServer = true)
        }
    }
}

private fun OkHttpClient.newTrackedCall(request: Request): Call =
    newCall(request.newBuilder().tag(Connection::class, Connection()).build())

private suspend fun Call.await(): Response = try {
    executeAsync()
} catch (e: IOException) {
    throw e.toPanelException(reachedServer = request().tag(Connection::class)?.isMade == true)
}

private fun Response.check(body: () -> String) {
    failure(body)?.let { throw PanelException(it) }
}

private fun Response.failure(body: () -> String): PanelError? = when (code) {
    in 200..<300 -> null
    in 300..<400 -> PanelError.NotDscd
    401 -> {
        val isBasic = header("WWW-Authenticate").orEmpty().startsWith("basic", ignoreCase = true)
        PanelError.Unauthorized(if (isBasic) PanelError.SignIn.Basic else PanelError.SignIn.Token)
    }
    429 -> PanelError.TooManySignIns
    else -> PanelError.Server(code, runCatching { DscdJson.decodeFromString<Failure>(body()).error }.getOrNull())
}

@Serializable
private data class Failure(val error: String)

/**
 * JSON that OkHttp may send only once. Turning off its retries isn't enough: it still repeats a
 * request after a 503 with `Retry-After: 0`.
 */
private class OneShotJson(json: JsonObject) : RequestBody() {
    private val bytes = json.toString().encodeToByteArray()

    override fun contentType(): MediaType = "application/json".toMediaType()

    override fun contentLength(): Long = bytes.size.toLong()

    override fun isOneShot(): Boolean = true

    override fun writeTo(sink: BufferedSink) {
        sink.write(bytes)
    }
}

/** Whether a request got as far as a connection. If not, a command can't have worked. */
private class Connection {
    @Volatile var isMade = false
}

/** Network interceptors run once there is a connection, TLS included, and before anything is sent. */
private object NoteConnection : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        chain.request().tag(Connection::class)?.isMade = true
        return chain.proceed(chain.request())
    }
}

private fun IOException.toPanelException(reachedServer: Boolean): PanelException {
    if (this is PanelException) return this
    val reason = when {
        reachedServer && this is InterruptedIOException -> PanelError.Reason.TimedOut
        reachedServer -> PanelError.Reason.ConnectionLost
        this is UnknownHostException -> PanelError.Reason.UnknownHost
        this is SSLException -> PanelError.Reason.Certificate
        this is InterruptedIOException -> PanelError.Reason.ConnectTimedOut
        this is ConnectException && (message + cause?.message).contains("network is unreachable", ignoreCase = true) ->
            PanelError.Reason.NoNetwork
        else -> PanelError.Reason.CannotConnect
    }
    return PanelException(PanelError.Unreachable(reason), this)
}

/** Keeps dscd's session cookie in memory only. */
private class MemoryCookieJar : CookieJar {
    private var cookies = emptyList<Cookie>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val replaced = cookies.map { Triple(it.name, it.domain, it.path) }.toSet()
        this.cookies = this.cookies.filterNot { Triple(it.name, it.domain, it.path) in replaced } + cookies
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return cookies.filter { it.expiresAt > now && it.matches(url) }
    }
}

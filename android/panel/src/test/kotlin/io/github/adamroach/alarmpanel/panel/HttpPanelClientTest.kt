package io.github.adamroach.alarmpanel.panel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.count
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class HttpPanelClientTest {
    private val server = MockWebServer()
    private val basic = Credentials.Basic("u", "p")

    @BeforeTest
    fun start() = server.start()

    @AfterTest
    fun stop() = server.close()

    private val address get() = address(server.url("/alarm").toString())

    private fun client(credentials: Credentials = Credentials("tok")) = HttpPanelClient(
        address,
        credentials,
        timeout = 500.milliseconds,
        streamTimeout = 300.milliseconds,
    )

    private fun answer(respond: (RecordedRequest) -> MockResponse) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = respond(request)
        }
    }

    private fun response(code: Int = 200, body: String = "", vararg headers: Pair<String, String>) =
        MockResponse
            .Builder()
            .code(code)
            .body(body)
            .apply { headers.forEach { (name, value) -> setHeader(name, value) } }
            .build()

    private fun test(block: suspend () -> Unit) = runBlocking { withTimeout(20.seconds) { block() } }

    @Test
    fun `sends the token and keeps the prefix`() = test {
        answer { response(body = "[]") }
        assertTrue(client().activity().isEmpty())
        val request = server.takeRequest()
        assertEquals("/alarm/api/v1/activity", request.target)
        assertEquals("Bearer tok", request.headers["Authorization"])
    }

    @Test
    fun `posts commands as JSON`() = test {
        answer { response(202) }
        client(Credentials()).send(PanelCommand.Arm(2, ArmMode.Night))
        val request = server.takeRequest()
        assertEquals("POST /alarm/api/v1/partitions/2/arm", "${request.method} ${request.target}")
        assertEquals("application/json", request.headers["Content-Type"])
        assertNull(request.headers["Authorization"])
        assertEquals("""{"mode":"night"}""", request.body?.utf8())
    }

    @Test
    fun `maps errors`() = test {
        val cases = listOf(
            response(401, "", "WWW-Authenticate" to "Bearer realm=\"dscd\"") to
                PanelError.Unauthorized(PanelError.SignIn.Token),
            response(401, "", "WWW-Authenticate" to "Basic realm=\"x\"") to
                PanelError.Unauthorized(PanelError.SignIn.Basic),
            response(429, """{"error":"slow down"}""") to PanelError.TooManySignIns,
            response(503, """{"error":"the IT-100 is not connected"}""") to
                PanelError.Server(503, "the IT-100 is not connected"),
            response(502, "<html>Bad Gateway</html>") to PanelError.Server(502, null),
            response(200, "<html>Welcome</html>") to PanelError.NotDscd,
        )
        for ((reply, error) in cases) {
            answer { reply }
            assertPanelError(error) { client().state() }
        }
    }

    /** OkHttp repeats requests by itself in more cases than one setting covers. */
    @Test
    fun `a command is sent only once, whatever happens`() = test {
        val lost = MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
        val cases = listOf(
            response(503, "", "Retry-After" to "0") to PanelError.Server(503, null),
            response(408) to PanelError.Server(408, null),
            response(302, "", "Location" to "/alarm/elsewhere") to PanelError.NotDscd,
            response(307, "", "Location" to "/alarm/elsewhere") to PanelError.NotDscd,
            lost to unreachable(PanelError.Reason.ConnectionLost),
        )
        for ((reply, error) in cases) {
            // The first request leaves a connection to reuse, as in the app.
            answer { response(body = "[]") }
            val client = client()
            client.activity()
            val before = server.requestCount
            answer { reply }
            assertPanelError(error, "$reply") { client.send(PanelCommand.Panic(PanicType.Fire)) }
            assertEquals(1, server.requestCount - before, "$reply")
        }
    }

    @Test
    fun `knows whether a command got out`() = test {
        answer { MockResponse.Builder().headersDelay(5, java.util.concurrent.TimeUnit.SECONDS).build() }
        assertPanelError(unreachable(PanelError.Reason.TimedOut)) { client().send(PanelCommand.Keys("1")) }
        val nobody = HttpPanelClient(address("http://127.0.0.1:1"), Credentials())
        assertPanelError(unreachable(PanelError.Reason.CannotConnect)) { nobody.send(PanelCommand.Keys("1")) }
        val unknown = HttpPanelClient(address("https://nowhere.invalid"), Credentials())
        assertPanelError(unreachable(PanelError.Reason.UnknownHost)) { unknown.send(PanelCommand.Keys("1")) }
    }

    @Test
    fun `the event stream ends with an error`() = test {
        answer { response(body = fixture("events.txt"), headers = arrayOf("Content-Type" to "text/event-stream")) }
        var count = 0
        assertPanelError(unreachable(PanelError.Reason.ConnectionLost)) { client().events().count { ++count > 0 } }
        assertTrue(count > 20)
    }

    private fun endlessStream() = MockResponse
        .Builder()
        .setHeader("Content-Type", "text/event-stream")
        .body(": ping\n\n")
        .removeHeader("Content-Length")
        .onResponseEnd(SocketEffect.Stall)
        .build()

    @Test
    fun `a silent stream ends`() = test {
        answer { endlessStream() }
        val events = mutableListOf<PanelEvent>()
        assertPanelError(unreachable(PanelError.Reason.TimedOut)) { client().events().onEach { events += it }.toList() }
        assertEquals(listOf<PanelEvent>(PanelEvent.Ping), events)
    }

    @Test
    fun `canceling closes a quiet stream at once`() = test {
        answer { endlessStream() }
        val client = HttpPanelClient(address, Credentials(), streamTimeout = 60.seconds)
        withContext(Dispatchers.Default) {
            val opened = CompletableDeferred<Unit>()
            val collecting = launch { client.events().collect { opened.complete(Unit) } }
            opened.await()
            withTimeout(5.seconds) { collecting.cancelAndJoin() }
        }
    }

    @Test
    fun `signs in again once when the session ends`() = test {
        val log = mutableListOf<String>()
        answer { request ->
            val path = request.url.pathSegments.last()
            synchronized(log) {
                log += path
                when {
                    request.headers["Authorization"]?.startsWith("Basic ") != true -> response(500)
                    path == "login" -> response(204, "", "Set-Cookie" to "s=${log.count { it == "login" }}; Path=/")
                    request.headers["Cookie"] == "s=2" -> response(body = "[]")
                    else -> response(401, "", "WWW-Authenticate" to "Bearer")
                }
            }
        }
        val c = client(Credentials("tok", basic))
        c.activity()
        c.activity()
        assertEquals(listOf("login", "activity", "login", "activity", "activity"), log.toList())
    }

    @Test
    fun `requests share one sign-in, even one that fails`() = test {
        answer { request ->
            val isLogin = request.target.endsWith("login")
            if (isLogin) {
                MockResponse
                    .Builder()
                    .code(401)
                    .setHeader("WWW-Authenticate", "Bearer")
                    .headersDelay(200, java.util.concurrent.TimeUnit.MILLISECONDS)
                    .build()
            } else {
                response(body = "[]")
            }
        }
        val c = client(Credentials("wrong", basic))
        withContext(Dispatchers.Default) {
            List(8) {
                async { assertPanelError(PanelError.Unauthorized(PanelError.SignIn.Token)) { c.activity() } }
            }.awaitAll()
        }
        assertEquals(1, server.requestCount)
        assertPanelError(PanelError.Unauthorized(PanelError.SignIn.Token)) { c.activity() }
        assertEquals(2, server.requestCount, "a later request tries again")
    }

    // Setting up.

    private val session = """{"auth_required":true,"authenticated":false}"""

    @Test
    fun `the probe follows redirects on the same host`() = test {
        answer { request ->
            if (request.target.startsWith("/new/")) {
                response(body = session)
            } else {
                response(301, "", "Location" to "/new/api/v1/session")
            }
        }
        val probe = HttpPanelClient.probe(address)
        assertEquals(server.url("/new/"), probe.address.url)
        assertEquals(true, probe.needsToken)
    }

    @Test
    fun `the probe goes nowhere else, and takes no password along`() = test {
        val elsewhere = MockWebServer()
        elsewhere.start()
        elsewhere.use {
            val sameHost = elsewhere.url("/api/v1/session")
            for (target in listOf(sameHost, sameHost.newBuilder().host("localhost").build())) {
                answer { response(301, "", "Location" to "$target") }
                assertPanelError(PanelError.NotDscd, "$target") { HttpPanelClient.probe(address, basic) }
            }
            assertEquals(0, elsewhere.requestCount)
        }
    }

    @Test
    fun `the probe names what the server needs`() = test {
        answer { request ->
            if (request.headers["Authorization"] == null) {
                response(401, "", "WWW-Authenticate" to "Basic realm=x")
            } else {
                response(body = session)
            }
        }
        assertEquals(HttpPanelClient.Probe(address, true, null), HttpPanelClient.probe(address))
        assertEquals(HttpPanelClient.Probe(address, true, true), HttpPanelClient.probe(address, basic))
    }
}

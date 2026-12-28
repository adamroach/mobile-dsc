package io.github.adamroach.alarmpanel

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.adamroach.alarmpanel.panel.Credentials
import io.github.adamroach.alarmpanel.panel.Link
import io.github.adamroach.alarmpanel.panel.PanelState
import io.github.adamroach.alarmpanel.panel.Partition
import io.github.adamroach.alarmpanel.panel.ServerAddress
import io.github.adamroach.alarmpanel.panel.ServerConfiguration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Clock

@RunWith(AndroidJUnit4::class)
class LostConnectionTest : AppTest(inDemo = false) {
    private val state = PanelState(
        time = Clock.System.now(),
        link = Link(connected = true),
        partitions = listOf(Partition(1, "Home", status = Partition.Status.Ready, ready = true)),
    )

    /** Sends the state, then nothing more. */
    private val dscd = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.pathSegments.last()) {
            "events" ->
                MockResponse
                    .Builder()
                    .setHeader("Content-Type", "text/event-stream")
                    .body("event: state\ndata: ${Json.encodeToString(state)}\n\n")
                    .removeHeader("Content-Length")
                    .onResponseEnd(SocketEffect.Stall)
                    .build()
            else -> MockResponse(body = "[]")
        }
    }

    /** Someone who has just confirmed an emergency must not be left believing that help was called. */
    @Test
    fun confirmedAlarmSaysThatItFailed() {
        val server = MockWebServer()
        server.dispatcher = dscd
        server.start()
        server.use {
            val address = checkNotNull(ServerAddress.parseOrNull("http://127.0.0.1:${server.port}"))
            runBlocking(Dispatchers.Main) {
                container.session.connect(ServerConfiguration(address, Credentials()))
            }
            waitForStatus(1, "Ready")
            open("Keypad")
            tag("panic.Fire").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitFor(hasTestTag("panic.confirm"))
        }
        compose.waitUntil { !container.session.snapshot.value.isCurrent }
        tag("key.1").assertIsNotEnabled()
        tag("panic.confirm").performClick()
        waitFor(hasTestTag("problem.ok"))
    }
}

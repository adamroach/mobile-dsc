package io.github.adamroach.alarmpanel.panel

import io.github.adamroach.alarmpanel.panel.PanelError.SignIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.consume
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** Runs against the development backend (ios/dev/backend.sh) in every sign-in mode: `make test-integration`. */
@EnabledIfEnvironmentVariable(named = "DSC_INTEGRATION", matches = "1")
class IntegrationTest {
    private enum class Mode(url: String, val credentials: Credentials) {
        Token("http://127.0.0.1:18080", Credentials("development-token")),
        Basic("http://127.0.0.1:18081/alarm", Credentials(basic = password)),
        Both("http://127.0.0.1:18082/alarm", Credentials("development-token", password)),
        ;

        val address = address(url)

        fun client(credentials: Credentials = this.credentials) = HttpPanelClient(address, credentials)
    }

    private fun test(block: suspend CoroutineScope.() -> Unit) =
        runBlocking(Dispatchers.Default) { withTimeout(60.seconds) { block() } }

    /** Types a command into the simulated panel. */
    private fun panel(command: String) {
        val process = ProcessBuilder("../../ios/dev/backend.sh", "panel", command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start()
        assertEquals(0, process.waitFor())
    }

    private suspend fun ReceiveChannel<PanelEvent>.waitFor(match: (PanelEvent) -> Boolean) {
        do {
            val event = receive()
        } while (!match(event))
    }

    private suspend fun ReceiveChannel<PanelEvent>.waitForPartition(match: (Partition) -> Boolean) =
        waitFor { it is PanelEvent.PartitionChanged && match(it.partition) }

    @Test
    fun `watches and commands`() = test {
        for (mode in Mode.entries) {
            val c = mode.client()
            assertEquals(64, c.state().zones.size)
            c.activity()
            c.events().produceIn(this).consume {
                assertIs<PanelEvent.State>(receive())
                panel("open 3")
                waitFor { it is PanelEvent.ZoneChanged && it.zone.number == 3 && it.zone.open }
                panel("close 3")
                waitForPartition { it.ready }
                c.send(PanelCommand.Arm(1, ArmMode.Stay))
                waitForPartition { it.status == Partition.Status.ArmedStay }
                c.send(PanelCommand.Disarm(1, "9999"))
                waitFor { it is PanelEvent.Happened && it.activity.event == "invalid_access_code" }
                c.send(PanelCommand.Disarm(1, "1234"))
                waitForPartition { it.ready }
            }
        }
    }

    @Test
    fun `reports bad input in dscd's words`() = test {
        for (mode in Mode.entries) {
            assertPanelError(PanelError.Server(400, "code must be 4 or 6 digits")) {
                mode.client().send(PanelCommand.Disarm(1, "1"))
            }
        }
    }

    @Test
    fun `names the refused sign-in`() = test {
        val wrong = password.copy(password = "wrong")
        val cases = listOf(
            Triple(Mode.Token, Credentials("wrong"), SignIn.Token),
            Triple(Mode.Token, Credentials(), SignIn.Token),
            Triple(Mode.Basic, Credentials(basic = wrong), SignIn.Basic),
            Triple(Mode.Basic, Credentials(), SignIn.Basic),
            Triple(Mode.Both, Credentials("development-token", wrong), SignIn.Basic),
            Triple(Mode.Both, Credentials("wrong", password), SignIn.Token),
            Triple(Mode.Both, Credentials(basic = password), SignIn.Token),
        )
        for ((mode, credentials, layer) in cases) {
            val c = mode.client(credentials)
            assertPanelError(PanelError.Unauthorized(layer), "$mode $credentials") { c.state() }
            assertPanelError(PanelError.Unauthorized(layer), "$mode $credentials events") { c.events().first() }
        }
    }

    @Test
    fun `concurrent requests share one sign-in`() = test {
        val c = Mode.Both.client()
        assertTrue(List(8) { async { c.state().zones.size } }.awaitAll().all { it == 64 })
    }

    @Test
    fun probes() = test {
        assertEquals(
            HttpPanelClient.Probe(Mode.Token.address, needsBasic = false, needsToken = true),
            HttpPanelClient.probe(Mode.Token.address),
        )
        for (mode in listOf(Mode.Basic, Mode.Both)) {
            assertEquals(
                HttpPanelClient.Probe(mode.address, needsBasic = true, needsToken = null),
                HttpPanelClient.probe(mode.address),
            )
        }
        assertEquals(false, HttpPanelClient.probe(Mode.Basic.address, password).needsToken)
        assertEquals(true, HttpPanelClient.probe(Mode.Both.address, password).needsToken)
        assertPanelError(PanelError.Unauthorized(SignIn.Basic)) {
            HttpPanelClient.probe(Mode.Basic.address, password.copy(password = "wrong"))
        }
    }

    /** The store's results, and recovery when the panel's cable is pulled. */
    @Test
    fun `the store follows the panel`() = test {
        val store = PanelStore(Mode.Both.client())
        val connection = launch { store.run() }

        suspend fun until(condition: (PanelSnapshot) -> Boolean) = store.snapshot.first(condition)
        until { it.isCurrent && it.activity.isNotEmpty() }

        val arm = PanelCommand.Arm(1, ArmMode.Away)
        assertEquals(CommandResult.Confirmed, store.perform(arm))
        assertEquals(CommandResult.Refused(Refusal.InvalidCode), store.perform(PanelCommand.Disarm(1, "9999")))
        assertEquals(CommandResult.Confirmed, store.perform(PanelCommand.Disarm(1, "1234")))

        panel("open 2")
        until { s -> s.state?.openZones?.map { it.number } == listOf(2) }
        assertEquals(CommandResult.Refused(Refusal.FailedToArm), store.perform(arm))
        panel("close 2")
        until { it.state?.summary == Summary.Ready }

        panel("drop")
        val dropped = until { !it.isCurrent }
        assertEquals(PanelSnapshot.Phase.Live to Summary.Offline, dropped.phase to dropped.state?.summary)
        assertIs<CommandResult.Failed>(store.perform(arm))
        until { it.isCurrent }
        connection.cancel()
    }

    private companion object {
        val password = Credentials.Basic("dev", "development")
    }
}

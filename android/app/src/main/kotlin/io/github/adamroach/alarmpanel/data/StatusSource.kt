package io.github.adamroach.alarmpanel.data

import io.github.adamroach.alarmpanel.PanelSession
import io.github.adamroach.alarmpanel.panel.HttpPanelClient
import io.github.adamroach.alarmpanel.panel.Keypad
import io.github.adamroach.alarmpanel.panel.PanelError
import io.github.adamroach.alarmpanel.panel.PanelException
import io.github.adamroach.alarmpanel.panel.PanelState
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * The panel's status at one moment, for the surfaces that aren't connected to it.
 *
 * @property state null unless the server answered; see [problem].
 */
@Serializable
data class PanelStatus(val asOf: Instant, val state: PanelState? = null, val problem: Problem? = null) {
    enum class Problem {
        /** Signed out, or in the demo, which exists only while the app is open. */
        NotSetUp,
        Refused,
        Unreachable,
    }

    companion object {
        /** Leaves out what these surfaces don't show. The display may even hold part of a code. */
        fun of(state: PanelState, asOf: Instant) =
            PanelStatus(asOf, state.copy(keypad = Keypad(), thermostats = emptyList()))
    }
}

class StatusSource(
    private val session: PanelSession,
    private val configurations: ConfigurationStore,
    private val settings: SettingsStore,
) {
    /** The status now: the app's own if it's connected, or else the server's. */
    suspend fun fetch(): PanelStatus {
        val now = Clock.System.now()
        val configuration = configurations.configuration.first()
        val isSignedOut = session.state.value == PanelSession.State.SignedOut
        if (isSignedOut || configuration == null || settings.usesDemo.first()) {
            return PanelStatus(now, problem = PanelStatus.Problem.NotSetUp)
        }
        session.snapshot.value
            .takeIf { it.isCurrent }
            ?.state
            ?.let { return PanelStatus.of(it, now) }
        // There is little time for this, and it should be used to say something.
        val client = HttpPanelClient(configuration.address, configuration.credentials, timeout = TIMEOUT)
        return try {
            PanelStatus.of(client.state(), Clock.System.now())
        } catch (e: PanelException) {
            val problem = when (e.error) {
                is PanelError.Unauthorized -> PanelStatus.Problem.Refused
                else -> PanelStatus.Problem.Unreachable
            }
            PanelStatus(now, problem = problem)
        }
    }

    private companion object {
        val TIMEOUT = 10.seconds
    }
}

package io.github.adamroach.alarmpanel

import io.github.adamroach.alarmpanel.data.CodeVault
import io.github.adamroach.alarmpanel.data.ConfigurationStore
import io.github.adamroach.alarmpanel.data.SettingsStore
import io.github.adamroach.alarmpanel.panel.CommandResult
import io.github.adamroach.alarmpanel.panel.DemoPanelClient
import io.github.adamroach.alarmpanel.panel.HttpPanelClient
import io.github.adamroach.alarmpanel.panel.PanelClient
import io.github.adamroach.alarmpanel.panel.PanelCommand
import io.github.adamroach.alarmpanel.panel.PanelEvent
import io.github.adamroach.alarmpanel.panel.PanelSnapshot
import io.github.adamroach.alarmpanel.panel.PanelStore
import io.github.adamroach.alarmpanel.panel.ServerConfiguration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A command that didn't work, or may not have. It needs acknowledging. */
data class Problem(val command: PanelCommand, val result: CommandResult)

/** The panel the app is connected to, if any, and what every screen shares about it. */
@OptIn(ExperimentalCoroutinesApi::class)
class PanelSession(
    private val configurations: ConfigurationStore,
    private val codeVault: CodeVault,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
    private val newClient: (ServerConfiguration) -> PanelClient = { HttpPanelClient(it.address, it.credentials) },
) {
    sealed interface State {
        /** The saved sign-in is still being read. */
        data object Loading : State

        data object SignedOut : State

        /** There is a panel, real or not. */
        sealed interface Active : State {
            val store: PanelStore
        }

        class Connected(override val store: PanelStore, val configuration: ServerConfiguration) : Active

        class Demo(override val store: PanelStore, val client: DemoPanelClient) : Active
    }

    private val changing = Mutex()

    val state: StateFlow<State>
        field = MutableStateFlow<State>(State.Loading)

    val snapshot: StateFlow<PanelSnapshot> = state
        .flatMapLatest { it.store?.snapshot ?: flowOf(PanelSnapshot()) }
        .stateIn(scope, SharingStarted.Eagerly, PanelSnapshot())

    /** What newly happens at the panel. */
    val events: Flow<PanelEvent> = state.flatMapLatest { it.store?.events ?: emptyFlow() }

    val problem: StateFlow<Problem?>
        field = MutableStateFlow<Problem?>(null)

    init {
        scope.launch {
            val saved = combine(configurations.configuration, settings.usesDemo, ::Pair).first()
            // Something may have signed in meanwhile.
            if (state.value == State.Loading) {
                val (configuration, usesDemo) = saved
                state.value = when {
                    usesDemo -> newDemo()
                    configuration != null -> newConnection(configuration)
                    else -> State.SignedOut
                }
            }
        }
    }

    /** Stays connected to the panel until canceled. */
    suspend fun follow() {
        state.collectLatest {
            it.store?.run()
            // The server refused the sign-in: wait for another.
            awaitCancellation()
        }
    }

    /** Saves the configuration and connects. */
    suspend fun connect(configuration: ServerConfiguration): Unit = change {
        // Another server's panel must not be sent this one's code.
        if (configurations.configuration.first()?.address != configuration.address) codeVault.forget()
        configurations.save(configuration)
        settings.setUsesDemo(false)
        problem.value = null
        state.value = newConnection(configuration)
    }

    /** Uses a pretend panel, until signing out. */
    suspend fun startDemo(): Unit = change {
        settings.setUsesDemo(true)
        state.value = newDemo()
    }

    /** Erases the sign-in and any remembered code. */
    suspend fun signOut(): Unit = change {
        codeVault.forget()
        configurations.clear()
        settings.setUsesDemo(false)
        problem.value = null
        // Last, because it closes the screen that asked, and has the widget read what is saved.
        state.value = State.SignedOut
    }

    /** Makes a change from start to finish, even if the screen that asked for it closes meanwhile. */
    private suspend fun change(block: suspend () -> Unit) = scope.async { changing.withLock { block() } }.await()

    /** Runs a command, and shows a problem if it didn't work. Returns whether the panel did it. */
    suspend fun perform(command: PanelCommand): Boolean {
        val panel = state.value
        val store = panel.store ?: return false
        // Leaving a screen must neither cut off a command nor hide what came of it.
        return scope
            .async {
                val result = store.perform(command)
                if (result != CommandResult.Confirmed && state.value === panel) problem.value = Problem(command, result)
                result == CommandResult.Confirmed
            }.await()
    }

    fun dismissProblem() {
        problem.value = null
    }

    fun retry() {
        state.value.store?.retry()
    }

    private fun newConnection(configuration: ServerConfiguration) =
        State.Connected(PanelStore(newClient(configuration)), configuration)

    private fun newDemo(): State {
        val client = DemoPanelClient(scope)
        return State.Demo(PanelStore(client), client)
    }
}

private val PanelSession.State.store: PanelStore? get() = (this as? PanelSession.State.Active)?.store

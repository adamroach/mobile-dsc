package io.github.adamroach.alarmpanel

import io.github.adamroach.alarmpanel.data.CodeVault
import io.github.adamroach.alarmpanel.data.ConfigurationStore
import io.github.adamroach.alarmpanel.data.SettingsStore
import io.github.adamroach.alarmpanel.panel.CommandResult
import io.github.adamroach.alarmpanel.panel.DemoPanelClient
import io.github.adamroach.alarmpanel.panel.HttpPanelClient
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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A command that didn't work, or may not have. It needs acknowledging. */
data class Problem(val command: PanelCommand, val result: CommandResult)

/** The panel the app is connected to, if any, and what every screen shares about it. */
@OptIn(ExperimentalCoroutinesApi::class)
class PanelSession(
    private val configurations: ConfigurationStore,
    private val codeVault: CodeVault,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
) {
    sealed interface State {
        /** The saved sign-in is still being read. */
        data object Loading : State

        data object SignedOut : State

        /** @property configuration null in the demo. */
        class Active(
            val store: PanelStore,
            val configuration: ServerConfiguration? = null,
            val demo: DemoPanelClient? = null,
        ) : State
    }

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state.asStateFlow()

    val snapshot: StateFlow<PanelSnapshot> = state
        .flatMapLatest { (it as? State.Active)?.store?.snapshot ?: flowOf(PanelSnapshot()) }
        .stateIn(scope, SharingStarted.Eagerly, PanelSnapshot())

    /** What newly happens at the panel. */
    val events: Flow<PanelEvent> = state.flatMapLatest { (it as? State.Active)?.store?.events ?: emptyFlow() }

    private val _problem = MutableStateFlow<Problem?>(null)
    val problem: StateFlow<Problem?> = _problem.asStateFlow()

    init {
        scope.launch {
            val saved = combine(configurations.configuration, settings.usesDemo, ::Pair).first()
            // Something may have signed in meanwhile.
            if (_state.value == State.Loading) {
                val (configuration, usesDemo) = saved
                _state.value = when {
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
            (it as? State.Active)?.store?.run()
            // The server refused the sign-in: wait for another.
            awaitCancellation()
        }
    }

    /** Saves the configuration and connects. */
    suspend fun connect(configuration: ServerConfiguration) {
        // Another server's panel must not be sent this one's code.
        if (configurations.configuration.first()?.address != configuration.address) codeVault.forget()
        configurations.save(configuration)
        settings.setUsesDemo(false)
        _problem.value = null
        _state.value = newConnection(configuration)
    }

    /** Uses a pretend panel, until signing out. */
    suspend fun startDemo() {
        settings.setUsesDemo(true)
        _state.value = newDemo()
    }

    suspend fun signOut() {
        _state.value = State.SignedOut
        _problem.value = null
        configurations.clear()
        codeVault.forget()
        settings.setUsesDemo(false)
    }

    /** Runs a command, and shows a problem if it didn't work. Returns whether the panel did it. */
    suspend fun perform(command: PanelCommand): Boolean {
        val store = (state.value as? State.Active)?.store ?: return false
        // Leaving a screen must not cut off a command, or nobody hears what came of it.
        val result = scope.async { store.perform(command) }.await()
        if (result != CommandResult.Confirmed) _problem.value = Problem(command, result)
        return result == CommandResult.Confirmed
    }

    fun dismissProblem() {
        _problem.value = null
    }

    fun retry() {
        (state.value as? State.Active)?.store?.retry()
    }

    private fun newConnection(c: ServerConfiguration) =
        State.Active(PanelStore(HttpPanelClient(c.address, c.credentials)), configuration = c)

    private fun newDemo(): State.Active {
        val client = DemoPanelClient(scope)
        return State.Active(PanelStore(client), demo = client)
    }
}

package io.github.adamroach.alarmpanel.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.adamroach.alarmpanel.LaunchRequest
import io.github.adamroach.alarmpanel.PanelSession
import io.github.adamroach.alarmpanel.Problem
import io.github.adamroach.alarmpanel.containerViewModelFactory
import io.github.adamroach.alarmpanel.data.LocalNetwork
import io.github.adamroach.alarmpanel.panel.ArmMode
import io.github.adamroach.alarmpanel.panel.PanelCommand
import io.github.adamroach.alarmpanel.panel.PanelError
import io.github.adamroach.alarmpanel.panel.PanelSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What concerns the app as a whole, whichever screen is showing. */
class MainViewModel(private val panel: PanelSession, private val localNetwork: LocalNetwork) : ViewModel() {
    val session: StateFlow<PanelSession.State> = panel.state
    val problem: StateFlow<Problem?> = panel.problem

    val connection: StateFlow<Connection> = combine(panel.snapshot, panel.state) { snapshot, state ->
        Connection(snapshot, isBlocked = isBlocked(snapshot.phase, state))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Connection(panel.snapshot.value))

    private val _launchRequest = MutableStateFlow<LaunchRequest?>(null)

    /** What a shortcut asked for, until it's answered. */
    val launchRequest: StateFlow<LaunchRequest?> = _launchRequest.asStateFlow()

    private val _disarming = MutableStateFlow<Int?>(null)

    /** The partition whose code is being asked for. */
    val disarming: StateFlow<Int?> = _disarming.asStateFlow()

    fun request(request: LaunchRequest) {
        // Without a panel there is nothing to ask about, now or later.
        if (session.value != PanelSession.State.SignedOut) _launchRequest.value = request
    }

    fun finishRequest() {
        _launchRequest.value = null
    }

    fun disarm(partition: Int) {
        finishRequest()
        _disarming.value = partition
    }

    fun stopDisarming() {
        _disarming.value = null
    }

    fun arm(partition: Int, mode: ArmMode) {
        finishRequest()
        viewModelScope.launch { panel.perform(PanelCommand.Arm(partition, mode)) }
    }

    fun dismissProblem() = panel.dismissProblem()

    fun retry() = panel.retry()

    /** Whether the likely cause of an error is that Android keeps the app off the local network. */
    private suspend fun isBlocked(phase: PanelSnapshot.Phase, state: PanelSession.State): Boolean {
        val address = (state as? PanelSession.State.Active)?.configuration?.address ?: return false
        val error = (phase as? PanelSnapshot.Phase.Reconnecting)?.error
        return error is PanelError.Unreachable && localNetwork.isNeededFor(address)
    }

    companion object {
        val Factory = containerViewModelFactory { MainViewModel(session, localNetwork) }
    }
}

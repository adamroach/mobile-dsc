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
import io.github.adamroach.alarmpanel.panel.ServerAddress
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

/** What concerns the app as a whole, whichever screen is showing. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(private val panel: PanelSession, private val localNetwork: LocalNetwork) : ViewModel() {
    val session: StateFlow<PanelSession.State> = panel.state
    val problem: StateFlow<Problem?> = panel.problem

    /** The server to blame Android's local network permission on, as long as it can't be reached. */
    private val unreachable: Flow<ServerAddress?> = combine(panel.snapshot, panel.state) { snapshot, state ->
        val error = (snapshot.phase as? PanelSnapshot.Phase.Reconnecting)?.error
        (state as? PanelSession.State.Connected)?.configuration?.address.takeIf { error is PanelError.Unreachable }
    }.distinctUntilChanged()

    /** Whether the likely cause of an error is that Android keeps the app off the local network. */
    private val isBlocked: Flow<Boolean> = unreachable.transformLatest { address ->
        // Finding out can take a while, and a lost connection must show at once.
        emit(false)
        if (address != null && localNetwork.isNeededFor(address)) emit(true)
    }

    val connection: StateFlow<Connection> = combine(panel.snapshot, isBlocked, ::Connection)
        .stateIn(viewModelScope, SharingStarted.Eagerly, Connection(panel.snapshot.value))

    /** What a shortcut asked for, until it's answered. */
    val launchRequest: StateFlow<LaunchRequest?>
        field = MutableStateFlow<LaunchRequest?>(null)

    /** The partition whose code is being asked for. */
    val disarming: StateFlow<Int?>
        field = MutableStateFlow<Int?>(null)

    init {
        viewModelScope.launch {
            panel.state.filter { it == PanelSession.State.SignedOut }.collect {
                // Without a panel there is nothing to ask about, now or later.
                launchRequest.value = null
                disarming.value = null
            }
        }
    }

    fun request(request: LaunchRequest) {
        if (session.value != PanelSession.State.SignedOut) launchRequest.value = request
    }

    fun finishRequest() {
        launchRequest.value = null
    }

    fun disarm(partition: Int) {
        finishRequest()
        disarming.value = partition
    }

    fun stopDisarming() {
        disarming.value = null
    }

    fun arm(partition: Int, mode: ArmMode) {
        finishRequest()
        viewModelScope.launch { panel.perform(PanelCommand.Arm(partition, mode)) }
    }

    fun dismissProblem() = panel.dismissProblem()

    fun retry() = panel.retry()

    companion object {
        val Factory = containerViewModelFactory { MainViewModel(session, localNetwork) }
    }
}

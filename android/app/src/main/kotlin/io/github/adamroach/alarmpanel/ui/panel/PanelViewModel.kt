package io.github.adamroach.alarmpanel.ui.panel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.adamroach.alarmpanel.PanelSession
import io.github.adamroach.alarmpanel.containerViewModelFactory
import io.github.adamroach.alarmpanel.panel.ArmMode
import io.github.adamroach.alarmpanel.panel.PanelCommand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class PanelViewModel(private val session: PanelSession) : ViewModel() {
    private val _arming = MutableStateFlow<Map<Int, ArmMode>>(emptyMap())

    /** The modes partitions are being armed in, until the panel answers. */
    val arming: StateFlow<Map<Int, ArmMode>> = _arming.asStateFlow()

    fun arm(partition: Int, mode: ArmMode) {
        if (partition in arming.value) return
        _arming.update { it + (partition to mode) }
        viewModelScope.launch {
            session.perform(PanelCommand.Arm(partition, mode))
            _arming.update { it - partition }
        }
    }

    fun activateOutput(partition: Int, number: Int) {
        viewModelScope.launch { session.perform(PanelCommand.Output(partition, number)) }
    }

    companion object {
        val Factory = containerViewModelFactory { PanelViewModel(session) }
    }
}

package io.github.adamroach.alarmpanel.ui.zones

import androidx.compose.foundation.text.input.TextFieldState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.adamroach.alarmpanel.containerViewModelFactory
import io.github.adamroach.alarmpanel.data.SettingsStore
import io.github.adamroach.alarmpanel.panel.PanelState
import io.github.adamroach.alarmpanel.panel.Zone
import io.github.adamroach.alarmpanel.panel.listedZones
import io.github.adamroach.alarmpanel.panel.needsAttention
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ZoneFilter { All, Open, Attention }

class ZonesViewModel(private val settings: SettingsStore) : ViewModel() {
    val search = TextFieldState()

    private val _filter = MutableStateFlow(ZoneFilter.All)
    val filter: StateFlow<ZoneFilter> = _filter.asStateFlow()

    val showsUnnamed: StateFlow<Boolean> =
        settings.showsUnnamedZones.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setFilter(filter: ZoneFilter) {
        _filter.value = filter
    }

    fun setShowsUnnamed(on: Boolean) {
        viewModelScope.launch { settings.setShowsUnnamedZones(on) }
    }

    companion object {
        val Factory = containerViewModelFactory { ZonesViewModel(settings) }
    }
}

/** The zones to list, by what they are doing and by name or number. */
fun PanelState.zones(filter: ZoneFilter, search: String, showsUnnamed: Boolean): List<Zone> =
    listedZones(includingUnnamed = showsUnnamed).filter { zone ->
        when (filter) {
            ZoneFilter.All -> true
            ZoneFilter.Open -> zone.open || zone.alarm
            ZoneFilter.Attention -> zone.needsAttention
        } && (
            search.isBlank() || zone.name.contains(search.trim(), ignoreCase = true) ||
                zone.number.toString() == search.trim()
        )
    }

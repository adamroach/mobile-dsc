package io.github.adamroach.alarmpanel.ui.zones

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import io.github.adamroach.alarmpanel.containerViewModelFactory
import io.github.adamroach.alarmpanel.data.SettingsStore
import io.github.adamroach.alarmpanel.panel.PanelState
import io.github.adamroach.alarmpanel.panel.Zone
import io.github.adamroach.alarmpanel.panel.listedZones
import io.github.adamroach.alarmpanel.panel.needsAttention
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

enum class ZoneFilter { All, Open, Attention }

/** @param saved keeps the search and filter if Android closes the app meanwhile. */
@OptIn(SavedStateHandleSaveableApi::class)
class ZonesViewModel(private val settings: SettingsStore, private val saved: SavedStateHandle) : ViewModel() {
    val search by saved.saveable(saver = TextFieldState.Saver) { TextFieldState() }

    val filter: StateFlow<ZoneFilter> = saved.getStateFlow(FILTER, ZoneFilter.All)

    val showsUnnamed: StateFlow<Boolean> =
        settings.showsUnnamedZones.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), false)

    fun setFilter(filter: ZoneFilter) {
        saved[FILTER] = filter
    }

    fun setShowsUnnamed(on: Boolean) {
        viewModelScope.launch { settings.setShowsUnnamedZones(on) }
    }

    companion object {
        private const val FILTER = "filter"

        val Factory = containerViewModelFactory { ZonesViewModel(settings, it.createSavedStateHandle()) }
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

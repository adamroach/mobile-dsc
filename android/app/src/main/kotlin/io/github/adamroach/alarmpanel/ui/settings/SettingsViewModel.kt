package io.github.adamroach.alarmpanel.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.adamroach.alarmpanel.PanelSession
import io.github.adamroach.alarmpanel.containerViewModelFactory
import io.github.adamroach.alarmpanel.data.CodeVault
import io.github.adamroach.alarmpanel.data.SettingsStore
import io.github.adamroach.alarmpanel.panel.DemoPanelClient
import io.github.adamroach.alarmpanel.panel.DemoPanelClient.Happening
import io.github.adamroach.alarmpanel.panel.PanelState
import io.github.adamroach.alarmpanel.panel.ServerConfiguration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.crypto.Cipher
import kotlin.time.Duration.Companion.seconds

data class SettingsUiState(
    val configuration: ServerConfiguration? = null,
    /** What is happening in the demo, or null if this isn't one. */
    val happenings: Set<Happening>? = null,
    val firmware: String? = null,
    val playsSounds: Boolean = true,
    val vault: CodeVault.Status = CodeVault.Status(),
    val couldNotSaveCode: Boolean = false,
)

class SettingsViewModel(
    private val session: PanelSession,
    private val settings: SettingsStore,
    private val codeVault: CodeVault,
) : ViewModel() {
    private data class Code(val status: CodeVault.Status = CodeVault.Status(), val couldNotSave: Boolean = false)

    private val code = MutableStateFlow(Code())

    val uiState: StateFlow<SettingsUiState> =
        combine(session.state, session.snapshot, settings.playsSounds, code) { state, snapshot, playsSounds, code ->
            SettingsUiState(
                configuration = (state as? PanelSession.State.Connected)?.configuration,
                happenings = snapshot.state?.happenings.takeIf { state is PanelSession.State.Demo },
                firmware = snapshot.state?.firmware,
                playsSounds = playsSounds,
                vault = code.status,
                couldNotSaveCode = code.couldNotSave,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), SettingsUiState())

    /** Fingerprints can be added or removed whenever the app isn't on screen. */
    fun refresh() {
        viewModelScope.launch {
            val status = codeVault.status()
            code.update { it.copy(status = status) }
        }
    }

    fun setPlaysSounds(on: Boolean) {
        viewModelScope.launch { settings.setPlaysSounds(on) }
    }

    fun toggle(happening: Happening) {
        (session.state.value as? PanelSession.State.Demo)?.client?.toggle(happening)
    }

    fun signOut() {
        viewModelScope.launch { session.signOut() }
    }

    fun forgetCode() {
        viewModelScope.launch {
            codeVault.forget()
            refresh()
        }
    }

    /** A cipher for a biometric prompt to unlock. */
    suspend fun savingCipher(): Cipher? =
        codeVault.savingCipher().also { cipher -> code.update { it.copy(couldNotSave = cipher == null) } }

    fun rememberCode(entered: String, unlocked: Cipher) {
        viewModelScope.launch {
            val isSaved = codeVault.save(entered, unlocked)
            code.update { it.copy(couldNotSave = !isSaved) }
            refresh()
        }
    }

    private val PanelState.happenings: Set<Happening>
        get() = buildSet {
            if (zones.any { it.number == DemoPanelClient.BACK_DOOR && it.open }) add(Happening.BackDoor)
            if (troubles.active.isNotEmpty()) add(Happening.PowerFailure)
        }

    companion object {
        val Factory = containerViewModelFactory { SettingsViewModel(session, settings, codeVault) }
    }
}

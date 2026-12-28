package io.github.adamroach.alarmpanel.ui.panel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.adamroach.alarmpanel.PanelSession
import io.github.adamroach.alarmpanel.containerViewModelFactory
import io.github.adamroach.alarmpanel.data.CodeVault
import io.github.adamroach.alarmpanel.panel.PanelCommand
import io.github.adamroach.alarmpanel.ui.common.MAX_CODE_LENGTH
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.crypto.Cipher

data class DisarmUiState(
    /** Kept here only, never in saved state. */
    val code: String = "",
    val isWorking: Boolean = false,
    /** Whether a remembered code can be used. */
    val canUnlock: Boolean = false,
    val isDone: Boolean = false,
) {
    override fun toString(): String = "DisarmUiState(isWorking=$isWorking, isDone=$isDone)"
}

/** Asks for the access code, and disarms with it. */
class DisarmViewModel(
    private val partition: Int,
    private val session: PanelSession,
    private val codeVault: CodeVault,
) : ViewModel() {
    private val _uiState = MutableStateFlow(DisarmUiState())
    val uiState: StateFlow<DisarmUiState> = _uiState.asStateFlow()

    /** Fingerprints can be added or removed whenever the app isn't on screen. */
    suspend fun refresh() {
        val canUnlock = codeVault.status().canUnlock
        _uiState.update { it.copy(canUnlock = canUnlock) }
    }

    fun setCode(code: String) {
        if (code.length <= MAX_CODE_LENGTH) _uiState.update { it.copy(code = code) }
    }

    fun submit() {
        val code = uiState.value.code
        if (PanelCommand.isValidCode(code)) disarm(code)
    }

    /** A cipher for a biometric prompt to unlock. */
    suspend fun unlockingCipher(): Cipher? = codeVault.unlockingCipher().also { if (it == null) refresh() }

    fun submit(unlocked: Cipher) {
        viewModelScope.launch { codeVault.code(unlocked)?.let(::disarm) ?: refresh() }
    }

    private fun disarm(code: String) {
        if (uiState.value.isWorking || !session.snapshot.value.isCurrent) return
        // Whatever comes of it, the code doesn't stay on screen.
        _uiState.update { it.copy(code = "", isWorking = true) }
        viewModelScope.launch {
            val isDisarmed = session.perform(PanelCommand.Disarm(partition, code))
            _uiState.update { it.copy(isWorking = false, isDone = isDisarmed) }
        }
    }

    companion object {
        fun factory(partition: Int) = containerViewModelFactory { DisarmViewModel(partition, session, codeVault) }
    }
}

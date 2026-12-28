package io.github.adamroach.alarmpanel.ui.keypad

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.adamroach.alarmpanel.PanelSession
import io.github.adamroach.alarmpanel.containerViewModelFactory
import io.github.adamroach.alarmpanel.panel.PanelCommand
import io.github.adamroach.alarmpanel.panel.PanicType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/** How far sending an emergency alarm has come. */
enum class PanicProgress { Sending, Sent }

/** @param scope outlives the screen, so that leaving it doesn't cut off keys already pressed. */
class KeypadViewModel(private val session: PanelSession, scope: CoroutineScope) : ViewModel() {
    private val keys = Channel<PanelCommand.Keys>(Channel.UNLIMITED)

    val panics: StateFlow<Map<PanicType, PanicProgress>>
        field = MutableStateFlow<Map<PanicType, PanicProgress>>(emptyMap())

    init {
        // One at a time, in the order they were pressed. If one fails, those waiting are dropped:
        // late, or with a gap before them, they could mean something else.
        scope.launch {
            for (key in keys) {
                if (!session.snapshot.value.isCurrent || !session.perform(key)) drain()
            }
        }
        addCloseable { keys.close() }
    }

    fun press(key: Char, isHeld: Boolean) {
        keys.trySend(PanelCommand.Keys(key.toString(), isHeld))
    }

    private fun drain() {
        do {
            val dropped = keys.tryReceive()
        } while (dropped.isSuccess)
    }

    /**
     * Tries even if the connection was lost while the person was confirming. Either it still gets
     * through, or they are told that it didn't; it must not just do nothing.
     */
    fun panic(type: PanicType) {
        if (panics.value[type] == PanicProgress.Sending) return
        panics.update { it + (type to PanicProgress.Sending) }
        viewModelScope.launch {
            // If it fails, the session shows why.
            if (session.perform(PanelCommand.Panic(type))) {
                panics.update { it + (type to PanicProgress.Sent) }
                delay(8.seconds)
            }
            panics.update { it - type }
        }
    }

    companion object {
        val Factory = containerViewModelFactory { KeypadViewModel(session, scope) }
    }
}

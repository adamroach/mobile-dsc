package io.github.adamroach.alarmpanel.ui.setup

import androidx.annotation.StringRes
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import io.github.adamroach.alarmpanel.PanelSession
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.containerViewModelFactory
import io.github.adamroach.alarmpanel.data.LocalNetwork
import io.github.adamroach.alarmpanel.data.catchingStorageFailure
import io.github.adamroach.alarmpanel.panel.Credentials
import io.github.adamroach.alarmpanel.panel.HttpPanelClient
import io.github.adamroach.alarmpanel.panel.PanelError
import io.github.adamroach.alarmpanel.panel.PanelException
import io.github.adamroach.alarmpanel.panel.ServerAddress
import io.github.adamroach.alarmpanel.panel.ServerConfiguration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SetupField { Address, Username, Password, Token }

sealed interface SetupError {
    data class Text(
        @param:StringRes val id: Int,
    ) : SetupError

    data class Server(val error: PanelError) : SetupError

    /** Nothing answered, and Android keeps the app off the local network. */
    data object LocalNetwork : SetupError
}

data class SetupUiState(
    /** Whether a server is being changed, rather than chosen for the first time. */
    val isEditing: Boolean = false,
    val usesToken: Boolean = false,
    val usesBasic: Boolean = false,
    val isWorking: Boolean = false,
    /** Whether to explain, and then ask for, access to the local network. */
    val explainsLocalNetwork: Boolean = false,
    val error: SetupError? = null,
    /** Where to type next. */
    val focus: SetupField? = null,
    val isDone: Boolean = false,
)

/**
 * Checks a server and how to sign in to it, and connects.
 *
 * @param saved keeps what was typed if Android closes the app meanwhile, except for secrets.
 */
@OptIn(SavedStateHandleSaveableApi::class)
class SetupViewModel(
    private val session: PanelSession,
    private val localNetwork: LocalNetwork,
    private val saved: SavedStateHandle,
    isEditing: Boolean,
) : ViewModel() {
    // Secrets are asked for again, never shown or filled in.
    private val current = (session.state.value as? PanelSession.State.Connected)?.configuration.takeIf { isEditing }

    val address by saved.saveable(
        saver = TextFieldState.Saver,
    ) { TextFieldState(current?.address?.toString().orEmpty()) }
    val username by saved.saveable(saver = TextFieldState.Saver) {
        TextFieldState(
            current
                ?.credentials
                ?.basic
                ?.username
                .orEmpty(),
        )
    }
    val token = TextFieldState()
    val password = TextFieldState()

    val sendsCleartext: Boolean by derivedStateOf {
        ServerAddress.parseOrNull(address.text.toString())?.isCleartext == true
    }

    val uiState: StateFlow<SetupUiState>
        field = MutableStateFlow(
            SetupUiState(
                isEditing = isEditing,
                usesToken = saved[USES_TOKEN] ?: (current?.credentials?.token != null),
                usesBasic = saved[USES_BASIC] ?: (current?.credentials?.basic != null),
            ),
        )

    private var connecting: Job? = null
    private var localNetworkAnswer: CompletableDeferred<Unit>? = null

    fun setUsesToken(on: Boolean) {
        saved[USES_TOKEN] = on
        uiState.update { it.copy(usesToken = on) }
    }

    fun setUsesBasic(on: Boolean) {
        saved[USES_BASIC] = on
        uiState.update { it.copy(usesBasic = on) }
    }

    fun focusHandled() = uiState.update { it.copy(focus = null) }

    fun startDemo() {
        viewModelScope.launch { session.startDemo() }
    }

    /** The person read the explanation and answered Android's question, whichever way. */
    fun localNetworkAnswered() {
        uiState.update { it.copy(explainsLocalNetwork = false) }
        localNetworkAnswer?.complete(Unit)
    }

    fun localNetworkDeclined() {
        connecting?.cancel()
        uiState.update { it.copy(explainsLocalNetwork = false) }
    }

    fun connect() {
        if (address.text.isBlank() || connecting?.isActive == true) return
        connecting = viewModelScope.launch {
            uiState.update { it.copy(isWorking = true, error = null, focus = null) }
            try {
                val error = tryConnecting()
                uiState.update {
                    if (error == null) it.copy(isDone = true) else it.copy(error = error, focus = missingField(it))
                }
            } finally {
                uiState.update { it.copy(isWorking = false) }
            }
        }
    }

    /** Returns what was wrong, or null once connected. If a sign-in is missing, turns on its fields. */
    private suspend fun tryConnecting(): SetupError? {
        val typed = when (val parsed = ServerAddress.parse(address.text.toString())) {
            ServerAddress.ParseResult.Invalid -> return SetupError.Text(R.string.setup_invalid)
            ServerAddress.ParseResult.Insecure -> return SetupError.Text(R.string.setup_insecure)
            is ServerAddress.ParseResult.Valid -> parsed.address
        }
        if (localNetwork.isNeededFor(typed)) askForLocalNetwork()
        return try {
            check(typed)
        } catch (e: PanelException) {
            if (e.error is PanelError.Unreachable && localNetwork.isNeededFor(typed)) {
                SetupError.LocalNetwork
            } else {
                SetupError.Server(e.error)
            }
        }
    }

    private suspend fun askForLocalNetwork() {
        val answer = CompletableDeferred<Unit>()
        localNetworkAnswer = answer
        uiState.update { it.copy(explainsLocalNetwork = true) }
        answer.await()
    }

    private suspend fun check(typed: ServerAddress): SetupError? {
        val basic = if (uiState.value.usesBasic && username.text.isNotEmpty()) {
            Credentials.Basic(username.text.toString(), password.text.toString())
        } else {
            null
        }
        val probe = HttpPanelClient.probe(typed, basic)
        // Where it really is, e.g. after a redirect to https.
        address.setTextAndPlaceCursorAtEnd(probe.address.toString())
        if (probe.needsBasic && basic == null) {
            setUsesBasic(true)
            return SetupError.Text(R.string.setup_needs_basic)
        }
        val token = token.text.toString().takeIf { uiState.value.usesToken && it.isNotEmpty() }
        if (probe.needsToken == true && token == null) {
            setUsesToken(true)
            return SetupError.Text(R.string.setup_needs_token)
        }
        val configuration = ServerConfiguration(probe.address, Credentials(token, basic))
        HttpPanelClient(configuration.address, configuration.credentials).state()
        return save(configuration)
    }

    private suspend fun save(configuration: ServerConfiguration): SetupError? {
        return catchingStorageFailure({
            session.connect(configuration)
            null
        }) { SetupError.Text(R.string.setup_cannot_save) }
    }

    private fun missingField(state: SetupUiState): SetupField? = when {
        state.usesBasic && username.text.isEmpty() -> SetupField.Username
        state.usesBasic && password.text.isEmpty() -> SetupField.Password
        state.usesToken && token.text.isEmpty() -> SetupField.Token
        else -> null
    }

    companion object {
        private const val USES_TOKEN = "usesToken"
        private const val USES_BASIC = "usesBasic"

        fun factory(isEditing: Boolean) =
            containerViewModelFactory { SetupViewModel(session, localNetwork, it.createSavedStateHandle(), isEditing) }
    }
}

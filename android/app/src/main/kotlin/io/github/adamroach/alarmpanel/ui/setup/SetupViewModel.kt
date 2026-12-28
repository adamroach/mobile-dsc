package io.github.adamroach.alarmpanel.ui.setup

import androidx.annotation.StringRes
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.adamroach.alarmpanel.PanelSession
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.containerViewModelFactory
import io.github.adamroach.alarmpanel.data.LocalNetwork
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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException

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

/** Checks a server and how to sign in to it, and connects. */
class SetupViewModel(
    private val session: PanelSession,
    private val localNetwork: LocalNetwork,
    isEditing: Boolean,
) : ViewModel() {
    val address = TextFieldState()
    val token = TextFieldState()
    val username = TextFieldState()
    val password = TextFieldState()

    val sendsCleartext: Boolean by derivedStateOf {
        ServerAddress.parseOrNull(address.text.toString())?.isCleartext == true
    }

    private val _uiState: MutableStateFlow<SetupUiState>
    val uiState: StateFlow<SetupUiState> get() = _uiState.asStateFlow()

    private var connecting: Job? = null
    private var localNetworkAnswer: CompletableDeferred<Unit>? = null

    init {
        val current = (session.state.value as? PanelSession.State.Active)?.configuration.takeIf { isEditing }
        // Secrets are asked for again, never shown or filled in.
        current?.let { address.setTextAndPlaceCursorAtEnd(it.address.toString()) }
        current?.credentials?.basic?.let { username.setTextAndPlaceCursorAtEnd(it.username) }
        _uiState = MutableStateFlow(
            SetupUiState(
                isEditing = isEditing,
                usesToken = current?.credentials?.token != null,
                usesBasic = current?.credentials?.basic != null,
            ),
        )
    }

    fun setUsesToken(on: Boolean) = _uiState.update { it.copy(usesToken = on) }

    fun setUsesBasic(on: Boolean) = _uiState.update { it.copy(usesBasic = on) }

    fun focusHandled() = _uiState.update { it.copy(focus = null) }

    fun startDemo() {
        viewModelScope.launch { session.startDemo() }
    }

    /** The person read the explanation and answered Android's question, whichever way. */
    fun localNetworkAnswered() {
        _uiState.update { it.copy(explainsLocalNetwork = false) }
        localNetworkAnswer?.complete(Unit)
    }

    fun localNetworkDeclined() {
        connecting?.cancel()
        _uiState.update { it.copy(explainsLocalNetwork = false) }
    }

    fun connect() {
        if (address.text.isBlank() || connecting?.isActive == true) return
        connecting = viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, error = null, focus = null) }
            try {
                val error = tryConnecting()
                _uiState.update {
                    if (error == null) it.copy(isDone = true) else it.copy(error = error, focus = missingField(it))
                }
            } finally {
                _uiState.update { it.copy(isWorking = false) }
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
        _uiState.update { it.copy(explainsLocalNetwork = true) }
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
        val failed = SetupError.Text(R.string.setup_cannot_save)
        return try {
            session.connect(configuration)
            null
        } catch (_: IOException) {
            failed
        } catch (_: GeneralSecurityException) {
            failed
        } catch (_: ProviderException) {
            // The Android Keystore isn't working.
            failed
        }
    }

    private fun missingField(state: SetupUiState): SetupField? = when {
        state.usesBasic && username.text.isEmpty() -> SetupField.Username
        state.usesBasic && password.text.isEmpty() -> SetupField.Password
        state.usesToken && token.text.isEmpty() -> SetupField.Token
        else -> null
    }

    companion object {
        fun factory(isEditing: Boolean) =
            containerViewModelFactory { SetupViewModel(session, localNetwork, isEditing) }
    }
}

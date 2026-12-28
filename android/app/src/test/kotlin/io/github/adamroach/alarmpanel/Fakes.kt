package io.github.adamroach.alarmpanel

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.github.adamroach.alarmpanel.data.CodeVault
import io.github.adamroach.alarmpanel.data.ConfigurationStore
import io.github.adamroach.alarmpanel.data.SettingsStore
import io.github.adamroach.alarmpanel.panel.Activity
import io.github.adamroach.alarmpanel.panel.Credentials
import io.github.adamroach.alarmpanel.panel.Link
import io.github.adamroach.alarmpanel.panel.PanelClient
import io.github.adamroach.alarmpanel.panel.PanelCommand
import io.github.adamroach.alarmpanel.panel.PanelError
import io.github.adamroach.alarmpanel.panel.PanelEvent
import io.github.adamroach.alarmpanel.panel.PanelException
import io.github.adamroach.alarmpanel.panel.PanelState
import io.github.adamroach.alarmpanel.panel.Partition
import io.github.adamroach.alarmpanel.panel.ServerAddress
import io.github.adamroach.alarmpanel.panel.ServerConfiguration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import javax.crypto.Cipher
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/** Writing takes a moment, as it does on a device. */
val STORING = 10.milliseconds

class FakeDataStore<T>(initial: T) : DataStore<T> {
    override val data = MutableStateFlow(initial)
    var failure: Exception? = null

    override suspend fun updateData(transform: suspend (t: T) -> T): T {
        delay(STORING)
        failure?.let { throw it }
        return transform(data.value).also { data.value = it }
    }
}

class FakeCodeVault : CodeVault {
    var code: String? = null

    override suspend fun status() = CodeVault.Status(hasCode = code != null, canUseBiometrics = true)

    override suspend fun savingCipher(): Cipher? = null

    override suspend fun save(code: String, unlocked: Cipher) = false

    override suspend fun unlockingCipher(): Cipher? = null

    override suspend fun code(unlocked: Cipher) = code

    override suspend fun forget() {
        delay(STORING)
        code = null
    }
}

/** A client whose event stream and answers the test controls. */
class FakeClient : PanelClient {
    private var stream = Channel<PanelEvent>(Channel.UNLIMITED)
    val sent = mutableListOf<PanelCommand>()
    var onSend: suspend () -> Unit = {}

    override suspend fun state() = READY

    override suspend fun activity() = emptyList<Activity>()

    override fun events(): Flow<PanelEvent> {
        stream = Channel(Channel.UNLIMITED)
        return stream.receiveAsFlow()
    }

    override suspend fun send(command: PanelCommand) {
        sent += command
        onSend()
    }

    fun goLive() {
        stream.trySend(PanelEvent.State(READY))
    }

    fun disconnect(error: PanelError = PanelError.Unreachable(PanelError.Reason.ConnectionLost)) {
        stream.close(PanelException(error))
    }
}

val READY = PanelState(
    time = Instant.fromEpochSeconds(0),
    link = Link(connected = true),
    partitions = listOf(Partition(1, "Home", status = Partition.Status.Ready, ready = true)),
)

fun configuration(url: String = "https://alarm.example.com", token: String = "token") =
    ServerConfiguration(checkNotNull(ServerAddress.parseOrNull(url)), Credentials(token))

/** What a [PanelSession] is made of, signed in unless [saved] is null. */
class Fixture(scope: CoroutineScope, saved: ServerConfiguration? = configuration()) {
    val client = FakeClient()
    val vault = FakeCodeVault().apply { code = "1234" }
    val configurationData = FakeDataStore(saved)
    var hasKey = true
    val configurations = ConfigurationStore(configurationData, deleteKey = { hasKey = false })
    val settingsData = FakeDataStore<Preferences>(emptyPreferences())
    val settings = SettingsStore(settingsData)
    val session = PanelSession(configurations, vault, settings, scope) { client }
}

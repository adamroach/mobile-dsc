package io.github.adamroach.alarmpanel

import android.content.Context
import io.github.adamroach.alarmpanel.data.AndroidLocalNetwork
import io.github.adamroach.alarmpanel.data.CodeVault
import io.github.adamroach.alarmpanel.data.ConfigurationStore
import io.github.adamroach.alarmpanel.data.KeystoreCodeVault
import io.github.adamroach.alarmpanel.data.LocalNetwork
import io.github.adamroach.alarmpanel.data.SettingsStore
import io.github.adamroach.alarmpanel.data.StatusSource
import io.github.adamroach.alarmpanel.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** What the app's parts share, made once. */
class AppContainer(context: Context) {
    /** Lives as long as the process. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settings = SettingsStore(context)
    val configurations = ConfigurationStore(context)
    val codeVault: CodeVault = KeystoreCodeVault(context)
    val localNetwork: LocalNetwork = AndroidLocalNetwork(context)
    val session = PanelSession(configurations, codeVault, settings, scope)
    val statusSource = StatusSource(session, configurations, settings)
    val widgets = WidgetUpdater(context, session, statusSource, scope)
    val sounds = Sounds(session, settings)
    val shortcuts = Shortcuts(context, session)
}

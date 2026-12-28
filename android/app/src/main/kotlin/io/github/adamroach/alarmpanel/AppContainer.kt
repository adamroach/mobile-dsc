package io.github.adamroach.alarmpanel

import android.content.Context
import io.github.adamroach.alarmpanel.data.CodeVault
import io.github.adamroach.alarmpanel.data.ConfigurationStore
import io.github.adamroach.alarmpanel.data.LocalNetwork
import io.github.adamroach.alarmpanel.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** What the app's parts share, made once. */
class AppContainer(context: Context) {
    /** Lives as long as the process. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settings = SettingsStore(context)
    val configurations = ConfigurationStore(context)
    val codeVault = CodeVault(context)
    val localNetwork = LocalNetwork(context)
    val session = PanelSession(configurations, codeVault, settings, scope)
    val sounds = Sounds(session, settings, scope)
    val shortcuts = Shortcuts(context, session, scope)
}

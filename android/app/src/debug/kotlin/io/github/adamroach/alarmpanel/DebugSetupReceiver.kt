package io.github.adamroach.alarmpanel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.adamroach.alarmpanel.panel.Credentials
import io.github.adamroach.alarmpanel.panel.ServerAddress
import io.github.adamroach.alarmpanel.panel.ServerConfiguration
import kotlinx.coroutines.launch

/** Signs the app in from adb, for `make dev`, or into the demo. */
class DebugSetupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as AlarmPanelApp).container
        val address = intent.getStringExtra("url")?.let(ServerAddress::parseOrNull)
        val basic = intent.getStringExtra("user")?.let {
            Credentials.Basic(it, intent.getStringExtra("password").orEmpty())
        }
        val result = goAsync()
        container.scope.launch {
            when {
                address != null -> container.session.connect(
                    ServerConfiguration(address, Credentials(intent.getStringExtra("token"), basic)),
                )
                intent.getBooleanExtra("demo", false) -> container.session.startDemo()
                else -> container.session.signOut()
            }
            result.finish()
        }
    }
}

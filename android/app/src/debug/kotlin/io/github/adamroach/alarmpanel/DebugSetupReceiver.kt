package io.github.adamroach.alarmpanel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidgetManager
import io.github.adamroach.alarmpanel.panel.Credentials
import io.github.adamroach.alarmpanel.panel.ServerAddress
import io.github.adamroach.alarmpanel.panel.ServerConfiguration
import io.github.adamroach.alarmpanel.widget.StatusWidgetReceiver
import kotlinx.coroutines.launch

/** Signs the app in from adb, for `make dev`, or into the demo. */
class DebugSetupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = context.container
        val address = intent.getStringExtra("url")?.let(ServerAddress::parseOrNull)
        val basic = intent.getStringExtra("user")?.let {
            Credentials.Basic(it, intent.getStringExtra("password").orEmpty())
        }
        val result = goAsync()
        container.scope.launch {
            try {
                when {
                    // Asks the launcher to place the widget. The app must be on screen.
                    intent.getBooleanExtra("widget", false) ->
                        GlanceAppWidgetManager(context).requestPinGlanceAppWidget(StatusWidgetReceiver::class.java)
                    address != null -> container.session.connect(
                        ServerConfiguration(address, Credentials(intent.getStringExtra("token"), basic)),
                    )
                    intent.getBooleanExtra("demo", false) -> container.session.startDemo()
                    else -> container.session.signOut()
                }
            } finally {
                result.finish()
            }
        }
    }
}

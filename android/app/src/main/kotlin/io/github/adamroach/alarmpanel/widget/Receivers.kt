package io.github.adamroach.alarmpanel.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import io.github.adamroach.alarmpanel.AlarmPanelApp
import io.github.adamroach.alarmpanel.AppContainer
import kotlinx.coroutines.launch

private val Context.container: AppContainer get() = (applicationContext as AlarmPanelApp).container

class StatusWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StatusWidget()

    /** The first widget was placed. */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        context.container.widgets.startRefreshing()
    }

    /** The last widget was removed. */
    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.container.widgets.stopRefreshing()
    }
}

/** Redraws the widget when its status has become too old to go by. */
class WidgetExpiryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        context.container.scope.launch {
            context.container.widgets.redraw()
            result.finish()
        }
    }
}

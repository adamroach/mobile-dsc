package io.github.adamroach.alarmpanel.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import io.github.adamroach.alarmpanel.container
import kotlinx.coroutines.launch

class StatusWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StatusWidget()

    /** The first widget was placed. */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        context.container.widgets.startRefreshing()
    }

    /** Also after the device restarts, which clears all alarms. */
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        context.container.scope.launch { context.container.widgets.redrawWhenOld() }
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
            try {
                context.container.widgets.redraw()
            } finally {
                result.finish()
            }
        }
    }
}

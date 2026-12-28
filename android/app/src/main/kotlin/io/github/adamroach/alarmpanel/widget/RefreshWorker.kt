package io.github.adamroach.alarmpanel.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.adamroach.alarmpanel.AlarmPanelApp

/** Asks the server for the status, for the widget. */
class RefreshWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        // An unreachable server is something to show, not a reason to try harder.
        (applicationContext as AlarmPanelApp).container.widgets.refresh()
        return Result.success()
    }
}

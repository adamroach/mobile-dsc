package io.github.adamroach.alarmpanel.widget

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import io.github.adamroach.alarmpanel.PanelSession
import io.github.adamroach.alarmpanel.data.JsonSerializer
import io.github.adamroach.alarmpanel.data.PanelStatus
import io.github.adamroach.alarmpanel.data.StatusSource
import io.github.adamroach.alarmpanel.panel.PanelSnapshot
import io.github.adamroach.alarmpanel.ui.common.STATUS_LIFETIME
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toJavaDuration

/** Keeps the home screen widget's status fresh, as far as Android allows. */
class WidgetUpdater(
    private val context: Context,
    private val session: PanelSession,
    private val source: StatusSource,
    private val scope: CoroutineScope,
) {
    private val store: DataStore<PanelStatus?> = DataStoreFactory.create(
        serializer = JsonSerializer(PanelStatus.serializer()),
        corruptionHandler = ReplaceFileCorruptionHandler { null },
        produceFile = { context.dataStoreFile("widget_status") },
    )

    /** The last known status, or null before there is any. */
    val status: Flow<PanelStatus?> = store.data

    private val _drawnAt = MutableStateFlow(Clock.System.now())

    /**
     * The time to judge the status's age by. Without it, Glance wouldn't draw a widget anew whose
     * status is the same, only older.
     */
    val drawnAt: StateFlow<Instant> = _drawnAt.asStateFlow()

    /** Passes on what the app sees while it's open. */
    fun follow() {
        // Whenever a partition changes, and with the latest once the app leaves the screen.
        scope.launch {
            session.snapshot
                .filter { it.state != null }
                .distinctUntilChangedBy { it.state?.partitions to (it.phase == PanelSnapshot.Phase.Stopped) }
                .collect { push(it) }
        }
        // Signing in or out, but not what the start of the app restores.
        scope.launch {
            session.state
                .filter { it != PanelSession.State.Loading }
                .drop(1)
                .collect { if (isPlaced()) refresh() }
        }
        scope.launch {
            // Clearing the app's data leaves its widgets in place, but not their work.
            if (isPlaced()) startRefreshing()
            publishPreview()
        }
    }

    private suspend fun push(snapshot: PanelSnapshot) {
        val state = snapshot.state ?: return
        val heard = snapshot.lastHeard ?: return
        val isDemo = (session.state.value as? PanelSession.State.Active)?.configuration == null
        if (!isDemo && isPlaced()) show(PanelStatus.of(state, heard))
    }

    /** Asks the server. */
    suspend fun refresh() = show(source.fetch())

    private suspend fun isPlaced() =
        GlanceAppWidgetManager(context).getGlanceIds(StatusWidget::class.java).isNotEmpty()

    private suspend fun show(status: PanelStatus) {
        store.updateData { status }
        redraw()
        if (status.state != null) redrawWhenOld()
        // During an exit or entry delay, the state is about to change.
        if (status.state
                ?.partitions
                .orEmpty()
                .any { it.exitDelay || it.entryDelay }
        ) {
            refreshSoon()
        }
    }

    suspend fun redraw() {
        _drawnAt.value = Clock.System.now()
        StatusWidget().updateAll(context)
    }

    fun startRefreshing() {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(INTERVAL.toJavaDuration()).setConstraints(ONLINE).build(),
        )
    }

    fun stopRefreshing() {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        WorkManager.getInstance(context).cancelUniqueWork(SOON)
        alarms.cancel(expiry)
        scope.launch { store.updateData { null } }
    }

    private fun refreshSoon() {
        WorkManager.getInstance(context).enqueueUniqueWork(
            SOON,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<RefreshWorker>()
                .setInitialDelay(DELAY_INTERVAL.toJavaDuration())
                .setConstraints(ONLINE)
                .build(),
        )
    }

    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val expiry: PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, WidgetExpiryReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE,
    )

    /** Even if nothing refreshes it anymore, the widget must not go on showing an old status. */
    private fun redrawWhenOld() {
        // Without waking the device: nobody is looking then.
        val at = System.currentTimeMillis() + STATUS_LIFETIME.inWholeMilliseconds
        alarms.setWindow(AlarmManager.RTC, at, ALARM_WINDOW.inWholeMilliseconds, expiry)
    }

    /** For the widget picker. If Android says it's too soon, the app's next start tries again. */
    @SuppressLint("CheckResult")
    private suspend fun publishPreview() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            GlanceAppWidgetManager(context).setWidgetPreviews(StatusWidgetReceiver::class)
        }
    }

    private companion object {
        const val PERIODIC = "refresh-widget"
        const val SOON = "refresh-widget-soon"
        val INTERVAL = 15.minutes
        val DELAY_INTERVAL = 60.seconds

        /** The most punctual that Android allows without a permission. */
        val ALARM_WINDOW = 10.minutes
        val ONLINE = Constraints(requiredNetworkType = NetworkType.CONNECTED)
    }
}

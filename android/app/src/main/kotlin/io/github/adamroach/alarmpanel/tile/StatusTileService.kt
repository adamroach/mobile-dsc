package io.github.adamroach.alarmpanel.tile

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.DrawableRes
import io.github.adamroach.alarmpanel.AlarmPanelApp
import io.github.adamroach.alarmpanel.MainActivity
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.ui.common.appearance
import io.github.adamroach.alarmpanel.ui.theme.Tone
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** Shows the status in Quick Settings, and opens the app. */
class StatusTileService : TileService() {
    private var fetching: Job? = null

    override fun onStartListening() {
        // Whoever holds a locked phone has no business knowing.
        if (isSecure && isLocked) {
            show(getString(R.string.tile_locked), R.drawable.ic_shield)
            return
        }
        show(getString(R.string.connecting), R.drawable.ic_shield)
        val container = (application as AlarmPanelApp).container
        fetching = container.scope.launch {
            val look = container.statusSource.fetch().appearance(Clock.System.now())
            show(getString(look.title), look.icon, isActive = look.tone == Tone.Armed)
        }
    }

    override fun onStopListening() {
        fetching?.cancel()
    }

    override fun onClick() {
        if (isLocked) unlockAndRun(::openApp) else openApp()
    }

    private fun show(
        status: String,
        @DrawableRes icon: Int,
        isActive: Boolean = false,
    ) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_name)
        tile.subtitle = status
        tile.contentDescription = "${tile.label}, $status"
        tile.icon = Icon.createWithResource(this, icon)
        tile.state = if (isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}

package io.github.adamroach.alarmpanel

import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.adamroach.alarmpanel.panel.ArmMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What a shortcut asks the app for. Any app can send these, so they only ever open a question that
 * the person has to answer.
 */
sealed interface LaunchRequest {
    data class Arm(val mode: ArmMode) : LaunchRequest

    data object Disarm : LaunchRequest

    companion object {
        private const val PREFIX = "io.github.adamroach.alarmpanel."
        const val ARM_STAY = PREFIX + "ARM_STAY"
        const val ARM_AWAY = PREFIX + "ARM_AWAY"
        const val DISARM = PREFIX + "DISARM"

        fun from(intent: Intent?): LaunchRequest? = when (intent?.action) {
            ARM_STAY -> Arm(ArmMode.Stay)
            ARM_AWAY -> Arm(ArmMode.Away)
            DISARM -> Disarm
            else -> null
        }
    }
}

/** The launcher icon's shortcuts, there only while there is a panel to use them on. */
class Shortcuts(private val context: Context, private val session: PanelSession, private val scope: CoroutineScope) {
    fun follow() {
        scope.launch {
            session.state.collect { state ->
                withContext(Dispatchers.Default) {
                    when (state) {
                        PanelSession.State.Loading -> Unit
                        PanelSession.State.SignedOut -> ShortcutManagerCompat.removeAllDynamicShortcuts(context)
                        is PanelSession.State.Active -> ShortcutManagerCompat.setDynamicShortcuts(
                            context,
                            listOf(
                                shortcut(LaunchRequest.ARM_STAY, R.string.shortcut_arm_stay, R.drawable.ic_home, 0),
                                shortcut(LaunchRequest.ARM_AWAY, R.string.shortcut_arm_away, R.drawable.ic_walk, 1),
                                shortcut(LaunchRequest.DISARM, R.string.disarm, R.drawable.ic_lock_open, 2),
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun shortcut(
        action: String,
        @StringRes label: Int,
        @DrawableRes icon: Int,
        rank: Int,
    ) =
        ShortcutInfoCompat
            .Builder(context, action)
            .setShortLabel(context.getString(label))
            .setIcon(IconCompat.createWithResource(context, icon))
            .setIntent(Intent(context, MainActivity::class.java).setAction(action))
            .setRank(rank)
            .build()
}

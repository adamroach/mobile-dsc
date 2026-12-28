package io.github.adamroach.alarmpanel.ui.common

import android.content.Context
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.data.PanelStatus
import io.github.adamroach.alarmpanel.panel.PanelState
import io.github.adamroach.alarmpanel.panel.Summary
import io.github.adamroach.alarmpanel.panel.Zone
import io.github.adamroach.alarmpanel.panel.alarmZones
import io.github.adamroach.alarmpanel.panel.hasKeybusFault
import io.github.adamroach.alarmpanel.panel.hasReportedZones
import io.github.adamroach.alarmpanel.panel.openZones
import io.github.adamroach.alarmpanel.panel.summary
import io.github.adamroach.alarmpanel.ui.theme.Tone
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** How long to present a state as the status. */
private val STATUS_LIFETIME = 1.hours

/** Clocks are often corrected a little, and the time drawn by can be from just before the status. */
private val CLOCK_SLACK = 1.minutes

/** When this becomes too old to go by, or null if it holds no state. */
val PanelStatus.expires: Instant? get() = (asOf + STATUS_LIFETIME).takeIf { state != null }

/**
 * Whether this is too old to go by, because Android hasn't refreshed it. If it seems to come from
 * the future, the device's clock was set back, and there is no telling.
 */
fun PanelStatus.isOld(now: Instant): Boolean = state != null && now - asOf !in -CLOCK_SLACK..<STATUS_LIFETIME

fun PanelStatus.appearance(now: Instant): Appearance = when {
    isOld(now) -> Appearance(R.string.widget_old, R.drawable.ic_history, Tone.Neutral)
    state != null -> state.appearance
    problem == PanelStatus.Problem.NotSetUp ->
        Appearance(R.string.widget_not_set_up, R.drawable.ic_shield, Tone.Neutral)
    problem == PanelStatus.Problem.Refused ->
        Appearance(R.string.signed_out, R.drawable.ic_shield, Tone.Neutral)
    else -> Appearance(R.string.cannot_connect, R.drawable.ic_wifi_off, Tone.Neutral)
}

/** More about it, in a few words. */
fun Context.detail(status: PanelStatus, now: Instant): String {
    val state = status.state
    return when {
        state != null && status.isOld(now) ->
            getString(R.string.widget_old_detail, getString(state.appearance.title))
        state != null -> detail(state)
        status.problem == PanelStatus.Problem.NotSetUp -> getString(R.string.widget_not_set_up_detail)
        status.problem == PanelStatus.Problem.Refused -> getString(R.string.widget_refused)
        else -> getString(R.string.widget_no_answer)
    }
}

private fun Context.detail(state: PanelState): String {
    val open = state.openZones
    return when {
        !state.link.connected -> getString(R.string.link_lost)
        state.hasKeybusFault -> getString(R.string.keybus_fault)
        state.alarmZones.isNotEmpty() -> list(state.alarmZones.map(Zone::name))
        state.summary == Summary.Alarm -> getString(R.string.widget_open_app)
        !state.hasReportedZones -> getString(R.string.widget_zones_not_reported)
        open.isEmpty() -> getString(R.string.everything_closed)
        open.size > 2 -> resources.getQuantityString(R.plurals.zones_open_count, open.size, open.size)
        else -> getString(R.string.open_list, list(open.map(Zone::name)))
    }
}

package io.github.adamroach.alarmpanel.ui.common

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.panel.Activity
import io.github.adamroach.alarmpanel.panel.ArmMode
import io.github.adamroach.alarmpanel.panel.PanelState
import io.github.adamroach.alarmpanel.panel.Partition
import io.github.adamroach.alarmpanel.panel.Partition.Status
import io.github.adamroach.alarmpanel.panel.Summary
import io.github.adamroach.alarmpanel.panel.Trouble
import io.github.adamroach.alarmpanel.panel.Zone
import io.github.adamroach.alarmpanel.panel.isReachable
import io.github.adamroach.alarmpanel.panel.summary
import io.github.adamroach.alarmpanel.ui.theme.Tone

/** How a state looks, on every surface. */
data class Appearance(
    @param:StringRes val title: Int,
    @param:DrawableRes val icon: Int,
    val tone: Tone,
)

val Partition.appearance: Appearance
    get() = when (status) {
        Status.Unknown if armed -> Appearance(R.string.status_armed, R.drawable.ic_shield_lock, Tone.Armed)
        else -> status.appearance
    }

private val Status.appearance: Appearance
    get() = when (this) {
        Status.Alarm -> Appearance(R.string.status_alarm, R.drawable.ic_emergency, Tone.Alarm)
        Status.EntryDelay -> Appearance(R.string.status_entry_delay, R.drawable.ic_timer, Tone.Caution)
        Status.ExitDelay -> Appearance(R.string.status_exit_delay, R.drawable.ic_walk, Tone.Caution)
        Status.ArmedAway -> Appearance(R.string.status_armed_away, R.drawable.ic_shield_lock, Tone.Armed)
        Status.ArmedStay -> Appearance(R.string.status_armed_stay, R.drawable.ic_shield_lock, Tone.Armed)
        Status.ArmedAwayInstant ->
            Appearance(R.string.status_armed_away_instant, R.drawable.ic_shield_lock, Tone.Armed)
        Status.ArmedStayInstant ->
            Appearance(R.string.status_armed_stay_instant, R.drawable.ic_shield_lock, Tone.Armed)
        Status.Ready -> Appearance(R.string.status_ready, R.drawable.ic_verified_user, Tone.Ready)
        Status.ReadyToForceArm ->
            Appearance(R.string.status_ready_to_force_arm, R.drawable.ic_gpp_maybe, Tone.Caution)
        Status.NotReady -> Appearance(R.string.status_not_ready, R.drawable.ic_gpp_maybe, Tone.Caution)
        Status.Unknown -> Appearance(R.string.status_unknown, R.drawable.ic_help, Tone.Neutral)
    }

/** The whole system in one look. One partition speaks for itself; several are summed up. */
val PanelState.appearance: Appearance
    get() = partitions.singleOrNull()?.takeIf { isReachable }?.appearance ?: when (summary) {
        Summary.Offline -> Appearance(R.string.status_offline, R.drawable.ic_wifi_off, Tone.Neutral)
        Summary.Unknown -> Appearance(R.string.status_not_reported, R.drawable.ic_help, Tone.Neutral)
        Summary.Alarm -> Status.Alarm.appearance
        Summary.EntryDelay -> Status.EntryDelay.appearance
        Summary.ExitDelay -> Status.ExitDelay.appearance
        Summary.Armed -> Appearance(R.string.status_armed, R.drawable.ic_shield_lock, Tone.Armed)
        Summary.PartlyArmed -> Appearance(R.string.status_partly_armed, R.drawable.ic_shield_lock, Tone.Armed)
        Summary.Ready -> Status.Ready.appearance
        Summary.NotReady -> Status.NotReady.appearance
    }

val Zone.appearance: Appearance
    get() = when {
        alarm -> Appearance(R.string.status_alarm, R.drawable.ic_emergency, Tone.Alarm)
        tamper -> Appearance(R.string.zone_status_tamper, R.drawable.ic_warning, Tone.Alarm)
        fault -> Appearance(R.string.zone_status_fault, R.drawable.ic_warning, Tone.Alarm)
        !seen -> Appearance(R.string.status_not_reported, R.drawable.ic_help, Tone.Neutral)
        open -> Appearance(R.string.zone_status_open, kindIcon, Tone.Caution)
        else -> Appearance(R.string.zone_status_closed, kindIcon, Tone.Neutral)
    }

/** An icon for the kind of zone, which only its name tells. */
private val Zone.kindIcon: Int
    get() {
        fun isNamed(vararg words: String) = words.any { name.contains(it, ignoreCase = true) }
        return when {
            isNamed("smoke", "heat", "fire", "carbon", "co detector") -> R.drawable.ic_smoke
            isNamed("motion", "pir") -> R.drawable.ic_motion
            isNamed("window", "glass") -> if (open) R.drawable.ic_window_open else R.drawable.ic_window_closed
            isNamed("garage") -> R.drawable.ic_garage
            isNamed("water", "leak", "flood") -> R.drawable.ic_water
            isNamed("door", "gate", "entry") -> if (open) R.drawable.ic_door_open else R.drawable.ic_door_closed
            else -> if (open) R.drawable.ic_sensors else R.drawable.ic_sensors_off
        }
    }

val Trouble.icon: Int
    @DrawableRes get() = when {
        id == "ac" -> R.drawable.ic_power_off
        "battery" in id -> R.drawable.ic_battery_low
        id.startsWith("tlm") -> R.drawable.ic_phone_disabled
        else -> R.drawable.ic_warning
    }

val ArmMode.title: Int
    @StringRes get() = when (this) {
        ArmMode.Stay -> R.string.mode_stay
        ArmMode.Away -> R.string.mode_away
        ArmMode.Night -> R.string.mode_night
    }

val ArmMode.icon: Int
    @DrawableRes get() = when (this) {
        ArmMode.Stay -> R.drawable.ic_home
        ArmMode.Away -> R.drawable.ic_walk
        ArmMode.Night -> R.drawable.ic_night
    }

val ArmMode.hint: Int
    get() = when (this) {
        ArmMode.Stay -> R.string.mode_stay_hint
        ArmMode.Away -> R.string.mode_away_hint
        ArmMode.Night -> R.string.mode_night_hint
    }

val Activity.icon: Int
    @DrawableRes get() = when (severity) {
        Activity.Severity.Alarm -> R.drawable.ic_emergency
        Activity.Severity.Trouble -> R.drawable.ic_warning
        Activity.Severity.Info -> when (event) {
            "zone_open", "zone_left_open" -> R.drawable.ic_door_open
            "zone_restored" -> R.drawable.ic_door_closed
            "partition_armed", "user_closing", "special_closing", "partial_closing" -> R.drawable.ic_shield_lock
            "partition_disarmed", "user_opening", "special_opening" -> R.drawable.ic_lock_open
            "partition_ready" -> R.drawable.ic_verified_user
            "exit_delay_in_progress", "entry_delay_in_progress" -> R.drawable.ic_timer
            else -> R.drawable.ic_circle_full
        }
    }

val Activity.tone: Tone
    get() = when (severity) {
        Activity.Severity.Alarm -> Tone.Alarm
        Activity.Severity.Trouble -> Tone.Caution
        Activity.Severity.Info -> Tone.Neutral
    }

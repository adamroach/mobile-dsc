package io.github.adamroach.alarmpanel.ui.common

import android.content.Context
import android.icu.text.DateFormat
import android.icu.text.DisplayContext
import android.icu.text.ListFormatter
import android.icu.text.MeasureFormat
import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.RelativeDateTimeUnit
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import android.text.format.DateUtils
import androidx.annotation.StringRes
import io.github.adamroach.alarmpanel.Problem
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.panel.Activity
import io.github.adamroach.alarmpanel.panel.CommandResult
import io.github.adamroach.alarmpanel.panel.PanelCommand
import io.github.adamroach.alarmpanel.panel.PanelError
import io.github.adamroach.alarmpanel.panel.Refusal
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Date
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlin.time.Instant

// What the panel library's values are called, in the person's language.

private val Context.locale: ULocale get() = ULocale.forLocale(resources.configuration.locales[0])

/** "A, B, and C". */
fun Context.list(items: List<String>): String = ListFormatter.getInstance(locale).format(items)

/** A time like "5 minutes ago", for the middle of a sentence. */
fun Context.relativeTime(time: Instant, now: Instant = Clock.System.now()): String {
    val age = now - time
    val (unit, per) = when {
        age < 1.minutes -> return getString(R.string.just_now)
        age < 1.hours -> RelativeDateTimeUnit.MINUTE to 1.minutes
        age < 1.days -> RelativeDateTimeUnit.HOUR to 1.hours
        age < 30.days -> RelativeDateTimeUnit.DAY to 1.days
        age < 365.days -> RelativeDateTimeUnit.MONTH to 30.days
        else -> RelativeDateTimeUnit.YEAR to 365.days
    }
    val count = (age / per).toLong()
    return RelativeDateTimeFormatter.getInstance(locale).format(-count.toDouble(), unit)
}

/** The time of day, with the day unless that is today. */
fun Context.clockTime(time: Instant, now: Instant = Clock.System.now()): String {
    val millis = time.toEpochMilliseconds()
    val day = if (DateUtils.isToday(millis) && now - time < 1.days) {
        0
    } else {
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL
    }
    return DateUtils.formatDateTime(this, millis, DateUtils.FORMAT_SHOW_TIME or day)
}

/** The time of day to the second. */
fun Context.timeOfDay(time: Instant): String =
    DateFormat.getTimeInstance(DateFormat.MEDIUM, locale).format(Date(time.toEpochMilliseconds()))

/** "Today", "Yesterday" or a date, for a heading. */
fun Context.dayTitle(day: LocalDate): String {
    val ago = ChronoUnit.DAYS.between(day, LocalDate.now())
    if (ago in 0L..1L) {
        val style = RelativeDateTimeFormatter.Style.LONG
        return RelativeDateTimeFormatter
            .getInstance(locale, null, style, DisplayContext.CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE)
            .format(-ago.toDouble(), RelativeDateTimeUnit.DAY)
    }
    return day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale.toLocale()))
}

/** A length of time in its largest unit, e.g. "2 hours". */
private fun Context.duration(length: Duration): String {
    val (unit, per) = when {
        length < 1.hours -> MeasureUnit.MINUTE to DurationUnit.MINUTES
        length < 1.days -> MeasureUnit.HOUR to DurationUnit.HOURS
        else -> MeasureUnit.DAY to DurationUnit.DAYS
    }
    return MeasureFormat
        .getInstance(locale, MeasureFormat.FormatWidth.WIDE)
        .format(Measure(length.toLong(per), unit))
}

fun Context.text(error: PanelError): String = when (error) {
    is PanelError.Unauthorized -> getString(
        when (error.signIn) {
            PanelError.SignIn.Token -> R.string.error_token
            PanelError.SignIn.Basic -> R.string.error_basic
        },
    )
    PanelError.TooManySignIns -> getString(R.string.error_too_many_sign_ins)
    is PanelError.Server -> error.message ?: getString(R.string.error_status, error.status)
    PanelError.NotDscd -> getString(R.string.error_not_dscd)
    is PanelError.Unreachable -> getString(
        when (error.reason) {
            PanelError.Reason.UnknownHost -> R.string.error_unknown_host
            PanelError.Reason.NoNetwork -> R.string.error_no_network
            PanelError.Reason.CannotConnect, PanelError.Reason.ConnectTimedOut -> R.string.error_cannot_connect
            PanelError.Reason.Certificate -> R.string.error_certificate
            PanelError.Reason.TimedOut -> R.string.error_timed_out
            PanelError.Reason.ConnectionLost -> R.string.error_connection_lost
        },
    )
}

fun Context.title(problem: Problem): String = getString(
    when {
        problem.result == CommandResult.Unconfirmed -> R.string.unconfirmed_title
        else -> when (problem.command) {
            is PanelCommand.Arm -> R.string.failed_arm
            is PanelCommand.Disarm -> R.string.failed_disarm
            is PanelCommand.Output -> R.string.failed_output
            is PanelCommand.Keys -> R.string.failed_keys
            is PanelCommand.Panic -> R.string.failed_panic
        }
    },
)

fun Context.message(problem: Problem): String = when (val result = problem.result) {
    is CommandResult.Failed -> text(result.error)
    is CommandResult.Refused -> getString(
        when (result.reason) {
            Refusal.InvalidCode -> R.string.refused_code
            Refusal.FailedToArm -> R.string.refused_arm
            Refusal.NotAvailable -> R.string.refused_unavailable
            Refusal.LockedOut -> R.string.refused_locked_out
        },
    )
    CommandResult.Confirmed, CommandResult.Unconfirmed -> getString(
        when (problem.command) {
            is PanelCommand.Arm, is PanelCommand.Disarm -> R.string.unconfirmed_arming
            is PanelCommand.Panic -> R.string.unconfirmed_panic
            is PanelCommand.Keys, is PanelCommand.Output -> R.string.unconfirmed_other
        },
    )
}

/** What happened, in words. An event without its own wording uses dscd's title. */
fun Context.text(activity: Activity): String {
    val zone = activity.zoneName ?: activity.zone?.let { getString(R.string.event_zone, it) }
    val partition = activity.partitionName ?: activity.partition?.let { getString(R.string.event_partition, it) }

    fun zoneText(
        @StringRes id: Int,
    ) = getString(id, zone.orEmpty())

    fun partitionText(
        @StringRes id: Int,
    ) = getString(id, partition.orEmpty())

    fun userText(withName: Int, without: Int) =
        activity.userName?.let { getString(withName, partition.orEmpty(), it) } ?: partitionText(without)

    return when (activity.event) {
        "zone_open" -> zoneText(R.string.event_opened)
        "zone_restored" -> zoneText(R.string.event_closed)
        "zone_alarm" -> zoneText(R.string.event_zone_alarm)
        "zone_alarm_restore" -> zoneText(R.string.event_zone_alarm_cleared)
        "zone_tamper" -> zoneText(R.string.event_tampered)
        "zone_tamper_restore" -> zoneText(R.string.event_tamper_cleared)
        "zone_fault" -> zoneText(R.string.event_fault)
        "zone_fault_restore" -> zoneText(R.string.event_fault_cleared)
        "zone_left_open" -> leftOpen(zone.orEmpty(), activity)
        "partition_armed" -> partitionText(
            when (activity.field("Mode")?.contentOrNull) {
                "away" -> R.string.event_armed_away
                "stay" -> R.string.event_armed_stay
                "zero-entry-away" -> R.string.event_armed_away_instant
                "zero-entry-stay" -> R.string.event_armed_stay_instant
                else -> R.string.event_armed
            },
        )
        "partition_disarmed" -> partitionText(R.string.event_disarmed)
        "partition_ready" -> partitionText(R.string.event_ready)
        "partition_not_ready" -> partitionText(R.string.event_not_ready)
        "partition_in_alarm" -> partitionText(R.string.event_partition_alarm)
        "exit_delay_in_progress" -> partitionText(R.string.event_exit_delay)
        "entry_delay_in_progress" -> partitionText(R.string.event_entry_delay)
        "user_closing" -> userText(R.string.event_armed_by, R.string.event_armed_by_user)
        "user_opening" -> userText(R.string.event_disarmed_by, R.string.event_disarmed_by_user)
        "special_closing" -> partitionText(R.string.event_armed_without_code)
        "special_opening" -> partitionText(R.string.event_disarmed_without_code)
        "partial_closing" -> partitionText(R.string.event_armed_bypassed)
        "invalid_access_code" -> getString(R.string.event_invalid_code)
        "link_up" -> getString(R.string.event_link_up)
        "link_down" -> getString(R.string.event_link_down)
        else -> (zone ?: partition)?.let { getString(R.string.event_other, activity.title, it) } ?: activity.title
    }
}

private fun Context.leftOpen(zone: String, activity: Activity): String {
    val length = activity.field("OpenFor")?.doubleOrNull?.seconds
    return when {
        length == null || length < 1.minutes -> getString(R.string.event_left_open, zone)
        activity.field("SinceKnown")?.booleanOrNull == false ->
            getString(R.string.event_left_open_for_at_least, zone, duration(length))
        else -> getString(R.string.event_left_open_for, zone, duration(length))
    }
}

private fun Activity.field(name: String) = fields?.get(name)?.jsonPrimitive

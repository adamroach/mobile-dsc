package io.github.adamroach.alarmpanel.ui.panel

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.panel.ArmMode
import io.github.adamroach.alarmpanel.panel.Link
import io.github.adamroach.alarmpanel.panel.PanelState
import io.github.adamroach.alarmpanel.panel.Partition
import io.github.adamroach.alarmpanel.panel.Thermostat
import io.github.adamroach.alarmpanel.panel.Zone
import io.github.adamroach.alarmpanel.panel.alarmZones
import io.github.adamroach.alarmpanel.panel.canArm
import io.github.adamroach.alarmpanel.panel.canDisarm
import io.github.adamroach.alarmpanel.panel.openZones
import io.github.adamroach.alarmpanel.panel.unexplainedTrouble
import io.github.adamroach.alarmpanel.ui.Connection
import io.github.adamroach.alarmpanel.ui.ConnectionActions
import io.github.adamroach.alarmpanel.ui.PanelScaffold
import io.github.adamroach.alarmpanel.ui.common.IconText
import io.github.adamroach.alarmpanel.ui.common.Section
import io.github.adamroach.alarmpanel.ui.common.Working
import io.github.adamroach.alarmpanel.ui.common.appearance
import io.github.adamroach.alarmpanel.ui.common.hint
import io.github.adamroach.alarmpanel.ui.common.icon
import io.github.adamroach.alarmpanel.ui.common.isTextLarge
import io.github.adamroach.alarmpanel.ui.common.list
import io.github.adamroach.alarmpanel.ui.common.relativeTime
import io.github.adamroach.alarmpanel.ui.common.rememberNow
import io.github.adamroach.alarmpanel.ui.common.title
import io.github.adamroach.alarmpanel.ui.theme.AlarmPanelTheme
import io.github.adamroach.alarmpanel.ui.theme.Tone
import kotlin.time.Clock
import kotlin.time.Instant

/** The system at a glance, and arming and disarming it. */
@Composable
fun PanelScreen(
    connection: Connection,
    actions: ConnectionActions,
    onDisarm: (partition: Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PanelViewModel = viewModel(factory = PanelViewModel.Factory),
) {
    val arming by viewModel.arming.collectAsStateWithLifecycle()
    PanelScaffold(stringResource(R.string.tab_panel), connection, actions, modifier) { state ->
        Overview(
            state,
            isEnabled = connection.snapshot.isCurrent,
            arming,
            onArm = viewModel::arm,
            onDisarm,
            onOutput = viewModel::activateOutput,
        )
    }
}

@Composable
private fun Overview(
    state: PanelState,
    isEnabled: Boolean,
    arming: Map<Int, ArmMode>,
    onArm: (Int, ArmMode) -> Unit,
    onDisarm: (Int) -> Unit,
    onOutput: (Int, Int) -> Unit,
) {
    val now = rememberNow()
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(330.dp),
        modifier = Modifier.fillMaxSize().testTag("panel"),
        contentPadding = PaddingValues(16.dp),
        verticalItemSpacing = 16.dp,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (state.partitions.isEmpty()) {
            item(key = "waiting") {
                Section {
                    Text(
                        stringResource(R.string.waiting_for_panel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(state.partitions, key = { "partition ${it.number}" }) { partition ->
            PartitionCard(
                partition,
                state,
                now,
                isEnabled,
                arming[partition.number],
                onArm = { onArm(partition.number, it) },
                onDisarm = { onDisarm(partition.number) },
                onOutput = { onOutput(partition.number, it) },
                Modifier.animateItem(),
            )
        }
        item(key = "system") { SystemCard(state, Modifier.animateItem()) }
        items(state.thermostats, key = { "thermostat ${it.number}" }) {
            ThermostatCard(it, Modifier.animateItem())
        }
    }
}

@Composable
private fun PartitionCard(
    partition: Partition,
    state: PanelState,
    now: Instant,
    isEnabled: Boolean,
    arming: ArmMode?,
    onArm: (ArmMode) -> Unit,
    onDisarm: () -> Unit,
    onOutput: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tag = "partition.${partition.number}"
    Section(
        modifier,
        border = if (partition.alarm) BorderStroke(3.dp, Tone.Alarm.color) else null,
    ) {
        Row {
            val look = partition.appearance
            // Large text needs the whole width.
            if (!isTextLarge) {
                Icon(painterResource(look.icon), null, Modifier.size(40.dp), tint = look.tone.color)
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}.testTag("$tag.status")) {
                val quiet = MaterialTheme.colorScheme.onSurfaceVariant
                Text(partition.name, color = quiet, style = MaterialTheme.typography.titleSmall)
                Text(stringResource(look.title), style = MaterialTheme.typography.headlineSmall)
                LocalContext.current.detail(partition, state, now)?.let {
                    Text(it, color = quiet, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Outputs(partition, isEnabled, onOutput)
        }
        if (partition.lockout) {
            IconText(stringResource(R.string.keypad_locked_out), R.drawable.ic_shield_lock, Tone.Caution)
        }
        if (partition.canDisarm) {
            Button(
                onDisarm,
                Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("$tag.disarm"),
                enabled = isEnabled,
            ) { ButtonLabel(stringResource(R.string.disarm), R.drawable.ic_lock_open) }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ArmMode.entries.forEach { mode ->
                    val hint = stringResource(mode.hint)
                    FilledTonalButton(
                        onClick = { onArm(mode) },
                        Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .testTag("$tag.arm.${mode.name}")
                            .semantics { onClick(label = hint, action = null) },
                        enabled = isEnabled && partition.canArm && arming == null,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Working(arming == mode) { ButtonLabel(stringResource(mode.title), mode.icon) } }
                }
            }
        }
    }
}

@Composable
private fun ButtonLabel(
    text: String,
    @DrawableRes icon: Int,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** What to know, or to do, about a partition's status. */
private fun Context.detail(partition: Partition, state: PanelState, now: Instant): String? {
    val changed = partition.changed
    return when {
        partition.alarm && state.alarmZones.isEmpty() -> getString(R.string.disarm_to_silence)
        partition.alarm -> list(state.alarmZones.map(Zone::name))
        partition.entryDelay -> getString(R.string.disarm_now)
        partition.exitDelay -> getString(R.string.leave_now)
        (partition.armed || partition.ready) && changed != null -> {
            val time = relativeTime(changed, now)
            val user = partition.lastUserName
            when {
                partition.armed && user != null -> getString(R.string.armed_by, user, time)
                partition.armed -> getString(R.string.armed_since, time)
                user != null -> getString(R.string.disarmed_by, user, time)
                else -> getString(R.string.disarmed_since, time)
            }
        }
        partition.armed -> null
        partition.ready -> getString(R.string.everything_closed)
        partition.readyToForceArm -> getString(R.string.open_zones_bypassed)
        state.openZones.isNotEmpty() -> getString(R.string.open_list, openZones(state))
        else -> null
    }
}

private fun Context.openZones(state: PanelState): String {
    val names = state.openZones.map(Zone::name)
    if (names.size <= 3) return list(names)
    val rest = names.size - 2
    return list(names.take(2) + resources.getQuantityString(R.plurals.more_zones, rest, rest))
}

@Composable
private fun Outputs(partition: Partition, isEnabled: Boolean, onOutput: (Int) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton({ isOpen = true }, Modifier.testTag("partition.${partition.number}.more"), enabled = isEnabled) {
            Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more_for, partition.name))
        }
        DropdownMenu(isOpen, onDismissRequest = { isOpen = false }) {
            Text(
                stringResource(R.string.command_outputs),
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
            for (number in 1..OUTPUTS) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.activate_output, number)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_bolt), null) },
                    enabled = isEnabled,
                    onClick = {
                        isOpen = false
                        onOutput(number)
                    },
                )
            }
        }
    }
}

private const val OUTPUTS = 4

/** Troubles, or that there are none. */
@Composable
private fun SystemCard(state: PanelState, modifier: Modifier = Modifier) {
    val low = state.zones.filter(Zone::lowBattery)
    val isUnexplained = state.unexplainedTrouble.isNotEmpty()
    Section(modifier, stringResource(R.string.system)) {
        state.troubles.active.forEach { IconText(it.title, it.icon, Tone.Caution) }
        if (low.isNotEmpty()) {
            val names = LocalContext.current.list(low.map(Zone::name))
            IconText(stringResource(R.string.low_battery_list, names), R.drawable.ic_battery_low, Tone.Caution)
        }
        if (isUnexplained) {
            IconText(stringResource(R.string.unexplained_trouble), R.drawable.ic_warning, Tone.Caution)
        }
        if (state.troubles.active.isEmpty() && low.isEmpty() && !isUnexplained) {
            IconText(stringResource(R.string.no_troubles), R.drawable.ic_check_circle, Tone.Ready)
        }
    }
}

@Composable
private fun ThermostatCard(thermostat: Thermostat, modifier: Modifier = Modifier) {
    Section(modifier, stringResource(R.string.thermostat, thermostat.number)) {
        Text(stringResource(R.string.degrees, thermostat.indoor), style = MaterialTheme.typography.displaySmall)
        Text(
            stringResource(
                R.string.thermostat_detail,
                thermostat.outdoor,
                thermostat.heatPoint,
                thermostat.coolPoint,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@PreviewLightDark
@Composable
private fun PanelPreview() = AlarmPanelTheme {
    val state = PanelState(
        time = Clock.System.now(),
        link = Link(connected = true),
        zones = listOf(Zone(1, "Front Door", open = true)),
        partitions = listOf(
            Partition(1, "House", status = Partition.Status.ArmedStay, armed = true),
            Partition(2, "Workshop", status = Partition.Status.NotReady),
        ),
    )
    Overview(state, isEnabled = true, emptyMap(), { _, _ -> }, {}, { _, _ -> })
}

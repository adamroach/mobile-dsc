package io.github.adamroach.alarmpanel.ui.zones

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.panel.Activity
import io.github.adamroach.alarmpanel.ui.Connection
import io.github.adamroach.alarmpanel.ui.ConnectionActions
import io.github.adamroach.alarmpanel.ui.PanelScaffold
import io.github.adamroach.alarmpanel.ui.activity.ActivityRow
import io.github.adamroach.alarmpanel.ui.common.Labeled
import io.github.adamroach.alarmpanel.ui.common.Section
import io.github.adamroach.alarmpanel.ui.common.appearance
import io.github.adamroach.alarmpanel.ui.common.relativeTime
import io.github.adamroach.alarmpanel.ui.common.rememberNow

/** One zone, and what has happened there. */
@Composable
fun ZoneDetailScreen(
    number: Int,
    connection: Connection,
    actions: ConnectionActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = connection.snapshot.state
        ?.zones
        ?.find { it.number == number }
        ?.name
        .orEmpty()
    PanelScaffold(name, connection, actions, modifier, onBack) { state ->
        val zone = state.zones.find { it.number == number } ?: return@PanelScaffold
        val activity = connection.snapshot.activity.filter { it.zone == number }
        LazyColumn(Modifier.fillMaxSize().testTag("zone"), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Section(Modifier.padding(16.dp)) {
                    Labeled(stringResource(R.string.zone_status)) {
                        val look = zone.appearance
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(painterResource(look.icon), null, Modifier.size(20.dp), tint = look.tone.color)
                            Text(stringResource(look.title))
                        }
                    }
                    Labeled(stringResource(R.string.zone_number), number.toString())
                    Labeled(
                        stringResource(R.string.zone_battery),
                        stringResource(if (zone.lowBattery) R.string.zone_battery_low else R.string.zone_battery_ok),
                    )
                    zone.changed?.let {
                        Labeled(
                            stringResource(R.string.zone_changed),
                            LocalContext.current.relativeTime(it, rememberNow()),
                        )
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.tab_activity),
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (activity.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.zone_no_activity),
                        Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(activity, key = Activity::toString) { ActivityRow(it, showsDate = true) }
        }
    }
}

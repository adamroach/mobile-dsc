package io.github.adamroach.alarmpanel.ui.zones

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.panel.PanelState
import io.github.adamroach.alarmpanel.panel.Zone
import io.github.adamroach.alarmpanel.panel.hasReportedZones
import io.github.adamroach.alarmpanel.panel.listedZones
import io.github.adamroach.alarmpanel.panel.needsAttention
import io.github.adamroach.alarmpanel.panel.openZones
import io.github.adamroach.alarmpanel.panel.recency
import io.github.adamroach.alarmpanel.ui.Connection
import io.github.adamroach.alarmpanel.ui.ConnectionActions
import io.github.adamroach.alarmpanel.ui.PanelScaffold
import io.github.adamroach.alarmpanel.ui.common.Choices
import io.github.adamroach.alarmpanel.ui.common.Message
import io.github.adamroach.alarmpanel.ui.common.appearance
import io.github.adamroach.alarmpanel.ui.common.isTextLarge
import io.github.adamroach.alarmpanel.ui.common.relativeTime
import io.github.adamroach.alarmpanel.ui.common.rememberNow
import io.github.adamroach.alarmpanel.ui.theme.Tone
import kotlin.time.Instant

@Composable
fun ZonesScreen(
    connection: Connection,
    actions: ConnectionActions,
    onOpen: (zone: Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ZonesViewModel = viewModel(factory = ZonesViewModel.Factory),
) {
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val showsUnnamed by viewModel.showsUnnamed.collectAsStateWithLifecycle()
    PanelScaffold(
        stringResource(R.string.tab_zones),
        connection,
        actions,
        // Beside a detail, the list is given the focus when it opens. Without this, the search field
        // would take it and bring up the keyboard.
        modifier.focusTarget(),
        toolbar = {
            // Without names, all zones are listed anyway.
            if (connection.snapshot.state
                    ?.zones
                    .orEmpty()
                    .any(Zone::named)
            ) {
                Options(showsUnnamed, viewModel::setShowsUnnamed)
            }
        },
    ) { state ->
        Column {
            Search(viewModel.search)
            Choices(
                listOf(
                    ZoneFilter.All to R.string.zones_all,
                    ZoneFilter.Open to R.string.zones_open,
                    ZoneFilter.Attention to R.string.zones_attention,
                ),
                filter,
                viewModel::setFilter,
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val search = viewModel.search.text.toString()
            val zones = state.zones(filter, search, showsUnnamed)
            if (zones.isEmpty()) {
                Empty(state, filter, search)
            } else {
                Zones(zones, state, showsUnnamed, onOpen)
            }
        }
    }
}

@Composable
private fun Options(showsUnnamed: Boolean, onChange: (Boolean) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton({ isOpen = true }) {
            Icon(painterResource(R.drawable.ic_filter), stringResource(R.string.zones_options))
        }
        DropdownMenu(isOpen, onDismissRequest = { isOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.zones_show_unnamed)) },
                onClick = {
                    onChange(!showsUnnamed)
                    isOpen = false
                },
                modifier = Modifier.semantics {
                    role = Role.Checkbox
                    toggleableState = ToggleableState(showsUnnamed)
                },
                trailingIcon = { Checkbox(showsUnnamed, onCheckedChange = null) },
            )
        }
    }
}

@Composable
private fun Search(state: TextFieldState) {
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        state = state,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("zones.search"),
        placeholder = { Text(stringResource(R.string.zones_search), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
        trailingIcon = {
            if (state.text.isNotEmpty()) {
                IconButton({ state.clearText() }) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.zones_clear_search))
                }
            }
        },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        onKeyboardAction = { focusManager.clearFocus() },
        lineLimits = TextFieldLineLimits.SingleLine,
        shape = CircleShape,
    )
}

@Composable
private fun Zones(zones: List<Zone>, state: PanelState, showsUnnamed: Boolean, onOpen: (Int) -> Unit) {
    val now = rememberNow()
    LazyColumn(Modifier.fillMaxSize().testTag("zones"), contentPadding = PaddingValues(bottom = 16.dp)) {
        items(zones, key = Zone::number) { ZoneRow(it, now, { onOpen(it.number) }, Modifier.animateItem()) }
        item(key = "summary") {
            val open = state.openZones.size
            Text(
                pluralStringResource(R.plurals.zones_summary, open, open, state.listedZones(showsUnnamed).size),
                Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ZoneRow(zone: Zone, now: Instant, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val look = zone.appearance
    val status = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (zone.lowBattery) {
                Icon(
                    painterResource(R.drawable.ic_battery_low),
                    stringResource(R.string.zone_low_battery),
                    tint = Tone.Caution.color,
                )
            }
            Text(
                stringResource(look.title),
                color = if (zone.open || zone.needsAttention) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                fontWeight = if (zone.open || zone.alarm) FontWeight.SemiBold else null,
                style = MaterialTheme.typography.bodyMedium,
            )
            // How recently it was open, fading over hours. The time says the same.
            Box(
                Modifier
                    .size(8.dp)
                    .alpha(zone.recency(now))
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
    }
    val time = zone.changed?.let { LocalContext.current.relativeTime(it, now) }
    val isLarge = isTextLarge
    ListItem(
        onClick = onClick,
        modifier = modifier.testTag("zone.${zone.number}"),
        supportingContent = if (time == null && !isLarge) {
            null
        } else {
            {
                Column {
                    time?.let { Text(it) }
                    if (isLarge) status()
                }
            }
        },
        leadingContent = { Icon(painterResource(look.icon), null, tint = look.tone.color) },
        trailingContent = status.takeIf { !isLarge },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    ) { Text(zone.name) }
}

@Composable
private fun Empty(state: PanelState, filter: ZoneFilter, search: String) {
    when {
        search.isNotBlank() -> Message(stringResource(R.string.zones_no_match, search.trim()), R.drawable.ic_search)
        !state.hasReportedZones -> Message(stringResource(R.string.zones_none_reported), R.drawable.ic_sensors)
        else -> when (filter) {
            ZoneFilter.All -> Message(stringResource(R.string.zones_none), R.drawable.ic_sensors)
            ZoneFilter.Open -> Message(stringResource(R.string.zones_all_closed), R.drawable.ic_check_circle)
            ZoneFilter.Attention ->
                Message(stringResource(R.string.zones_no_attention), R.drawable.ic_check_circle)
        }
    }
}

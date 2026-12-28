package io.github.adamroach.alarmpanel.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.panel.PanelSnapshot
import io.github.adamroach.alarmpanel.panel.PanelSnapshot.Phase
import io.github.adamroach.alarmpanel.panel.PanelState
import io.github.adamroach.alarmpanel.ui.common.Message
import io.github.adamroach.alarmpanel.ui.common.relativeTime
import io.github.adamroach.alarmpanel.ui.common.rememberNow
import io.github.adamroach.alarmpanel.ui.common.text
import io.github.adamroach.alarmpanel.ui.theme.Tone
import kotlin.time.Instant

/**
 * What every screen needs to know about where its contents come from.
 *
 * @property isBlocked whether Android is probably what keeps the app from the server.
 */
@Immutable
data class Connection(val snapshot: PanelSnapshot, val isBlocked: Boolean = false)

/** What a person can do about the connection. */
@Immutable
class ConnectionActions(val retry: () -> Unit, val openSettings: () -> Unit)

/**
 * The frame of a screen about the panel. Whenever its contents are old they are dimmed, under a
 * notice saying why and since when.
 *
 * @param onBack leads back, on a screen that isn't a tab's first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PanelScaffold(
    title: String,
    connection: Connection,
    actions: ConnectionActions,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    toolbar: @Composable RowScope.() -> Unit = {},
    content: @Composable (PanelState) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        title,
                        Modifier.semantics { heading() },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = { onBack?.let { BackButton(it) } },
                actions = {
                    toolbar()
                    if (onBack == null) {
                        IconButton(onClick = actions.openSettings, Modifier.testTag("settings")) {
                            Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            val state = connection.snapshot.state
            if (state == null) {
                Placeholder(connection, actions)
            } else {
                Column {
                    val isCurrent = connection.snapshot.isCurrent
                    AnimatedVisibility(!isCurrent) { Notice(connection, state, actions) }
                    Box(Modifier.weight(1f).alpha(if (isCurrent) 1f else STALE_ALPHA)) { content(state) }
                }
            }
        }
    }
}

private const val STALE_ALPHA = 0.5f

@Composable
fun BackButton(onClick: () -> Unit) {
    IconButton(onClick) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
}

/** Shown until there is any state. */
@Composable
private fun Placeholder(connection: Connection, actions: ConnectionActions) {
    val context = LocalContext.current
    when (val phase = connection.snapshot.phase) {
        is Phase.Reconnecting, is Phase.Refused -> Message(
            title = stringResource(R.string.cannot_connect),
            icon = R.drawable.ic_wifi_off,
            detail = context.cause(connection, null, rememberNow()),
        ) { ConnectionButtons(phase, connection.isBlocked, actions) }
        Phase.Connecting, Phase.Live, Phase.Stopped -> Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator()
            Text(stringResource(R.string.connecting))
        }
    }
}

@Composable
private fun Notice(connection: Connection, state: PanelState, actions: ConnectionActions) {
    val context = LocalContext.current
    val snapshot = connection.snapshot
    val now = rememberNow()
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("connection.notice"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(PaddingValues(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 4.dp))) {
            Row(
                Modifier.semantics(mergeDescendants = true) {}.padding(end = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(painterResource(R.drawable.ic_wifi_off), null, tint = Tone.Caution.color)
                Column {
                    Text(
                        stringResource(
                            when (snapshot.phase) {
                                Phase.Live -> R.string.status_offline
                                is Phase.Refused -> R.string.signed_out
                                is Phase.Reconnecting -> R.string.connection_lost
                                Phase.Connecting, Phase.Stopped -> R.string.connecting
                            },
                        ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        listOf(context.cause(connection, state, now), context.age(snapshot, now))
                            .filter(String::isNotEmpty)
                            .joinToString(" "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(Modifier.align(Alignment.End)) {
                ConnectionButtons(snapshot.phase, connection.isBlocked, actions)
            }
        }
    }
}

@Composable
private fun ConnectionButtons(phase: Phase, isBlocked: Boolean, actions: ConnectionActions) {
    val context = LocalContext.current
    if (isBlocked) {
        TextButton(onClick = context::openAppPermissions) { Text(stringResource(R.string.open_permissions)) }
    }
    when (phase) {
        is Phase.Refused -> TextButton(actions.openSettings) { Text(stringResource(R.string.settings)) }
        is Phase.Reconnecting -> TextButton(actions.retry) { Text(stringResource(R.string.retry)) }
        else -> Unit
    }
}

private fun Context.cause(connection: Connection, state: PanelState?, now: Instant): String =
    when (val phase = connection.snapshot.phase) {
        Phase.Live -> {
            val since = state?.link?.since
            when {
                state?.link?.connected == true -> getString(R.string.keybus_fault)
                since != null -> getString(R.string.link_lost_since, relativeTime(since, now))
                else -> getString(R.string.link_lost)
            }
        }
        is Phase.Refused -> text(phase.error)
        is Phase.Reconnecting ->
            if (connection.isBlocked) getString(R.string.error_local_network) else text(phase.error)
        Phase.Connecting, Phase.Stopped -> ""
    }

/** How old what is on screen is. */
private fun Context.age(snapshot: PanelSnapshot, now: Instant): String {
    val heard = snapshot.lastHeard
    return if (snapshot.phase == Phase.Live || heard == null) {
        getString(R.string.may_be_old)
    } else {
        getString(R.string.last_updated, relativeTime(heard, now))
    }
}

/** Opens the system's page about this app, where its permissions are. */
fun Context.openAppPermissions() {
    val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    try {
        startActivity(page)
    } catch (_: ActivityNotFoundException) {
        // Nothing else leads there.
    }
}

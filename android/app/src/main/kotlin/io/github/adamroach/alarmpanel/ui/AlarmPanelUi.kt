package io.github.adamroach.alarmpanel.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import io.github.adamroach.alarmpanel.LaunchRequest
import io.github.adamroach.alarmpanel.PanelSession
import io.github.adamroach.alarmpanel.Problem
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.panel.PanelSnapshot
import io.github.adamroach.alarmpanel.panel.Summary
import io.github.adamroach.alarmpanel.panel.summary
import io.github.adamroach.alarmpanel.ui.activity.ActivityScreen
import io.github.adamroach.alarmpanel.ui.common.Message
import io.github.adamroach.alarmpanel.ui.common.message
import io.github.adamroach.alarmpanel.ui.common.title
import io.github.adamroach.alarmpanel.ui.keypad.KeypadScreen
import io.github.adamroach.alarmpanel.ui.panel.DisarmSheet
import io.github.adamroach.alarmpanel.ui.panel.PanelScreen
import io.github.adamroach.alarmpanel.ui.settings.LicensesScreen
import io.github.adamroach.alarmpanel.ui.settings.SettingsScreen
import io.github.adamroach.alarmpanel.ui.setup.EditServerScreen
import io.github.adamroach.alarmpanel.ui.setup.SetupScreen
import io.github.adamroach.alarmpanel.ui.zones.ZoneDetailScreen
import io.github.adamroach.alarmpanel.ui.zones.ZonesScreen
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

@Composable
fun AlarmPanelUi(viewModel: MainViewModel) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    when (session) {
        // The splash screen is still showing.
        PanelSession.State.Loading -> Unit
        PanelSession.State.SignedOut ->
            // Its own owner, so that what was typed is gone once it has served. The activity saves the
            // state of only its own view models, so this one needs its own place for that too.
            rememberSaveableStateHolder().SaveableStateProvider("setup") {
                CompositionLocalProvider(LocalViewModelStoreOwner provides rememberViewModelStoreOwner()) {
                    SetupScreen()
                }
            }
        is PanelSession.State.Active -> Main(viewModel)
    }
}

@Composable
private fun Main(viewModel: MainViewModel) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val disarming by viewModel.disarming.collectAsStateWithLifecycle()
    val problem by viewModel.problem.collectAsStateWithLifecycle()
    val request by viewModel.launchRequest.collectAsStateWithLifecycle()
    val navigator = rememberNavigator()
    val snapshot = connection.snapshot

    Navigation(navigator, connection, viewModel::retry, viewModel::disarm)
    Announcements(snapshot)
    disarming?.let { DisarmSheet(it, snapshot, viewModel::stopDisarming) }
    request?.let {
        LaunchedEffect(it) { navigator.goHome() }
        LaunchRequestDialog(it, snapshot, viewModel::arm, viewModel::disarm, viewModel::finishRequest)
    }
    problem?.let { ProblemDialog(it, viewModel::dismissProblem) }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun Navigation(
    navigator: Navigator,
    connection: Connection,
    onRetry: () -> Unit,
    onDisarm: (partition: Int) -> Unit,
) {
    val actions = remember(onRetry, navigator) {
        ConnectionActions(retry = onRetry, openSettings = { navigator.open(Screen.Settings) })
    }
    val suite = rememberNavigationSuiteScaffoldState()
    LaunchedEffect(navigator.isInSettings) { if (navigator.isInSettings) suite.hide() else suite.show() }

    NavigationSuiteScaffold(
        navigationItems = {
            Tab.entries.forEach { tab ->
                val isAlarm = tab == Tab.Panel && connection.snapshot.state?.summary == Summary.Alarm
                NavigationSuiteItem(
                    selected = navigator.tab == tab,
                    onClick = { navigator.select(tab) },
                    icon = { Icon(painterResource(tab.icon), null) },
                    label = { Text(stringResource(tab.label)) },
                    modifier = Modifier.testTag("tab.${tab.name}"),
                    badge = if (isAlarm) ({ AlarmBadge() }) else null,
                )
            }
        },
        state = suite,
    ) {
        NavDisplay(
            entries = navigator.entries(
                entryProvider {
                    entry<Screen.Panel> { PanelScreen(connection, actions, onDisarm) }
                    entry<Screen.Zones>(
                        metadata = ListDetailSceneStrategy.listPane(
                            detailPlaceholder = {
                                Message(stringResource(R.string.zones_choose), R.drawable.ic_door_open)
                            },
                        ),
                    ) { ZonesScreen(connection, actions, { navigator.open(Screen.ZoneDetail(it)) }) }
                    entry<Screen.ZoneDetail>(metadata = ListDetailSceneStrategy.detailPane()) {
                        ZoneDetailScreen(it.number, connection, actions, navigator::goBack)
                    }
                    entry<Screen.Keypad> { KeypadScreen(connection, actions) }
                    entry<Screen.Activity> { ActivityScreen(connection, actions) }
                    entry<Screen.Settings> {
                        SettingsScreen(
                            onBack = navigator::goBack,
                            onEditServer = { navigator.open(Screen.EditServer) },
                            onOpenLicenses = { navigator.open(Screen.Licenses) },
                        )
                    }
                    entry<Screen.EditServer> { EditServerScreen(onDone = navigator::goBack) }
                    entry<Screen.Licenses> { LicensesScreen(onBack = navigator::goBack) }
                },
            ),
            sceneStrategies = listOf(rememberListDetailSceneStrategy<NavKey>()),
            onBack = navigator::goBack,
        )
    }
}

@Composable
private fun AlarmBadge() {
    val alarm = stringResource(R.string.status_alarm)
    Badge(Modifier.semantics { contentDescription = alarm }) { Text("!") }
}

@Composable
private fun ProblemDialog(problem: Problem, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(problem) { haptics.performHapticFeedback(HapticFeedbackType.Reject) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onDismiss, Modifier.testTag("problem.ok")) { Text(stringResource(R.string.ok)) }
        },
        icon = { Icon(painterResource(R.drawable.ic_warning), null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(context.title(problem)) },
        text = { Text(context.message(problem)) },
    )
}

/** Tells a screen reader about changes that are otherwise only seen, whichever screen is showing. */
@Composable
private fun Announcements(snapshot: PanelSnapshot) {
    val lost = stringResource(R.string.announce_lost)
    val connected = stringResource(R.string.announce_connected)
    val alarm = stringResource(R.string.announce_alarm)
    val entryDelay = stringResource(R.string.announce_entry_delay)
    val haptics = LocalHapticFeedback.current
    var text by remember { mutableStateOf("") }
    var saidLost by remember { mutableStateOf(false) }

    LaunchedEffect(snapshot.isCurrent) {
        if (snapshot.isCurrent && saidLost) {
            saidLost = false
            text = connected
        } else if (!snapshot.isCurrent && snapshot.state != null) {
            // Coming back to the app reconnects within moments, which isn't worth a word.
            delay(3.seconds)
            saidLost = true
            text = lost
        }
    }
    val summary = snapshot.state?.summary
    LaunchedEffect(summary) {
        if (summary == Summary.Alarm) {
            text = alarm
            haptics.performHapticFeedback(HapticFeedbackType.Reject)
        } else if (summary == Summary.EntryDelay) {
            text = entryDelay
        }
    }
    LaunchedEffect(text) {
        delay(5.seconds)
        text = ""
    }
    Box(
        Modifier.size(1.dp).semantics {
            liveRegion = LiveRegionMode.Assertive
            // An empty one would be a stop with nothing to say.
            if (text.isNotEmpty()) contentDescription = text
        },
    )
}

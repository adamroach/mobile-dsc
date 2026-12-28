package io.github.adamroach.alarmpanel.ui.keypad

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.ui.Connection
import io.github.adamroach.alarmpanel.ui.ConnectionActions
import io.github.adamroach.alarmpanel.ui.PanelScaffold

/** The panel's keypad: display, lights, keys and emergency buttons. */
@Composable
fun KeypadScreen(
    connection: Connection,
    actions: ConnectionActions,
    modifier: Modifier = Modifier,
    viewModel: KeypadViewModel = viewModel(factory = KeypadViewModel.Factory),
) {
    val panics by viewModel.panics.collectAsStateWithLifecycle()
    PanelScaffold(stringResource(R.string.tab_keypad), connection, actions, modifier) { state ->
        val isEnabled = connection.snapshot.isCurrent
        Box(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("keypad"),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = 480.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Display(state.keypad)
                Lights(state.keypad.leds)
                Keys(isEnabled, viewModel::press)
                FunctionKeys(isEnabled) { viewModel.press(it, isHeld = true) }
                EmergencyButtons(panics, isEnabled, viewModel::panic)
            }
        }
    }
}

@Composable
private fun Keys(isEnabled: Boolean, onPress: (key: Char, isHeld: Boolean) -> Unit) {
    // Keypads look the same in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf("123", "456", "789", "*0#", "<=>").forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { Key(it, isEnabled, onPress, Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** A key that can be tapped, or held for the panel's long-press functions. */
@Composable
private fun Key(key: Char, isEnabled: Boolean, onPress: (Char, Boolean) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(
                enabled = isEnabled,
                role = Role.Button,
                onLongClickLabel = stringResource(R.string.key_hold),
                onLongClick = { onPress(key, true) },
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                onPress(key, false)
            }.testTag("key.$key"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Box(Modifier.heightIn(min = 60.dp).padding(8.dp), contentAlignment = Alignment.Center) {
            when (key) {
                '<' -> KeyIcon(R.drawable.ic_chevron_left, R.string.key_scroll_left)
                '=' -> KeyIcon(R.drawable.ic_both_arrows, R.string.key_both_arrows)
                '>' -> KeyIcon(R.drawable.ic_chevron_right, R.string.key_scroll_right)
                else -> Text(key.toString(), style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}

@Composable
private fun KeyIcon(
    @DrawableRes icon: Int,
    @StringRes label: Int,
) {
    Icon(painterResource(icon), stringResource(label), Modifier.size(28.dp))
}

private enum class FunctionKey(
    val key: Char,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
) {
    Stay('a', R.string.key_stay, R.drawable.ic_home),
    Away('b', R.string.key_away, R.drawable.ic_walk),
    Chime('c', R.string.key_chime, R.drawable.ic_bell),
    Reset('d', R.string.key_reset, R.drawable.ic_reset),
    Exit('e', R.string.key_exit, R.drawable.ic_door_open),
}

/** Function keys always need holding on a real keypad, so a tap does that. */
@Composable
private fun FunctionKeys(isEnabled: Boolean, onPress: (Char) -> Unit) {
    val haptics = LocalHapticFeedback.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FunctionKey.entries.forEach { function ->
            FilledTonalButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                    onPress(function.key)
                },
                modifier = Modifier.weight(1f).testTag("key.${function.key}"),
                enabled = isEnabled,
                shape = MaterialTheme.shapes.large,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(painterResource(function.icon), null, Modifier.size(24.dp))
                    Text(stringResource(function.label), maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

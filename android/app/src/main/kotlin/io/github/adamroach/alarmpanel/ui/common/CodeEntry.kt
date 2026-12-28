package io.github.adamroach.alarmpanel.ui.common

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.adamroach.alarmpanel.R

const val MAX_CODE_LENGTH = 6

/**
 * Number keys for an access code, which shows how many digits have been entered, not which. A
 * hardware keyboard works too.
 *
 * @param onUnlock uses a remembered code, if there is one.
 */
@Composable
fun CodeEntry(
    code: String,
    onCodeChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    onUnlock: (() -> Unit)? = null,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val haptics = LocalHapticFeedback.current

    fun type(digit: Char) {
        haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
        if (code.length < MAX_CODE_LENGTH) onCodeChange(code + digit)
    }
    Column(
        modifier
            .focusRequester(focusRequester)
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                val typed = it.utf16CodePoint.toChar()
                when {
                    typed in '0'..'9' -> type(typed)
                    it.key == Key.Backspace -> onCodeChange(code.dropLast(1))
                    it.key == Key.Enter || it.key == Key.NumPadEnter -> onSubmit()
                    else -> return@onKeyEvent false
                }
                true
            }.focusable(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Dots(code.length)
        // Keypads look the same in every language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            listOf("123", "456", "789").forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { row.forEach { Digit(it, ::type) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                if (onUnlock != null) {
                    IconKey(R.drawable.ic_fingerprint, R.string.biometric_unlock, "code.biometric", onClick = onUnlock)
                } else {
                    Box(Modifier.size(KEY_SIZE))
                }
                Digit('0', ::type)
                IconKey(R.drawable.ic_backspace, R.string.delete, "code.delete", code.isNotEmpty()) {
                    onCodeChange(code.dropLast(1))
                }
            }
        }
    }
}

private val KEY_SIZE = 72.dp

@Composable
private fun Dots(count: Int) {
    val label = stringResource(R.string.disarm_code_label)
    val entered = pluralStringResource(R.plurals.digits_entered, count, count)
    Row(
        Modifier.heightIn(min = 32.dp).clearAndSetSemantics {
            contentDescription = label
            stateDescription = entered
            liveRegion = LiveRegionMode.Polite
        },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(if (count > 4) MAX_CODE_LENGTH else 4) { i ->
            Icon(
                painterResource(if (i < count) R.drawable.ic_circle_full else R.drawable.ic_circle_empty),
                null,
                Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun Digit(digit: Char, onType: (Char) -> Unit) {
    FilledTonalButton(
        { onType(digit) },
        Modifier.key().testTag("code.$digit"),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Text(digit.toString(), style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
private fun IconKey(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    tag: String,
    isEnabled: Boolean = true,
    onClick: () -> Unit,
) {
    TextButton(onClick, Modifier.key().testTag(tag), enabled = isEnabled) {
        Icon(painterResource(icon), stringResource(label), Modifier.size(32.dp))
    }
}

/** The same width for each key, and room for large text. */
private fun Modifier.key() = widthIn(KEY_SIZE, KEY_SIZE).heightIn(min = KEY_SIZE)

package io.github.adamroach.alarmpanel.ui.keypad

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.panel.PanicType
import io.github.adamroach.alarmpanel.ui.panel.IgnoreObscuredTouches
import io.github.adamroach.alarmpanel.ui.theme.Tone

@Composable
internal fun EmergencyButtons(
    progress: Map<PanicType, PanicProgress>,
    isEnabled: Boolean,
    onPanic: (PanicType) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.emergency),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PanicType.entries.forEach { type ->
                PanicButton(type, progress[type], isEnabled, { onPanic(type) }, Modifier.weight(1f))
            }
        }
        Text(
            stringResource(R.string.emergency_notice),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private const val HOLD_MILLIS = 3_000

/**
 * Sets off a panic alarm after being held for 3 seconds. Assistive technologies and keyboards,
 * which can't hold, get a confirmation instead.
 */
@Composable
private fun PanicButton(
    type: PanicType,
    progress: PanicProgress?,
    isEnabled: Boolean,
    onPanic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val send by rememberUpdatedState(onPanic)
    val haptics = LocalHapticFeedback.current
    var isHolding by remember { mutableStateOf(false) }
    var confirms by remember { mutableStateOf(false) }
    val held = remember { Animatable(0f) }

    LaunchedEffect(isHolding) {
        if (isHolding) held.animateTo(1f, tween(HOLD_MILLIS, easing = LinearEasing)) else held.animateTo(0f)
    }
    LaunchedEffect(progress) {
        if (progress == PanicProgress.Sent) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    }
    if (confirms) ConfirmDialog(type, onConfirm = onPanic, onDismiss = { confirms = false })

    val fill = Tone.Alarm.color
    val action = stringResource(R.string.panic_action)
    Surface(
        modifier
            .testTag("panic.${type.name}")
            .onKeyEvent {
                val isPress =
                    isEnabled && it.type == KeyEventType.KeyUp && (it.key == Key.Enter || it.key == Key.Spacebar)
                if (isPress) confirms = true
                isPress
            }.focusable(isEnabled)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (!isEnabled) disabled()
                if (progress != null) liveRegion = LiveRegionMode.Assertive
                onClick(action) {
                    confirms = isEnabled
                    isEnabled
                }
            }.pointerInput(isEnabled) {
                if (!isEnabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown()
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    isHolding = true
                    try {
                        withTimeout(HOLD_MILLIS.toLong()) { waitForUpOrCancellation() }
                    } catch (_: PointerEventTimeoutCancellationException) {
                        send()
                    } finally {
                        isHolding = false
                    }
                }
            },
        shape = MaterialTheme.shapes.large,
        color = fill.copy(alpha = 0.16f),
        contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isEnabled) 1f else 0.6f),
    ) {
        Box(
            Modifier
                .drawBehind { drawRect(fill.copy(alpha = 0.45f), size = Size(size.width * held.value, size.height)) }
                .heightIn(min = 60.dp)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(if (progress == PanicProgress.Sent) R.drawable.ic_check else type.icon),
                    null,
                    Modifier.size(22.dp),
                    tint = LocalContentColor.current,
                )
                Text(
                    stringResource(
                        when (progress) {
                            null -> type.label
                            PanicProgress.Sending -> R.string.panic_sending
                            PanicProgress.Sent -> R.string.panic_sent
                        },
                    ),
                    maxLines = 1,
                    softWrap = false,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun ConfirmDialog(type: PanicType, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                modifier = Modifier.testTag("panic.confirm"),
            ) { Text(stringResource(R.string.panic_confirm_button), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
        icon = {
            IgnoreObscuredTouches()
            Icon(painterResource(type.icon), stringResource(type.label))
        },
        title = { Text(stringResource(R.string.panic_confirm)) },
    )
}

private val PanicType.label: Int
    @StringRes get() = when (this) {
        PanicType.Fire -> R.string.panic_fire
        PanicType.Ambulance -> R.string.panic_medical
        PanicType.Police -> R.string.panic_police
    }

private val PanicType.icon: Int
    @DrawableRes get() = when (this) {
        PanicType.Fire -> R.drawable.ic_fire
        PanicType.Ambulance -> R.drawable.ic_medical
        PanicType.Police -> R.drawable.ic_police
    }

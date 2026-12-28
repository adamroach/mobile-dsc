package io.github.adamroach.alarmpanel.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import io.github.adamroach.alarmpanel.LaunchRequest
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.panel.ArmMode
import io.github.adamroach.alarmpanel.panel.PanelSnapshot
import io.github.adamroach.alarmpanel.panel.Partition
import io.github.adamroach.alarmpanel.panel.canArm
import io.github.adamroach.alarmpanel.panel.canDisarm
import io.github.adamroach.alarmpanel.ui.common.title
import io.github.adamroach.alarmpanel.ui.panel.IgnoreObscuredTouches

/** Asks about what a shortcut wants done, once the panel can do it. */
@Composable
fun LaunchRequestDialog(
    request: LaunchRequest,
    snapshot: PanelSnapshot,
    onArm: (Int, ArmMode) -> Unit,
    onDisarm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!snapshot.isCurrent) return
    val partitions = snapshot.state?.partitions.orEmpty()
    when (request) {
        LaunchRequest.Disarm -> {
            val armed = partitions.filter(Partition::canDisarm)
            LaunchedEffect(armed.size) {
                when (armed.size) {
                    // The status says it all.
                    0 -> onDismiss()
                    1 -> onDisarm(armed.single().number)
                }
            }
            if (armed.size > 1) {
                Question(stringResource(R.string.disarm), null, onDismiss) { Choice(armed, onDisarm) }
            }
        }
        is LaunchRequest.Arm -> {
            val ready = partitions.filter(Partition::canArm)
            val mode = stringResource(request.mode.title)
            when (ready.size) {
                0 -> Question(stringResource(R.string.failed_arm), null, onDismiss) {
                    Text(stringResource(R.string.arm_shortcut_unavailable))
                }
                1 -> Question(
                    stringResource(R.string.arm_shortcut_title, ready.single().name, mode),
                    { onArm(ready.single().number, request.mode) },
                    onDismiss,
                )
                else -> Question(stringResource(R.string.arm_shortcut_choose, mode), null, onDismiss) {
                    Choice(ready) { onArm(it, request.mode) }
                }
            }
        }
    }
}

/** @param onArm null if answering takes more than a yes. */
@Composable
private fun Question(
    title: String,
    onArm: (() -> Unit)?,
    onDismiss: () -> Unit,
    content: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            IgnoreObscuredTouches()
            if (onArm != null) {
                TextButton(onArm, Modifier.testTag("request.arm")) { Text(stringResource(R.string.arm)) }
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = { Text(title) },
        text = content,
    )
}

@Composable
private fun Choice(partitions: List<Partition>, onChoose: (Int) -> Unit) {
    Column {
        partitions.forEach {
            TextButton({ onChoose(it.number) }, Modifier.testTag("request.${it.number}")) { Text(it.name) }
        }
    }
}

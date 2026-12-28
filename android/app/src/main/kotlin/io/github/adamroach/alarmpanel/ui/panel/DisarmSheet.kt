package io.github.adamroach.alarmpanel.ui.panel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.panel.PanelCommand
import io.github.adamroach.alarmpanel.panel.PanelSnapshot
import io.github.adamroach.alarmpanel.ui.common.CodeEntry
import io.github.adamroach.alarmpanel.ui.common.IconText
import io.github.adamroach.alarmpanel.ui.common.Working
import io.github.adamroach.alarmpanel.ui.common.rememberCipherUnlocker
import io.github.adamroach.alarmpanel.ui.theme.Tone
import kotlinx.coroutines.launch

/** Asks for the access code, and disarms. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DisarmSheet(partition: Int, snapshot: PanelSnapshot, onDismiss: () -> Unit) {
    // Its own owner, so that the code is gone as soon as the sheet is.
    val viewModel: DisarmViewModel =
        viewModel(rememberViewModelStoreOwner(), factory = DisarmViewModel.factory(partition))
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val name = snapshot.state
        ?.partitions
        ?.find { it.number == partition }
        ?.name
        ?: stringResource(R.string.event_partition, partition)
    val title = stringResource(R.string.disarm_partition, name)
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()

    LaunchedEffect(uiState.isDone) {
        if (uiState.isDone) {
            sheetState.hide()
            onDismiss()
        }
    }
    LifecycleResumeEffect(viewModel) {
        val refreshing = scope.launch { viewModel.refresh() }
        onPauseOrDispose { refreshing.cancel() }
    }

    ModalBottomSheet(onDismiss, sheetState = sheetState) {
        IgnoreObscuredTouches()
        val canDisarm = snapshot.isCurrent && !uiState.isWorking
        val unlock = rememberCipherUnlocker(title, viewModel::submit)
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(
                    rememberScrollState(),
                ).padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                title,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            if (!snapshot.isCurrent) {
                IconText(stringResource(R.string.not_connected_to_panel), R.drawable.ic_wifi_off, Tone.Caution)
            }
            CodeEntry(
                uiState.code,
                viewModel::setCode,
                viewModel::submit,
                onUnlock = {
                    scope.launch { viewModel.unlockingCipher()?.let(unlock) }
                    Unit
                }.takeIf { uiState.canUnlock && canDisarm },
            )
            Button(
                viewModel::submit,
                Modifier
                    .widthIn(max = 280.dp)
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("disarm.submit"),
                enabled = canDisarm && PanelCommand.isValidCode(uiState.code),
            ) { Working(uiState.isWorking) { Text(stringResource(R.string.disarm)) } }
        }
    }
}

/** For windows apart from the activity's: keeps other apps from covering them to mislead a tap. */
@Composable
fun IgnoreObscuredTouches() {
    val view = LocalView.current
    SideEffect { view.rootView.filterTouchesWhenObscured = true }
}

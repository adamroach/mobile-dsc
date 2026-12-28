package io.github.adamroach.alarmpanel.ui.settings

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.panel.PanelCommand
import io.github.adamroach.alarmpanel.ui.common.CodeEntry
import io.github.adamroach.alarmpanel.ui.panel.IgnoreObscuredTouches

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RememberCodeSheet(onSave: (code: String) -> Unit, onDismiss: () -> Unit) {
    // Not saveable: a code is never written to saved state.
    var code by remember { mutableStateOf("") }
    val isValid = PanelCommand.isValidCode(code)
    ModalBottomSheet(
        onDismiss,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        IgnoreObscuredTouches()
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
                stringResource(R.string.settings_code_remember),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                stringResource(R.string.settings_code_enter),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            CodeEntry(code, { code = it }, { if (isValid) onSave(code) })
            Button(
                { onSave(code) },
                Modifier
                    .widthIn(max = 280.dp)
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("remember.save"),
                enabled = isValid,
            ) { Text(stringResource(R.string.save)) }
        }
    }
}

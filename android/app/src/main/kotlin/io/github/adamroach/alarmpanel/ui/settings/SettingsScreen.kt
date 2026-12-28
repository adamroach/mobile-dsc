package io.github.adamroach.alarmpanel.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.adamroach.alarmpanel.BuildConfig
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.data.CodeVault
import io.github.adamroach.alarmpanel.panel.Credentials
import io.github.adamroach.alarmpanel.panel.DemoPanelClient
import io.github.adamroach.alarmpanel.panel.DemoPanelClient.Happening
import io.github.adamroach.alarmpanel.panel.ServerConfiguration
import io.github.adamroach.alarmpanel.ui.BackButton
import io.github.adamroach.alarmpanel.ui.common.IconText
import io.github.adamroach.alarmpanel.ui.common.Labeled
import io.github.adamroach.alarmpanel.ui.common.Links
import io.github.adamroach.alarmpanel.ui.common.Section
import io.github.adamroach.alarmpanel.ui.common.rememberCipherUnlocker
import io.github.adamroach.alarmpanel.ui.common.scrollsWithin
import io.github.adamroach.alarmpanel.ui.theme.Tone
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onEditServer: () -> Unit,
    onOpenLicenses: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(viewModel) {
        val refreshing = scope.launch { viewModel.refresh() }
        onPauseOrDispose { refreshing.cancel() }
    }
    Scaffold(
        modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().testTag("settings.list").scrollsWithin(padding, rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = 640.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                uiState.configuration?.let { ServerSection(it, onEditServer, viewModel::signOut) }
                uiState.happenings?.let { DemoSection(it, viewModel::toggle, viewModel::signOut) }
                CodeSection(uiState.vault, uiState.couldNotSaveCode, viewModel)
                SoundsSection(uiState.playsSounds, viewModel::setPlaysSounds)
                Section(title = stringResource(R.string.settings_alerts)) {
                    IconText(stringResource(R.string.settings_alerts_help), R.drawable.ic_bell_off, Tone.Caution)
                }
                Section(title = stringResource(R.string.settings_privacy)) {
                    Text(stringResource(R.string.settings_privacy_help))
                    Link(R.string.settings_privacy_policy, Links.PRIVACY_POLICY)
                }
                AboutSection(uiState.firmware, onOpenLicenses)
            }
        }
    }
}

@Composable
private fun ServerSection(configuration: ServerConfiguration, onEdit: () -> Unit, onSignOut: () -> Unit) {
    var confirms by rememberSaveable { mutableStateOf(false) }
    Section(title = stringResource(R.string.settings_server)) {
        Labeled(stringResource(R.string.settings_address), configuration.address.toString())
        Labeled(stringResource(R.string.settings_sign_in), stringResource(configuration.credentials.kind))
        Action(R.string.settings_change_server, onEdit, "settings.editServer")
        Action(
            R.string.settings_sign_out,
            { confirms = true },
            "settings.signOut",
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (confirms) {
        AlertDialog(
            onDismissRequest = { confirms = false },
            confirmButton = {
                TextButton(onSignOut, Modifier.testTag("settings.confirmSignOut")) {
                    Text(stringResource(R.string.settings_sign_out), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton({ confirms = false }) { Text(stringResource(R.string.cancel)) } },
            title = { Text(stringResource(R.string.settings_sign_out_title)) },
            text = { Text(stringResource(R.string.settings_sign_out_message)) },
        )
    }
}

private val Credentials.kind: Int
    get() = when {
        token != null && basic != null -> R.string.settings_sign_in_both
        token != null -> R.string.settings_sign_in_token
        basic != null -> R.string.settings_sign_in_basic
        else -> R.string.settings_sign_in_none
    }

/** Things to make happen in the demo. */
@Composable
private fun DemoSection(happenings: Set<Happening>, onToggle: (Happening) -> Unit, onLeave: () -> Unit) {
    Section(title = stringResource(R.string.settings_demo)) {
        Toggle(
            R.string.settings_demo_door,
            Happening.BackDoor in happenings,
            { onToggle(Happening.BackDoor) },
            "settings.demoDoor",
        )
        Toggle(
            R.string.settings_demo_power,
            Happening.PowerFailure in happenings,
            { onToggle(Happening.PowerFailure) },
            "settings.demoPower",
        )
        Help(stringResource(R.string.settings_demo_help, DemoPanelClient.ACCESS_CODE))
        Action(R.string.settings_demo_leave, onLeave, "settings.leaveDemo")
    }
}

/** Remembering the access code, for disarming with a fingerprint or face. */
@Composable
private fun CodeSection(status: CodeVault.Status, couldNotSave: Boolean, viewModel: SettingsViewModel) {
    var asksForCode by remember { mutableStateOf(false) }
    // Kept only until the prompt is answered.
    var entered by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val unlock = rememberCipherUnlocker(stringResource(R.string.biometric_save)) { cipher ->
        viewModel.rememberCode(entered, cipher)
        entered = ""
    }
    Section(title = stringResource(R.string.settings_code)) {
        if (status.hasCode) {
            Action(
                R.string.settings_code_forget,
                viewModel::forgetCode,
                "settings.forgetCode",
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            Action(
                R.string.settings_code_remember,
                { asksForCode = true },
                "settings.rememberCode",
                isEnabled = status.canUseBiometrics,
            )
        }
        if (couldNotSave) {
            IconText(stringResource(R.string.settings_code_failed), R.drawable.ic_warning, Tone.Alarm)
        }
        Help(
            stringResource(
                if (status.canUseBiometrics) R.string.settings_code_help else R.string.settings_code_no_biometrics,
            ),
        )
    }
    if (asksForCode) {
        RememberCodeSheet(
            onSave = { code ->
                asksForCode = false
                entered = code
                scope.launch { viewModel.savingCipher()?.let(unlock) }
            },
            onDismiss = { asksForCode = false },
        )
    }
}

@Composable
private fun SoundsSection(isOn: Boolean, onChange: (Boolean) -> Unit) {
    Section(title = stringResource(R.string.settings_sounds)) {
        Toggle(R.string.settings_sounds_toggle, isOn, onChange, "settings.sounds")
        Help(stringResource(R.string.settings_sounds_help))
    }
}

@Composable
private fun AboutSection(firmware: String?, onOpenLicenses: () -> Unit) {
    Section(title = stringResource(R.string.settings_about)) {
        Labeled(
            stringResource(R.string.settings_version),
            "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        )
        firmware?.let { Labeled(stringResource(R.string.settings_firmware), it) }
        Link(R.string.settings_go_dsc, Links.GO_DSC)
        Action(R.string.settings_licenses, onOpenLicenses, "settings.licenses")
    }
}

@Composable
private fun Help(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Link(label: Int, url: String) {
    val uriHandler = LocalUriHandler.current
    Action(label, { uriHandler.openUri(url) }, "link")
}

@Composable
private fun Action(
    label: Int,
    onClick: () -> Unit,
    tag: String,
    isEnabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .clickable(isEnabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .testTag(tag),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            stringResource(label),
            color = if (isEnabled) color else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun Toggle(label: Int, isOn: Boolean, onChange: (Boolean) -> Unit, tag: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(isOn, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 48.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(isOn, onCheckedChange = null)
    }
}

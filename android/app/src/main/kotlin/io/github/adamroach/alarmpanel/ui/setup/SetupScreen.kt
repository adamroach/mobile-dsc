package io.github.adamroach.alarmpanel.ui.setup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.data.LocalNetwork
import io.github.adamroach.alarmpanel.ui.BackButton
import io.github.adamroach.alarmpanel.ui.common.IconText
import io.github.adamroach.alarmpanel.ui.common.Links
import io.github.adamroach.alarmpanel.ui.common.Working
import io.github.adamroach.alarmpanel.ui.common.scrollsWithin
import io.github.adamroach.alarmpanel.ui.common.text
import io.github.adamroach.alarmpanel.ui.openAppPermissions
import io.github.adamroach.alarmpanel.ui.theme.Tone

/** Asks for the server and how to sign in to it. */
@Composable
fun SetupScreen(modifier: Modifier = Modifier) {
    SetupScreen(viewModel(key = "setup", factory = SetupViewModel.factory(isEditing = false)), {}, modifier)
}

/** Changes the server, or how to sign in to it. */
@Composable
fun EditServerScreen(onDone: () -> Unit, modifier: Modifier = Modifier) {
    SetupScreen(viewModel(factory = SetupViewModel.factory(isEditing = true)), onDone, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SetupScreen(viewModel: SetupViewModel, onDone: () -> Unit, modifier: Modifier) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(uiState.isDone) { if (uiState.isDone) onDone() }
    if (uiState.explainsLocalNetwork) {
        LocalNetworkDialog(viewModel::localNetworkAnswered, viewModel::localNetworkDeclined)
    }
    Scaffold(
        modifier,
        topBar = {
            if (uiState.isEditing) {
                TopAppBar(
                    title = { Text(stringResource(R.string.setup_edit_title)) },
                    navigationIcon = { BackButton(onDone) },
                )
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .consumeWindowInsets(
                    padding,
                ).imePadding()
                .scrollsWithin(padding, rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = 560.dp).padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (!uiState.isEditing) Welcome()
                Address(viewModel, uiState)
                SignIn(viewModel, uiState)
                uiState.error?.let { Error(it) }
                Button(
                    onClick = viewModel::connect,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("setup.connect"),
                    enabled = !uiState.isWorking && viewModel.address.text.isNotBlank(),
                ) { Working(uiState.isWorking) { Text(stringResource(R.string.setup_connect)) } }
                if (!uiState.isEditing) Demo(viewModel::startDemo, isEnabled = !uiState.isWorking)
                PrivacyLink(Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

@Composable
private fun Welcome() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_shield),
            null,
            Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            stringResource(R.string.app_name),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineLarge,
        )
        Text(
            stringResource(R.string.setup_intro),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Address(viewModel: SetupViewModel, uiState: SetupUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            state = viewModel.address,
            modifier = Modifier.fillMaxWidth().testTag("setup.address"),
            enabled = !uiState.isWorking,
            label = { Text(stringResource(R.string.setup_address)) },
            placeholder = { Text(stringResource(R.string.setup_address_example)) },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
            ),
            onKeyboardAction = { viewModel.connect() },
            lineLimits = TextFieldLineLimits.SingleLine,
        )
        if (uiState.isEditing) Note(stringResource(R.string.setup_address_forgets_code))
        if (viewModel.sendsCleartext) {
            IconText(stringResource(R.string.setup_cleartext), R.drawable.ic_no_encryption, Tone.Caution)
        }
    }
}

@Composable
private fun SignIn(viewModel: SetupViewModel, uiState: SetupUiState) {
    val focusManager = LocalFocusManager.current
    Column {
        Text(
            stringResource(R.string.setup_sign_in),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Toggle(R.string.setup_uses_basic, uiState.usesBasic, viewModel::setUsesBasic, "setup.usesBasic")
        AnimatedVisibility(uiState.usesBasic) {
            Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    state = viewModel.username,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusFor(SetupField.Username, uiState.focus, viewModel::focusHandled)
                        .semantics { contentType = ContentType.Username }
                        .testTag("setup.username"),
                    enabled = !uiState.isWorking,
                    label = { Text(stringResource(R.string.setup_username)) },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Next,
                    ),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                Secret(
                    viewModel.password,
                    R.string.setup_password,
                    !uiState.isWorking,
                    viewModel::connect,
                    Modifier
                        .focusFor(SetupField.Password, uiState.focus, viewModel::focusHandled)
                        .semantics { contentType = ContentType.Password }
                        .testTag("setup.password"),
                )
            }
        }
        Toggle(R.string.setup_uses_token, uiState.usesToken, viewModel::setUsesToken, "setup.usesToken")
        AnimatedVisibility(uiState.usesToken) {
            Secret(
                viewModel.token,
                R.string.setup_token,
                !uiState.isWorking,
                viewModel::connect,
                Modifier.focusFor(SetupField.Token, uiState.focus, viewModel::focusHandled).testTag("setup.token"),
            )
        }
        Spacer(Modifier.height(8.dp))
        Note(stringResource(R.string.setup_sign_in_help))
    }
    // The keyboard would hide an error.
    LaunchedEffect(uiState.isWorking) { if (uiState.isWorking) focusManager.clearFocus() }
}

@Composable
private fun Secret(
    state: TextFieldState,
    label: Int,
    isEnabled: Boolean,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedSecureTextField(
        state = state,
        modifier = modifier.fillMaxWidth(),
        enabled = isEnabled,
        label = { Text(stringResource(label)) },
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Go,
        ),
        onKeyboardAction = { onSubmit() },
    )
}

@Composable
private fun Toggle(label: Int, isOn: Boolean, onChange: (Boolean) -> Unit, tag: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(isOn, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(isOn, onCheckedChange = null)
    }
}

/** Moves the focus here when it's asked for. */
@Composable
private fun Modifier.focusFor(field: SetupField, asked: SetupField?, onHandled: () -> Unit): Modifier {
    val requester = remember { FocusRequester() }
    LaunchedEffect(asked) {
        if (asked == field) {
            requester.requestFocus()
            onHandled()
        }
    }
    return focusRequester(requester)
}

@Composable
private fun Error(error: SetupError) {
    val context = LocalContext.current
    Column {
        IconText(
            when (error) {
                is SetupError.Text -> stringResource(error.id)
                is SetupError.Server -> context.text(error.error)
                SetupError.LocalNetwork -> stringResource(R.string.error_local_network)
            },
            R.drawable.ic_warning,
            Tone.Alarm,
            Modifier.semantics { liveRegion = LiveRegionMode.Assertive }.testTag("setup.error"),
        )
        if (error == SetupError.LocalNetwork) {
            TextButton(context::openAppPermissions, Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.open_permissions))
            }
        }
    }
}

@Composable
private fun Demo(onStart: () -> Unit, isEnabled: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
            onStart,
            Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("setup.demo"),
            enabled = isEnabled,
        ) { Text(stringResource(R.string.setup_demo)) }
        Note(stringResource(R.string.setup_demo_detail))
    }
}

@Composable
private fun PrivacyLink(modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    TextButton({ uriHandler.openUri(Links.PRIVACY_POLICY) }, modifier) {
        Text(stringResource(R.string.settings_privacy_policy))
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Says why Android is about to ask, as Google Play expects. */
@Composable
private fun LocalNetworkDialog(onAnswered: () -> Unit, onDeclined: () -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onAnswered() }
    AlertDialog(
        onDismissRequest = onDeclined,
        confirmButton = {
            TextButton({ launcher.launch(LocalNetwork.PERMISSION) }) {
                Text(stringResource(R.string.local_network_continue))
            }
        },
        dismissButton = { TextButton(onDeclined) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.local_network_title)) },
        text = { Text(stringResource(R.string.local_network_message)) },
    )
}

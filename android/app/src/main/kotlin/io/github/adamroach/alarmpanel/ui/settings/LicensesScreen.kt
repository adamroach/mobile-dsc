package io.github.adamroach.alarmpanel.ui.settings

import android.content.Context
import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.ui.BackButton
import io.github.adamroach.alarmpanel.ui.common.Section
import io.github.adamroach.alarmpanel.ui.common.scrollsWithin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The licenses of the libraries in the app, and what they apply to. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(
        modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_licenses)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().scrollsWithin(padding, rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Section(title = stringResource(R.string.licenses_apache_title)) {
                Text(stringResource(R.string.licenses_apache_used))
                LegalText(R.raw.license_apache)
            }
            Section(title = stringResource(R.string.licenses_protobuf_title)) { LegalText(R.raw.license_protobuf) }
            Section(title = stringResource(R.string.licenses_suffixes_title)) {
                Text(stringResource(R.string.licenses_suffixes))
            }
        }
    }
}

@Composable
private fun LegalText(
    @RawRes id: Int,
) {
    val context = LocalContext.current
    val text by produceState("", id) { value = withContext(Dispatchers.IO) { context.read(id) } }
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

/** Reads a text, joining the lines of each paragraph so that they wrap on any screen. */
private fun Context.read(
    @RawRes id: Int,
): String =
    resources
        .openRawResource(id)
        .bufferedReader()
        .use { it.readText() }
        .split(Regex("\\n\\s*\\n"))
        .joinToString("\n\n") { paragraph -> paragraph.trim().replace(Regex("\\s*\\n\\s*"), " ") }

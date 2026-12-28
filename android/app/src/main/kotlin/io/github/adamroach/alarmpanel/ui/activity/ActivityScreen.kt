package io.github.adamroach.alarmpanel.ui.activity

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.containerViewModelFactory
import io.github.adamroach.alarmpanel.data.SettingsStore
import io.github.adamroach.alarmpanel.panel.Activity
import io.github.adamroach.alarmpanel.ui.Connection
import io.github.adamroach.alarmpanel.ui.ConnectionActions
import io.github.adamroach.alarmpanel.ui.PanelScaffold
import io.github.adamroach.alarmpanel.ui.common.Choices
import io.github.adamroach.alarmpanel.ui.common.Message
import io.github.adamroach.alarmpanel.ui.common.clockTime
import io.github.adamroach.alarmpanel.ui.common.dayTitle
import io.github.adamroach.alarmpanel.ui.common.icon
import io.github.adamroach.alarmpanel.ui.common.text
import io.github.adamroach.alarmpanel.ui.common.timeOfDay
import io.github.adamroach.alarmpanel.ui.common.tone
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaInstant

class ActivityViewModel(private val settings: SettingsStore) : ViewModel() {
    val showsImportantOnly: StateFlow<Boolean> =
        settings.showsImportantOnly.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), false)

    fun setShowsImportantOnly(on: Boolean) {
        viewModelScope.launch { settings.setShowsImportantOnly(on) }
    }

    companion object {
        val Factory = containerViewModelFactory { ActivityViewModel(settings) }
    }
}

/** What has happened at the panel, newest first. */
@Composable
fun ActivityScreen(
    connection: Connection,
    actions: ConnectionActions,
    modifier: Modifier = Modifier,
    viewModel: ActivityViewModel = viewModel(factory = ActivityViewModel.Factory),
) {
    val importantOnly by viewModel.showsImportantOnly.collectAsStateWithLifecycle()
    val context = LocalContext.current
    PanelScaffold(stringResource(R.string.tab_activity), connection, actions, modifier) {
        Column {
            Choices(
                listOf(false to R.string.activity_all, true to R.string.activity_important),
                importantOnly,
                viewModel::setShowsImportantOnly,
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val activity = connection.snapshot.activity
            val days = remember(activity, importantOnly) { byDay(activity, importantOnly) }
            if (days.isEmpty()) {
                Message(
                    stringResource(R.string.activity_none),
                    R.drawable.ic_history,
                    detail = stringResource(R.string.activity_none_detail),
                )
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().testTag("activity"),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    days.forEach { (day, entries) ->
                        stickyHeader(key = "day $day") { DayHeader(context.dayTitle(day)) }
                        items(entries, key = Activity::toString) { ActivityRow(it) }
                    }
                }
            }
        }
    }
}

private fun byDay(activity: List<Activity>, importantOnly: Boolean): Map<LocalDate, List<Activity>> {
    val zone = ZoneId.systemDefault()
    return activity
        .filter { !importantOnly || it.severity != Activity.Severity.Info }
        .groupBy {
            it.time
                .toJavaInstant()
                .atZone(zone)
                .toLocalDate()
        }
}

@Composable
private fun DayHeader(title: String) {
    Surface(Modifier.fillMaxWidth()) {
        Text(
            title,
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

/** @param showsDate whether the time needs its day, where no heading says it. */
@Composable
fun ActivityRow(activity: Activity, modifier: Modifier = Modifier, showsDate: Boolean = false) {
    val context = LocalContext.current
    ListItem(
        modifier = modifier.semantics(mergeDescendants = true) {},
        supportingContent = {
            Text(if (showsDate) context.clockTime(activity.time) else context.timeOfDay(activity.time))
        },
        leadingContent = { Icon(painterResource(activity.icon), null, tint = activity.tone.color) },
    ) { Text(context.text(activity)) }
}

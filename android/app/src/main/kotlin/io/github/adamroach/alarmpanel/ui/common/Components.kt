package io.github.adamroach.alarmpanel.ui.common

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.adamroach.alarmpanel.ui.theme.Tone
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** The time, updated often enough for words like "5 minutes ago" to stay correct on screen. */
@Composable
fun rememberNow(): Instant {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(Clock.System.now(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = Clock.System.now()
                delay(20.seconds)
            }
        }
    }
    return now
}

/** Whether text is so large that things side by side belong below each other. */
val isTextLarge: Boolean
    @Composable get() = LocalConfiguration.current.fontScale >= 1.5f

/** A titled group of content on a scrolling screen. */
@Composable
fun Section(
    modifier: Modifier = Modifier,
    title: String? = null,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = border,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title != null) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

/** Text led by an icon in the color of what it means. */
@Composable
fun IconText(
    text: String,
    @DrawableRes icon: Int,
    tone: Tone,
    modifier: Modifier = Modifier,
) {
    Row(modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(icon), null, tint = tone.color)
        Text(text, Modifier.align(Alignment.CenterVertically))
    }
}

/** What to show when there is nothing to show. */
@Composable
fun Message(
    title: String,
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    detail: String? = null,
    actions: @Composable () -> Unit = {},
) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(painterResource(icon), null, Modifier.size(48.dp), tint = quiet)
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (detail != null) Text(detail, color = quiet, textAlign = TextAlign.Center)
        actions()
    }
}

/** A button's label, whose place a spinner takes while [isWorking], without changing its size. */
@Composable
fun Working(isWorking: Boolean, content: @Composable BoxScope.() -> Unit) {
    Box(contentAlignment = Alignment.Center) {
        Box(if (isWorking) Modifier.alpha(0f) else Modifier, content = content)
        if (isWorking) {
            CircularProgressIndicator(
                Modifier.size(20.dp).clearAndSetSemantics {},
                color = LocalContentColor.current,
                strokeWidth = 2.dp,
            )
        }
    }
}

/** One of a few choices, side by side. */
@Composable
fun <T> Choices(options: List<Pair<T, Int>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (option, label) ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                modifier = Modifier.testTag("choice.$option"),
            ) {
                Text(
                    stringResource(label),
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 10.sp,
                        maxFontSize = LocalTextStyle.current.fontSize,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A name and what it stands for, on one line if there is room. */
@Composable
fun Labeled(label: String, modifier: Modifier = Modifier, value: @Composable () -> Unit) {
    FlowRow(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, Modifier.padding(end = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        value()
    }
}

@Composable
fun Labeled(label: String, value: String, modifier: Modifier = Modifier) {
    Labeled(label, modifier) { Text(value) }
}

/** Keeps a scrolling screen clear of the bar above it, and lets it scroll under the one below. */
fun Modifier.scrollsWithin(padding: PaddingValues, state: ScrollState): Modifier =
    padding(top = padding.calculateTopPadding())
        .verticalScroll(state)
        .padding(bottom = padding.calculateBottomPadding())

/** A setting to turn on or off. */
@Composable
fun Toggle(
    @StringRes label: Int,
    isOn: Boolean,
    onChange: (Boolean) -> Unit,
    tag: String,
) {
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

package io.github.adamroach.alarmpanel.widget

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.adamroach.alarmpanel.MainActivity
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.container
import io.github.adamroach.alarmpanel.data.PanelStatus
import io.github.adamroach.alarmpanel.panel.Link
import io.github.adamroach.alarmpanel.panel.PanelState
import io.github.adamroach.alarmpanel.panel.Partition
import io.github.adamroach.alarmpanel.panel.Zone
import io.github.adamroach.alarmpanel.panel.isReachable
import io.github.adamroach.alarmpanel.ui.common.Appearance
import io.github.adamroach.alarmpanel.ui.common.appearance
import io.github.adamroach.alarmpanel.ui.common.clockTime
import io.github.adamroach.alarmpanel.ui.common.detail
import io.github.adamroach.alarmpanel.ui.common.isOld
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.time.Instant

/** Whether the system is armed, and what's open. It only shows; a tap opens the app. */
class StatusWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(LOW, SMALL, WIDE))

    override val previewSizeMode = SizeMode.Responsive(setOf(SMALL))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val widgets = context.container.widgets
        // A new widget has nothing to show yet.
        if (widgets.status.first() == null) widgets.refresh()
        val initial = widgets.status.first()
        provideContent {
            val status by widgets.status.collectAsState(initial)
            val now by widgets.drawnAt.collectAsState()
            GlanceTheme { status?.let { Content(it, now) } }
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val now = Clock.System.now()
        val home = Partition(1, "Home", status = Partition.Status.Ready, ready = true)
        val state = PanelState(now, Link(connected = true), listOf(Zone(1, "Front Door")), listOf(home))
        provideContent { GlanceTheme { Content(PanelStatus(now, state), now) } }
    }

    internal companion object {
        val LOW = DpSize(110.dp, 50.dp)
        val SMALL = DpSize(110.dp, 110.dp)
        val WIDE = DpSize(250.dp, 110.dp)
    }
}

@Composable
private fun Content(status: PanelStatus, now: Instant) {
    val size = LocalSize.current
    Row(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(android.R.dimen.system_app_widget_background_radius)
            .clickable(actionStartActivity<MainActivity>())
            .padding(if (size.height < StatusWidget.SMALL.height) 12.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (size.height < StatusWidget.SMALL.height) {
            StatusIcon(status.appearance(now), 28)
            Spacer(GlanceModifier.width(8.dp))
            Column {
                Title(status, now)
                AsOf(status)
            }
        } else {
            Summary(status, now, GlanceModifier.defaultWeight())
            val partitions = status.state
                ?.takeIf { it.isReachable && !status.isOld(now) }
                ?.partitions
                .orEmpty()
            if (size.width >= StatusWidget.WIDE.width && partitions.size > 1) {
                Spacer(GlanceModifier.width(16.dp))
                Partitions(partitions.take(MAX_PARTITIONS), GlanceModifier.defaultWeight())
            }
        }
    }
}

private const val MAX_PARTITIONS = 3

@Composable
private fun Summary(status: PanelStatus, now: Instant, modifier: GlanceModifier) {
    Column(modifier.fillMaxHeight()) {
        StatusIcon(status.appearance(now), 36)
        Spacer(GlanceModifier.defaultWeight())
        Title(status, now)
        Text(LocalContext.current.detail(status, now), style = quiet(12), maxLines = 2)
        AsOf(status)
    }
}

@Composable
private fun Partitions(partitions: List<Partition>, modifier: GlanceModifier) {
    Column(modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
        partitions.forEachIndexed { i, partition ->
            if (i > 0) Spacer(GlanceModifier.height(8.dp))
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StatusIcon(partition.appearance, 22)
                Spacer(GlanceModifier.width(8.dp))
                Column {
                    Text(partition.name, style = strong(13), maxLines = 1)
                    Text(string(partition.appearance.title), style = quiet(12), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun StatusIcon(look: Appearance, size: Int) {
    Image(
        ImageProvider(look.icon),
        contentDescription = null,
        GlanceModifier.size(size.dp),
        colorFilter = ColorFilter.tint(ColorProvider(look.tone.light, look.tone.dark)),
    )
}

@Composable
private fun Title(status: PanelStatus, now: Instant) {
    Text(string(status.appearance(now).title), style = strong(16), maxLines = 2)
}

/** Widgets are never live, so say when this was true. */
@Composable
private fun AsOf(status: PanelStatus) {
    val context = LocalContext.current
    Text(context.getString(R.string.widget_as_of, context.clockTime(status.asOf)), style = quiet(11), maxLines = 1)
}

@Composable
private fun string(
    @StringRes id: Int,
): String = LocalContext.current.getString(id)

@Composable
private fun strong(size: Int) =
    TextStyle(GlanceTheme.colors.onSurface, fontSize = size.sp, fontWeight = FontWeight.Bold)

@Composable
private fun quiet(size: Int) = TextStyle(GlanceTheme.colors.onSurfaceVariant, fontSize = size.sp)

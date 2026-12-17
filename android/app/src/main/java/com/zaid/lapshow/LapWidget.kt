package com.zaid.lapshow

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider

private val Bg = Color(0xFF0B0E12)
private val Bright = Color(0xFFE8EDF2)
private val Mid = Color(0xFF8A98A5)
private val Faint = Color(0xFF55636E)
private val Live = Color(0xFF46D39A)
private val Warn = Color(0xFFE8B931)
private val Hot = Color(0xFFE8604C)

/**
 * One widget, four shapes. The layout is chosen from the box the launcher actually
 * gives us rather than from which provider was placed, so a resize re-flows properly.
 */
abstract class LapWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val status = StatusStore.cached(context)
        provideContent { GlanceTheme { Body(status) } }
    }

    companion object {
        /** Glance keys instances by widget class, so each one has to be refreshed itself. */
        val all: List<LapWidget> get() = listOf(LapWidget4x2(), LapWidget4x1(), LapWidget2x2(), LapWidget2x1())
    }
}

// Four entries in the picker, so a size can be placed directly instead of resized into.
// They render the same thing — the layout follows the box, not the provider.
class LapWidget4x2 : LapWidget()
class LapWidget4x1 : LapWidget()
class LapWidget2x2 : LapWidget()
class LapWidget2x1 : LapWidget()

abstract class LapWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
    }
}

class LapWidget4x2Receiver : LapWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LapWidget4x2()
}

class LapWidget4x1Receiver : LapWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LapWidget4x1()
}

class LapWidget2x2Receiver : LapWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LapWidget2x2()
}

class LapWidget2x1Receiver : LapWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LapWidget2x1()
}

@Composable
private fun Body(s: Status?) {
    val size = LocalSize.current
    val wide = size.width >= 200.dp
    val tall = size.height >= 100.dp
    val pad = if (tall) 14.dp else 10.dp

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(Bg)
            .cornerRadius(20.dp)
            .padding(horizontal = if (wide) 16.dp else 13.dp, vertical = pad)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        when {
            wide && tall -> Full(s)
            wide -> WideRow(s)
            tall -> Square(s)
            else -> Tiny(s)
        }
    }
}

/** 4x2 — everything. */
@Composable
private fun ColumnScope.Full(s: Status?) {
    Header(s, showAgo = true)
    if (s == null) {
        Spacer(GlanceModifier.height(8.dp))
        Hint()
        return
    }
    Spacer(GlanceModifier.defaultWeight())
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        Stat("BATT", s.battPct?.let { "$it%" } ?: "—", battColor(s), 21.sp)
        Spacer(GlanceModifier.width(16.dp))
        Stat("CPU", s.cpuLoad?.let { "${it.toInt()}%" } ?: "—", heat(s.cpuLoad?.toInt()), 21.sp)
        Spacer(GlanceModifier.width(16.dp))
        Stat("RAM", s.ramPct?.let { "$it%" } ?: "—", heat(s.ramPct), 21.sp)
    }
    Spacer(GlanceModifier.defaultWeight())
    Text(
        footer(s),
        style = TextStyle(color = ColorProvider(Mid), fontSize = 12.sp),
        maxLines = 1,
    )
}

/** 4x1 — one line: who, then the three numbers. */
@Composable
private fun WideRow(s: Status?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
        Dot(s)
        Spacer(GlanceModifier.width(7.dp))
        Text(
            s?.host ?: "lapshow",
            style = TextStyle(color = ColorProvider(Bright), fontSize = 14.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
        Spacer(GlanceModifier.defaultWeight())
        if (s == null) {
            Text("tap to set up", style = TextStyle(color = ColorProvider(Mid), fontSize = 12.sp))
        } else {
            Inline("BATT", s.battPct?.let { "$it%" } ?: "—", battColor(s))
            Spacer(GlanceModifier.width(13.dp))
            Inline("CPU", s.cpuLoad?.let { "${it.toInt()}%" } ?: "—", heat(s.cpuLoad?.toInt()))
            Spacer(GlanceModifier.width(13.dp))
            Inline("RAM", s.ramPct?.let { "$it%" } ?: "—", heat(s.ramPct))
        }
    }
}

/** 2x2 — battery as the headline, the rest underneath. */
@Composable
private fun ColumnScope.Square(s: Status?) {
    Header(s, showAgo = false)
    if (s == null) {
        Spacer(GlanceModifier.height(8.dp))
        Hint()
        return
    }
    Spacer(GlanceModifier.defaultWeight())
    Text(
        s.battPct?.let { "$it%" } ?: "—",
        style = TextStyle(color = ColorProvider(battColor(s)), fontSize = 32.sp, fontWeight = FontWeight.Medium),
    )
    Spacer(GlanceModifier.defaultWeight())
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        Inline("CPU", s.cpuLoad?.let { "${it.toInt()}%" } ?: "—", heat(s.cpuLoad?.toInt()))
        Spacer(GlanceModifier.width(14.dp))
        Inline("RAM", s.ramPct?.let { "$it%" } ?: "—", heat(s.ramPct))
    }
    Spacer(GlanceModifier.height(4.dp))
    Text(ago(s.at), style = TextStyle(color = ColorProvider(Faint), fontSize = 11.sp), maxLines = 1)
}

/** 2x1 — the smallest useful thing: is it alive, and what's the battery. */
@Composable
private fun Tiny(s: Status?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
        Dot(s)
        Spacer(GlanceModifier.width(7.dp))
        Text(
            s?.battPct?.let { "$it%" } ?: "—",
            style = TextStyle(
                color = ColorProvider(s?.let { battColor(it) } ?: Mid),
                fontSize = 22.sp, fontWeight = FontWeight.Medium,
            ),
        )
        Spacer(GlanceModifier.defaultWeight())
        Column(horizontalAlignment = Alignment.End) {
            Text(
                s?.cpuLoad?.let { "cpu ${it.toInt()}%" } ?: "",
                style = TextStyle(color = ColorProvider(Mid), fontSize = 11.sp), maxLines = 1,
            )
            Text(
                s?.ramPct?.let { "ram $it%" } ?: "tap to set up",
                style = TextStyle(color = ColorProvider(Mid), fontSize = 11.sp), maxLines = 1,
            )
        }
    }
}

// ------------------------------------------------------------------- pieces

@Composable
private fun Header(s: Status?, showAgo: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
        Dot(s)
        Spacer(GlanceModifier.width(7.dp))
        Text(
            s?.host ?: "lapshow",
            style = TextStyle(color = ColorProvider(Bright), fontSize = 15.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
        if (showAgo) {
            Spacer(GlanceModifier.defaultWeight())
            Text(
                s?.let { ago(it.at) } ?: "—",
                style = TextStyle(color = ColorProvider(Faint), fontSize = 11.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Hint() {
    Text("Open to connect", style = TextStyle(color = ColorProvider(Mid), fontSize = 13.sp))
}

@Composable
private fun Dot(s: Status?) {
    // Glance has no plain dot, so a tiny rounded, filled spacer stands in for one.
    Spacer(
        GlanceModifier.size(7.dp)
            .background(if (s?.isAwake() == true) Live else Faint)
            .cornerRadius(4.dp),
    )
}

@Composable
private fun Stat(label: String, value: String, color: Color, size: androidx.compose.ui.unit.TextUnit) {
    Column {
        Text(label, style = TextStyle(color = ColorProvider(Faint), fontSize = 10.sp))
        Spacer(GlanceModifier.height(2.dp))
        Text(value, style = TextStyle(color = ColorProvider(color), fontSize = size, fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun Inline(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.End) {
        Text(label, style = TextStyle(color = ColorProvider(Faint), fontSize = 9.sp))
        Text(value, style = TextStyle(color = ColorProvider(color), fontSize = 15.sp, fontWeight = FontWeight.Medium))
    }
}

private fun footer(s: Status): String = listOfNotNull(
    s.diskFreeGb?.let { "${it.toInt()} GB free" },
    "up ${uptime(s.uptimeSec)}",
    s.tempC?.let { "${it.toInt()}°C" },
).joinToString("  ·  ")

private fun heat(pct: Int?): Color = when {
    pct == null -> Mid
    pct >= 90 -> Hot
    pct >= 75 -> Warn
    else -> Bright
}

private fun battColor(s: Status): Color {
    val pct = s.battPct ?: return Mid
    return when {
        s.battOnAc -> Live
        pct <= 15 -> Hot
        pct <= 30 -> Warn
        else -> Bright
    }
}

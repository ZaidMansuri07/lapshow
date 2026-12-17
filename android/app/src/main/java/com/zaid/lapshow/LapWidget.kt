package com.zaid.lapshow

import android.content.Context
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
private val Hair = Color(0xFF1B232C)
private val Bright = Color(0xFFE8EDF2)
private val Mid = Color(0xFF8A98A5)
private val Faint = Color(0xFF55636E)
private val Live = Color(0xFF46D39A)
private val Warn = Color(0xFFE8B931)
private val Hot = Color(0xFFE8604C)

class LapWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val status = StatusStore.cached(context)
        provideContent { GlanceTheme { Body(status) } }
    }
}

class LapWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LapWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
    }
}

@androidx.compose.runtime.Composable
private fun Body(s: Status?) {
    val tall = LocalSize.current.height >= 110.dp

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(Bg)
            .cornerRadius(20.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
            Box(if (s?.isAwake() == true) Live else Faint)
            Spacer(GlanceModifier.width(7.dp))
            Text(
                s?.host ?: "lapshow",
                style = TextStyle(color = ColorProvider(Bright), fontSize = 15.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Spacer(GlanceModifier.defaultWeight())
            Text(
                s?.let { ago(it.at) } ?: "—",
                style = TextStyle(color = ColorProvider(Faint), fontSize = 11.sp),
                maxLines = 1,
            )
        }

        if (s == null) {
            Spacer(GlanceModifier.height(10.dp))
            Text(
                "Open to connect",
                style = TextStyle(color = ColorProvider(Mid), fontSize = 13.sp),
            )
            return@Column
        }

        Spacer(GlanceModifier.height(if (tall) 12.dp else 8.dp))

        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Stat("BATT", s.battPct?.let { "$it%" } ?: "—", battColor(s))
            Spacer(GlanceModifier.width(14.dp))
            Stat("CPU", s.cpuLoad?.let { "${it.toInt()}%" } ?: "—", heat(s.cpuLoad?.toInt()))
            Spacer(GlanceModifier.width(14.dp))
            Stat("RAM", s.ramPct?.let { "$it%" } ?: "—", heat(s.ramPct))
        }

        if (tall) {
            Spacer(GlanceModifier.height(12.dp))
            Text(
                listOfNotNull(
                    s.diskFreeGb?.let { "${it.toInt()} GB free" },
                    "up ${uptime(s.uptimeSec)}",
                    s.tempC?.let { "${it.toInt()}°C" },
                ).joinToString("  ·  "),
                style = TextStyle(color = ColorProvider(Mid), fontSize = 12.sp),
                maxLines = 1,
            )
        }
    }
}

@androidx.compose.runtime.Composable
private fun Stat(label: String, value: String, color: Color) {
    Column {
        Text(label, style = TextStyle(color = ColorProvider(Faint), fontSize = 10.sp))
        Spacer(GlanceModifier.height(2.dp))
        Text(
            value,
            style = TextStyle(color = ColorProvider(color), fontSize = 19.sp, fontWeight = FontWeight.Medium),
        )
    }
}

@androidx.compose.runtime.Composable
private fun Box(color: Color) {
    // Glance has no plain dot, so a tiny rounded, filled spacer stands in for one.
    Spacer(GlanceModifier.size(7.dp).background(color).cornerRadius(4.dp))
}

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

package com.zaid.lapshow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF0B0E12)
private val Hair = Color(0xFF1B232C)
private val Bright = Color(0xFFE8EDF2)
private val Mid = Color(0xFF8A98A5)
private val Faint = Color(0xFF55636E)
private val Live = Color(0xFF46D39A)
private val Warn = Color(0xFFE8B931)
private val Hot = Color(0xFFE8604C)

/** Green while there's headroom, amber when it's tight, red when it isn't. */
private fun heat(pct: Int?): Color = when {
    pct == null -> Mid
    pct >= 90 -> Hot
    pct >= 75 -> Warn
    else -> Live
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        RefreshWorker.schedule(this)
        setContent { App() }
    }
}

@Composable
private fun App() {
    val ctx = LocalContext.current
    // Setup is shown only when there is nothing to read, or when asked for explicitly —
    // a baked-in id means a fresh install lands straight on the dashboard.
    var showSetup by remember { mutableStateOf(StatusStore.gistId(ctx) == null) }

    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Bg)) {
        Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
            if (showSetup) {
                Setup(
                    canCancel = StatusStore.gistId(ctx) != null,
                    onDone = { showSetup = false },
                )
            } else {
                Dashboard(onChangeSource = { showSetup = true })
            }
        }
    }
}

// ----------------------------------------------------------------- first run

@Composable
private fun Setup(canCancel: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var id by remember { mutableStateOf(StatusStore.gistId(ctx).orEmpty()) }
    var token by remember { mutableStateOf(StatusStore.token(ctx).orEmpty()) }

    // Easy mistake, and GitHub's only answer to it is a bare 401 much later.
    val looksLikeGistId = token.trim().matches(Regex("[0-9a-fA-F]{20,}"))
    val tokenLooksWrong = token.isNotBlank() &&
        !token.trim().startsWith("ghp_") && !token.trim().startsWith("github_pat_")

    val field = androidx.compose.ui.text.TextStyle(
        fontFamily = FontFamily.Monospace, fontSize = 15.sp, color = Bright,
    )
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Live,
        unfocusedBorderColor = Hair,
        focusedLabelColor = Live,
        unfocusedLabelColor = Faint,
        cursorColor = Live,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("lapshow", color = Bright, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Text(
            "Paste the gist id the agent printed when you set it up on the laptop.",
            color = Mid, fontSize = 15.sp, lineHeight = 22.sp,
        )
        Spacer(Modifier.height(26.dp))

        OutlinedTextField(
            value = id,
            onValueChange = { id = it },
            singleLine = true,
            label = { Text("gist id") },
            textStyle = field,
            colors = colors,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(22.dp))
        Text("TO END PROCESSES", color = Faint, fontSize = 11.sp, letterSpacing = 1.6.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "Optional. A GitHub token with only the \"gist\" scope lets the app write " +
                "commands the laptop picks up. Leave it empty and lapshow stays read-only.",
            color = Mid, fontSize = 13.sp, lineHeight = 19.sp,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            singleLine = true,
            label = { Text("github token") },
            textStyle = field,
            colors = colors,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            isError = tokenLooksWrong,
            supportingText = if (tokenLooksWrong) {
                {
                    Text(
                        if (looksLikeGistId) "That's a gist id, not a token. A token starts with ghp_."
                        else "A GitHub token starts with ghp_ or github_pat_.",
                        color = Hot, fontSize = 12.sp,
                    )
                }
            } else null,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(22.dp))
        Button(
            onClick = {
                val clean = id.trim().substringAfterLast('/')
                if (clean.isNotEmpty()) {
                    if (clean != StatusStore.gistId(ctx)) StatusStore.setGistId(ctx, clean)
                    StatusStore.setToken(ctx, token)
                    onDone()
                }
            },
            enabled = id.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = Live, contentColor = Bg),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Save", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }

        if (canCancel) {
            TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel", color = Faint, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}

// ---------------------------------------------------------------- dashboard

@Composable
private fun Dashboard(onChangeSource: () -> Unit) {
    val ctx = LocalContext.current
    var status by remember { mutableStateOf(StatusStore.cached(ctx)) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(status == null) }
    var tick by remember { mutableIntStateOf(0) }

    val canControl = remember { StatusStore.canControl(ctx) }
    var pending by remember { mutableStateOf<Proc?>(null) }
    var awaiting by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var noteOk by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // A plain re-read only gets whatever the laptop last pushed, up to a minute old.
    // With a token we ask it for a reading now and wait for one newer than we hold.
    val refresh: () -> Unit = refresh@{
        if (refreshing) return@refresh
        refreshing = true
        scope.launch {
            val before = status?.at ?: 0L
            if (canControl) withContext(Dispatchers.IO) { StatusStore.requestRefresh(ctx) }
            var tries = 0
            while (tries < 12) {
                withContext(Dispatchers.IO) { StatusStore.fetch(ctx) }
                    .onSuccess { status = it; error = null }
                if ((status?.at ?: 0L) > before) break
                if (!canControl) break
                delay(1_200)
                tries++
            }
            refreshing = false
        }
    }

    val setFan: (String) -> Unit = { mode ->
        note = if (mode == "max") "Setting fans to max…" else "Setting fans to auto…"
        noteOk = true
        scope.launch {
            withContext(Dispatchers.IO) { StatusStore.sendFanMode(ctx, mode) }
                .onSuccess { id -> awaiting = id }
                .onFailure { note = it.message ?: "Could not send the command"; noteOk = false }
        }
    }

    val lock: () -> Unit = {
        note = "Locking…"
        noteOk = true
        scope.launch {
            withContext(Dispatchers.IO) { StatusStore.sendLock(ctx) }
                .onSuccess { id ->
                    awaiting = id
                    note = "Asked the laptop to lock…"
                    noteOk = true
                }
                .onFailure { note = it.message ?: "Could not send the command"; noteOk = false }
        }
    }

    // Poll while the screen is open. The raw gist URL has no rate limit, so this is cheap.
    LaunchedEffect(Unit) {
        while (true) {
            loading = status == null
            val result = withContext(Dispatchers.IO) { StatusStore.fetch(ctx) }
            result.onSuccess { s ->
                status = s
                error = null
                // The laptop reports the outcome of a command in the next reading.
                s.lastCommand?.let { c ->
                    if (c.id == awaiting) {
                        note = c.message
                        noteOk = c.ok
                        awaiting = null
                    }
                }
            }.onFailure { if (status == null) error = it.message ?: "Could not reach the gist" }
            loading = false
            // While a command is in flight, check back faster than the usual cadence.
            val waits = if (awaiting != null) 3 else 10
            repeat(waits) { delay(1_000); tick++ }
        }
    }

    pending?.let { proc ->
        AlertDialog(
            onDismissRequest = { pending = null },
            containerColor = Color(0xFF131A21),
            title = { Text("End ${proc.name}?", color = Bright, fontSize = 18.sp) },
            text = {
                Text(
                    "This force-ends pid ${proc.pid} on ${status?.host ?: "the laptop"}. " +
                        "Anything unsaved in it is lost.",
                    color = Mid, fontSize = 14.sp, lineHeight = 20.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    note = "Sending…"
                    noteOk = true
                    scope.launch {
                        val sent = withContext(Dispatchers.IO) { StatusStore.sendKill(ctx, proc) }
                        sent.onSuccess { id ->
                            awaiting = id
                            note = "Asked the laptop to end ${proc.name}…"
                            noteOk = true
                        }.onFailure {
                            note = it.message ?: "Could not send the command"
                            noteOk = false
                        }
                    }
                }) { Text("End it", color = Hot, fontSize = 15.sp) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text("Cancel", color = Mid, fontSize = 15.sp) }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp),
    ) {
        val s = status
        Header(s, loading, tick, refreshing, refresh, canControl, lock, onChangeSource)

        if (s == null) {
            Spacer(Modifier.height(60.dp))
            Text(
                error ?: "Waiting for the first reading…",
                color = if (error != null) Hot else Mid,
                fontSize = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            return@Column
        }

        Spacer(Modifier.height(26.dp))
        Battery(s)
        Spacer(Modifier.height(24.dp))

        Meter("CPU", s.cpuLoad?.let { "${it.toInt()}%" } ?: "—", s.cpuLoad?.toInt())
        s.cores?.let { Caption("$it cores" + (s.tempC?.let { t -> " · ${t.toInt()}°C" } ?: "")) }
        Spacer(Modifier.height(18.dp))

        Meter(
            "Memory",
            if (s.ramUsedGb != null && s.ramTotalGb != null) "${s.ramUsedGb} / ${s.ramTotalGb} GB" else "—",
            s.ramPct,
        )
        Spacer(Modifier.height(18.dp))

        Meter("Disk", s.diskFreeGb?.let { "$it GB free" } ?: "—", s.diskPct)
        s.diskTotalGb?.let { Caption("of $it GB total") }

        if (s.tempC != null || s.gpuTempC != null) {
            Spacer(Modifier.height(28.dp))
            HorizontalDivider(color = Hair)
            Spacer(Modifier.height(20.dp))
            Text("TEMPERATURE", color = Faint, fontSize = 11.sp, letterSpacing = 1.6.sp)
            Spacer(Modifier.height(12.dp))
            s.tempC?.let { Temp("CPU", it, null) }
            s.gpuTempC?.let {
                Spacer(Modifier.height(16.dp))
                Temp(
                    "GPU", it,
                    listOfNotNull(
                        s.gpuUtilPct?.let { u -> "$u%" },
                        s.gpuWatts?.let { w -> "$w W" },
                    ).joinToString(" · ").ifEmpty { null },
                )
            }
        }

        s.fans?.let { f ->
            Spacer(Modifier.height(26.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("FANS", color = Faint, fontSize = 11.sp, letterSpacing = 1.6.sp)
                Spacer(Modifier.weight(1f))
                if (canControl) {
                    FanChip("Auto", !f.isMax) { setFan("auto") }
                    Spacer(Modifier.width(8.dp))
                    FanChip("Max", f.isMax) { setFan("max") }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row {
                Text("CPU", color = Mid, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text(
                    listOfNotNull(
                        f.cpuRpm?.let { "$it rpm" },
                        f.cpuDutyPct?.let { "$it%" },
                    ).joinToString(" · ").ifEmpty { "—" },
                    color = Bright, fontSize = 15.sp, fontFamily = FontFamily.Monospace,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row {
                Text("GPU", color = Mid, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text(
                    f.gpuRpm?.let { "$it rpm" } ?: "—",
                    color = Bright, fontSize = 15.sp, fontFamily = FontFamily.Monospace,
                )
            }
            f.powerMode?.let { Caption("power mode: $it") }
            if (!canControl) Caption("add a token to change fan mode")
        }

        Spacer(Modifier.height(28.dp))
        HorizontalDivider(color = Hair)
        Spacer(Modifier.height(20.dp))

        Meta("Uptime", uptime(s.uptimeSec))
        s.netIface?.let { Meta("Network", listOfNotNull(it, s.netIp).joinToString(" · ")) }
        s.gpu?.let { Meta("GPU", it) }
        if (s.platform.isNotEmpty()) Meta("System", s.platform)

        if (s.topProcesses.isNotEmpty()) {
            Spacer(Modifier.height(26.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("HEAVIEST", color = Faint, fontSize = 11.sp, letterSpacing = 1.6.sp)
                Spacer(Modifier.weight(1f))
                if (!canControl) {
                    Text("read-only", color = Faint, fontSize = 11.sp)
                }
                Spin(refreshing, refresh, size = 17)
            }
            Spacer(Modifier.height(4.dp))
            s.topProcesses.forEach { p ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                ) {
                    Text(
                        p.name, color = Mid, fontSize = 14.sp, maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Text("${p.mb} MB", color = Bright, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
                    if (canControl && p.pid > 0) {
                        Spacer(Modifier.width(6.dp))
                        TextButton(
                            onClick = { pending = p },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(30.dp),
                        ) { Text("End", color = Hot, fontSize = 13.sp) }
                    }
                }
            }
            if (!canControl) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Add a GitHub token under Change to end processes from here.",
                    color = Faint, fontSize = 12.sp, lineHeight = 17.sp,
                )
            }
        }

        note?.let {
            Spacer(Modifier.height(20.dp))
            Text(it, color = if (noteOk) Live else Hot, fontSize = 13.sp, lineHeight = 18.sp)
        }

        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun Header(
    s: Status?,
    loading: Boolean,
    @Suppress("UNUSED_PARAMETER") tick: Int,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    canControl: Boolean,
    onLock: () -> Unit,
    onChangeSource: () -> Unit,
) {
    val awake = s?.isAwake() == true
    val dot by animateColorAsState(if (awake) Live else Faint, label = "dot")

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                s?.host ?: "lapshow",
                color = Bright, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            )
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(dot))
                Spacer(Modifier.width(7.dp))
                Text(
                    when {
                        s == null && loading -> "connecting…"
                        s == null -> "no reading yet"
                        awake && s.locked -> "locked · ${ago(s.at)}"
                        awake -> "awake · ${ago(s.at)}"
                        else -> "asleep · last seen ${ago(s.at)}"
                    },
                    color = Mid, fontSize = 13.sp,
                )
            }
        }
        if (canControl && s != null) LockButton(s.locked, onLock)
        Spin(refreshing, onRefresh)
        TextButton(onClick = onChangeSource) { Text("Change", color = Faint, fontSize = 13.sp) }
    }
}

/**
 * Locks the laptop. Green and inert once it's locked — there is no unlock,
 * because Windows won't give a session back without the password.
 */
@Composable
private fun LockButton(locked: Boolean, onLock: () -> Unit) {
    IconButton(onClick = onLock, enabled = !locked, modifier = Modifier.size(38.dp)) {
        Icon(
            Icons.Rounded.Lock,
            contentDescription = if (locked) "Laptop is locked" else "Lock the laptop",
            tint = if (locked) Live else Mid,
            modifier = Modifier.size(19.dp),
        )
    }
}

/** The round arrow. It turns while a reading is on its way. */
@Composable
private fun Spin(spinning: Boolean, onClick: () -> Unit, size: Int = 20) {
    val transition = rememberInfiniteTransition(label = "spin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing)),
        label = "angle",
    )
    IconButton(onClick = onClick, enabled = !spinning, modifier = Modifier.size((size + 18).dp)) {
        Icon(
            Icons.Rounded.Refresh,
            contentDescription = "Refresh",
            tint = if (spinning) Live else Mid,
            modifier = Modifier.size(size.dp).rotate(if (spinning) angle else 0f),
        )
    }
}

@Composable
private fun Battery(s: Status) {
    val pct = s.battPct
    if (pct == null) {
        Meta("Battery", "none reported")
        return
    }
    // Low battery is the alarming end here, unlike the usage meters.
    val color = when {
        s.battOnAc -> Live
        pct <= 15 -> Hot
        pct <= 30 -> Warn
        else -> Bright
    }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            "$pct",
            color = color, fontSize = 64.sp, fontWeight = FontWeight.Light,
            fontFamily = FontFamily.Monospace,
        )
        Text("%", color = color, fontSize = 24.sp, modifier = Modifier.padding(bottom = 10.dp))
        Spacer(Modifier.weight(1f))
        Text(
            when {
                s.battCharging -> "charging"
                s.battOnAc -> "on AC"
                s.battMinutesLeft != null -> "${uptime(s.battMinutesLeft * 60L)} left"
                else -> "on battery"
            },
            color = Mid, fontSize = 14.sp, modifier = Modifier.padding(bottom = 12.dp),
        )
    }
    Spacer(Modifier.height(10.dp))
    Bar(pct, color)
}

/** A temperature with its own scale: 100 °C is the top of the bar, not 100%. */
@Composable
private fun Temp(label: String, celsius: Double, extra: String?) {
    val c = celsius.toInt()
    val color = when {
        c >= 90 -> Hot
        c >= 75 -> Warn
        else -> Live
    }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(label, color = Mid, fontSize = 15.sp, modifier = Modifier.weight(1f))
        extra?.let {
            Text(it, color = Faint, fontSize = 13.sp, modifier = Modifier.padding(end = 10.dp))
        }
        Text("$c°C", color = color, fontSize = 17.sp, fontFamily = FontFamily.Monospace)
    }
    Spacer(Modifier.height(8.dp))
    Bar(c.coerceIn(0, 100), color)
}

/** Auto / Max. The vendor DLL exposes nothing else that is safe to write. */
@Composable
private fun FanChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Live else Color.Transparent)
            .then(if (selected) Modifier else Modifier.background(Hair, RoundedCornerShape(50)))
            .clickable(enabled = !selected, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
    ) {
        Text(
            label,
            color = if (selected) Bg else Mid,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun Meter(label: String, value: String, pct: Int?) {
    Row {
        Text(label, color = Mid, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(value, color = Bright, fontSize = 15.sp, fontFamily = FontFamily.Monospace)
    }
    Spacer(Modifier.height(8.dp))
    Bar(pct, heat(pct))
}

@Composable
private fun Bar(pct: Int?, color: Color) {
    val fraction by animateFloatAsState(((pct ?: 0).coerceIn(0, 100)) / 100f, label = "bar")
    Box(
        Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(Hair),
    ) {
        Box(
            Modifier.fillMaxWidth(fraction).fillMaxHeight()
                .clip(RoundedCornerShape(50)).background(color),
        )
    }
}

@Composable
private fun Caption(text: String) {
    Spacer(Modifier.height(6.dp))
    Text(text, color = Faint, fontSize = 12.sp)
}

@Composable
private fun Meta(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, color = Faint, fontSize = 14.sp, modifier = Modifier.width(96.dp))
        Text(value, color = Mid, fontSize = 14.sp)
    }
}

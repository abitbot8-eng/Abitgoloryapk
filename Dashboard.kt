package com.abitff.glorybots.ui

import android.app.ActivityManager
import android.content.Context
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abitff.glorybots.AppController
import com.abitff.glorybots.Phase
import com.abitff.glorybots.data.Lic
import com.abitff.glorybots.data.LicenseManager
import com.abitff.glorybots.data.fmtDuration
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Screen { DASH, SETTINGS, ADMIN, WEB }

/** Floating window needs the user's "Display over other apps" permission; it is never shown without it. */
fun toggleFloat(ctx: Context, currentlyOn: Boolean) {
    if (currentlyOn) { AppController.setOverlay(false); return }
    if (!android.provider.Settings.canDrawOverlays(ctx)) {
        AppController.sys("Floating window needs 'Display over other apps'. Grant it, come back and tap FLOAT again.")
        ctx.startActivity(
            android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + ctx.packageName))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return
    }
    AppController.setOverlay(true)
    AppController.sys("Floating orb enabled. Tap it to open the mini dashboard.")
}

@Composable
fun MiniOrb(size: androidx.compose.ui.unit.Dp = 38.dp) {
    val phase = LocalRgb.current
    val blinkT = rememberInfiniteTransition(label = "mini")
    val blink by blinkT.animateFloat(1f, 0.1f, infiniteRepeatable(tween(2600), RepeatMode.Restart), label = "b")
    Canvas(Modifier.size(size)) {
        val c = center
        val r = this.size.minDimension / 2
        val base = phase.value * 360f
        drawCircle(Brush.sweepGradient(List(13) { Color.hsv((base + it * 30f) % 360f, 0.85f, 1f) }, c), r, c, style = Stroke(r * 0.18f))
        drawCircle(Brush.radialGradient(listOf(Color(0xFF7A3CFF), Color(0xFF1A0B3D)), c, r), r * 0.86f, c)
        val e = if (blink < 0.2f) 0.2f else 1f
        drawOval(Color.White, Offset(c.x - r * 0.42f, c.y - r * 0.25f), Size(r * 0.22f, r * 0.34f * e))
        drawOval(Color.White, Offset(c.x + r * 0.2f, c.y - r * 0.25f), Size(r * 0.22f, r * 0.34f * e))
        drawArc(Color.White, 20f, 140f, false, Offset(c.x - r * 0.3f, c.y), Size(r * 0.6f, r * 0.45f), style = Stroke(r * 0.1f))
    }
}

@Composable
private fun Dot(color: Color, pulse: Boolean) {
    val a = if (pulse) blinkAlpha(800) else 1f
    Box(Modifier.size(9.dp).alpha(a).clip(CircleShape).background(color))
}

@Composable
private fun Meter(label: String, value: Float, text: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row {
            Text(label, color = Neon.Dim, fontSize = 10.sp, letterSpacing = 1.sp)
            Spacer(Modifier.weight(1f))
            Text(text, color = color, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(3.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Color(0xFF15112B))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0.02f, 1f)).clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.5f), color))))
        }
    }
}

@Composable
fun Dashboard(onNavigate: (Screen) -> Unit, onPickFile: () -> Unit) {
    val ctx = LocalContext.current
    val lines by AppController.lines.collectAsState()
    val phase by AppController.phase.collectAsState()
    val stats by AppController.stats.collectAsState()
    val lic by LicenseManager.state.collectAsState()
    val history by AppController.history.collectAsState()
    val project by AppController.project.collectAsState()
    val busy by AppController.busy.collectAsState()
    val pid by AppController.pid.collectAsState()
    val overlay by AppController.overlayEnabled.collectAsState()
    var input by remember { mutableStateOf("") }
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(1000) } }
    var ramPct by remember { mutableStateOf(0f) }
    var ramText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        while (true) {
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val used = mi.totalMem - mi.availMem
            ramPct = used.toFloat() / mi.totalMem
            ramText = "${used / 1048576}/${mi.totalMem / 1048576} MB"
            delay(2000)
        }
    }
    val rem = remember(now, lic) { LicenseManager.remainingMs() }
    val running = phase == Phase.RUNNING
    val owner = lic.lic == Lic.OWNER

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        // ---- header
        Row(verticalAlignment = Alignment.CenterVertically) {
            MiniOrb()
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "ABIT FF GLORY BOTS",
                    style = TextStyle(brush = Brush.linearGradient(listOf(Neon.Blue, Neon.Purple, Neon.Pink)), fontSize = 17.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                )
                Text("created by ABIT  ♥", color = Neon.Dim, fontSize = 10.sp, letterSpacing = 1.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton("FLOAT " + if (overlay) "ON" else "OFF", color = Neon.Pink) { toggleFloat(ctx, overlay) }
            SmallButton("WEB PANEL", color = Neon.Green, enabled = running) { onNavigate(Screen.WEB) }
            if (owner) {
                SmallButton("RUN FILE", color = Neon.Yellow) { onPickFile() }
                SmallButton("ADMIN", color = Neon.Red) { onNavigate(Screen.ADMIN) }
            }
            SmallButton("SETTINGS", color = Neon.Blue) { onNavigate(Screen.SETTINGS) }
        }
        Spacer(Modifier.height(8.dp))

        // ---- status panel
        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1.2f)) {
                        Text("LICENSE", color = Neon.Dim, fontSize = 9.sp, letterSpacing = 1.5.sp)
                        val (txt, col) = when {
                            lic.lic == Lic.OWNER -> "OWNER  ∞" to Neon.Pink
                            lic.lic == Lic.UNLIMITED -> "∞ UNLIMITED" to Neon.Green
                            rem != null -> fmtDuration(rem) to (if (rem < 60_000) Neon.Red else Neon.Yellow)
                            else -> "NO LICENSE" to Neon.Red
                        }
                        Text(txt, color = col, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("STATUS", color = Neon.Dim, fontSize = 9.sp, letterSpacing = 1.5.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val col = when (phase) { Phase.RUNNING -> Neon.Green; Phase.IDLE -> Neon.Red; else -> Neon.Yellow }
                            Dot(col, phase != Phase.IDLE)
                            Spacer(Modifier.width(6.dp))
                            Text(if (phase == Phase.IDLE) "STOPPED" else phase.name, color = col, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        if (pid != 0) Text("pid $pid", color = Neon.Dim, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text("TIME", color = Neon.Dim, fontSize = 9.sp, letterSpacing = 1.5.sp)
                        Text(SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(now)), color = Neon.Blue, fontSize = 16.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Dot(if (lic.online) Neon.Green else Neon.Red, lic.online); Spacer(Modifier.width(5.dp)); Text(if (lic.online) "SERVER" else "OFFLINE", color = Neon.Dim, fontSize = 10.sp) }
                    Row(verticalAlignment = Alignment.CenterVertically) { Dot(if (running) Neon.Purple else Neon.Dim, running); Spacer(Modifier.width(5.dp)); Text("RUNNER", color = Neon.Dim, fontSize = 10.sp) }
                    Row(verticalAlignment = Alignment.CenterVertically) { Dot(if (overlay) Neon.Pink else Neon.Dim, overlay); Spacer(Modifier.width(5.dp)); Text("FLOAT", color = Neon.Dim, fontSize = 10.sp) }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Meter("RUNNER CPU", stats.cpu / 100f, "%.0f%%".format(stats.cpu), Neon.Blue, Modifier.weight(1f))
                    Meter("RAM", ramPct, ramText, Neon.Purple, Modifier.weight(1.2f))
                }
                project?.let {
                    Spacer(Modifier.height(6.dp))
                    Text("PROJECT  ${it.type}  ·  ${it.files} files  ·  ${it.autoEntry ?: "no entry"}", color = Neon.Dim, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                }
                if (busy.isNotEmpty()) Text(busy, color = Neon.Yellow, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
        Spacer(Modifier.height(8.dp))

        // ---- terminal
        GlassPanel(Modifier.fillMaxWidth().weight(1f), radius = 14.dp) {
            TerminalView(
                lines,
                title = "abit@glory: ~/" + (project?.autoEntry ?: "project"),
                running = running,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.height(6.dp))
        if (history.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                history.takeLast(8).reversed().forEach { h -> Chip(h.take(24), false) { input = h } }
            }
            Spacer(Modifier.height(6.dp))
        }
        // ---- input
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xE6080614)).padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("abit@glory:~$", color = Neon.Green, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                if (input.isEmpty()) Text(if (running) "send input to the running program" else "type a command (help)", color = Neon.Dim, fontSize = 13.sp)
                BasicTextField(
                    value = input, onValueChange = { input = it }, singleLine = true,
                    textStyle = TextStyle(color = Neon.Text, fontSize = 14.sp, fontFamily = FontFamily.Monospace),
                    cursorBrush = SolidColor(Neon.Blue),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { AppController.send(input); input = "" }),
                )
            }
            SmallButton("SEND", color = Neon.Blue) { AppController.send(input); input = "" }
        }
        Spacer(Modifier.height(8.dp))

        // ---- control buttons
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RgbButton("START", Modifier.weight(1f), Neon.Green, enabled = phase == Phase.IDLE) { AppController.start() }
            RgbButton("STOP", Modifier.weight(1f), Neon.Red, enabled = phase == Phase.RUNNING || phase == Phase.STARTING) { AppController.stop() }
            RgbButton("RESTART", Modifier.weight(1f), Neon.Blue, enabled = phase == Phase.RUNNING || phase == Phase.IDLE) { AppController.restart() }
        }
    }
}

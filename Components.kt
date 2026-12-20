package com.abitff.glorybots.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.State
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val LocalRgb = compositionLocalOf<State<Float>> { error("RGB phase not provided") }

@Composable
fun rgbPhase(durationMs: Int = 5000): State<Float> {
    val t = rememberInfiniteTransition(label = "rgb")
    return t.animateFloat(0f, 1f, infiniteRepeatable(tween(durationMs, easing = LinearEasing)), label = "phase")
}

@Composable
fun ProvideRgb(content: @Composable () -> Unit) {
    val p = rgbPhase()
    CompositionLocalProvider(LocalRgb provides p, content = content)
}

/** Animated RGB border with soft glow. Phase is read in the draw phase only (no recomposition per frame). */
fun Modifier.rgbBorder(phase: State<Float>, width: Dp = 2.dp, radius: Dp = 18.dp): Modifier = this.drawBehind {
    val w = width.toPx()
    val base = phase.value * 360f
    val colors = List(13) { i -> Color.hsv((base + i * 30f) % 360f, 0.85f, 1f) }
    val brush = Brush.sweepGradient(colors, center)
    val tl = Offset(w / 2, w / 2)
    val sz = Size(size.width - w, size.height - w)
    val cr = CornerRadius(radius.toPx())
    drawRoundRect(brush, tl, sz, cr, style = Stroke(w * 3.5f), alpha = 0.16f)
    drawRoundRect(brush, tl, sz, cr, style = Stroke(w))
}

@Composable
fun GlassPanel(modifier: Modifier = Modifier, radius: Dp = 18.dp, content: @Composable BoxScope.() -> Unit) {
    val phase = LocalRgb.current
    Box(
        modifier.clip(RoundedCornerShape(radius)).background(Neon.Panel).rgbBorder(phase, 1.5.dp, radius),
        content = content
    )
}

@Composable
fun RgbButton(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = Neon.Blue,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val phase = LocalRgb.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, label = "press")
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.32f), Color(0xFF0A0916))))
            .rgbBorder(phase, 2.dp, 18.dp)
            .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, letterSpacing = 1.5.sp, maxLines = 1)
    }
}

@Composable
fun SmallButton(text: String, modifier: Modifier = Modifier, color: Color = Neon.Blue, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.16f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
fun NeonField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    mono: Boolean = true,
    singleLine: Boolean = true,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    transform: VisualTransformation = VisualTransformation.None,
    minLines: Int = 1,
) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF0F0C20)).padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) Text(hint, color = Neon.Dim, fontSize = 14.sp)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = singleLine, minLines = minLines,
            textStyle = TextStyle(color = Neon.Text, fontSize = 14.sp, fontFamily = if (mono) FontFamily.Monospace else FontFamily.SansSerif),
            cursorBrush = SolidColor(Neon.Blue), keyboardOptions = keyboard, visualTransformation = transform,
        )
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(if (selected) Neon.Purple.copy(alpha = 0.55f) else Color(0xFF15112B))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp)
    ) { Text(text, color = if (selected) Color.White else Neon.Dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

@Composable
fun blinkAlpha(periodMs: Int = 650): Float {
    val t = rememberInfiniteTransition(label = "blink")
    val a by t.animateFloat(1f, 0.1f, infiniteRepeatable(tween(periodMs), RepeatMode.Reverse), label = "a")
    return a
}

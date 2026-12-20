package com.abitff.glorybots.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abitff.glorybots.R

@Composable
fun SplashScreen(onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val phase = LocalRgb.current
    LaunchedEffect(Unit) {
        progress.animateTo(100f, tween(3400, easing = FastOutSlowInEasing))
        onDone()
    }
    Box(Modifier.fillMaxSize().background(Neon.Bg)) {
        CyberBackground(orbY = 0.5f, orbSize = 0.3f, face = false)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(0.6f))
            Image(
                painter = painterResource(R.drawable.abit_logo),
                contentDescription = "ABIT GLORY BOT",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(26.dp))
            )
            Spacer(Modifier.weight(0.5f))
            Text("${progress.value.toInt()}%", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(Color(0xFF15112B)).drawBehind {
                    val w = size.width * (progress.value / 100f)
                    val base = phase.value * 360f
                    val cols = List(7) { Color.hsv((base + it * 60f) % 360f, 0.85f, 1f) }
                    drawRect(Brush.horizontalGradient(cols), Offset.Zero, Size(w, size.height))
                }
            )
            Spacer(Modifier.height(10.dp))
            Text(
                when {
                    progress.value < 30 -> "initializing secure core"
                    progress.value < 65 -> "loading runtime modules"
                    progress.value < 95 -> "preparing dashboard"
                    else -> "ready"
                }, color = Neon.Blue, fontSize = 12.sp, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp
            )
            Spacer(Modifier.height(6.dp))
            Text("created by ABIT  ♥", color = Neon.Dim, fontSize = 12.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(20.dp))
        }
    }
}

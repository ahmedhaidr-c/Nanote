package com.nanote.app.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * NA → NaNote brand introduction, drawn with native animations (no video):
 *  1. "NA" fades in with a subtle scale;
 *  2. "Note" is revealed letter by letter by expanding a clipping box to the
 *     right of NA — the mark grows into the word "NaNote";
 *  3. "Note" retracts into NA the same way;
 *  4. the tagline and the maker line fade in with a slight upward motion;
 *  5. the whole scene fades into the app.
 */
@Composable
fun BrandIntro(
    dark: Boolean,
    animate: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val logoAlpha = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.86f) }
    val noteWidth = remember { Animatable(0f) }
    val tag1 = remember { Animatable(0f) }
    val tag2 = remember { Animatable(0f) }
    val sceneAlpha = remember { Animatable(1f) }
    var noteMeasured by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val T = BrandIntroTimings
        if (!animate) {
            // Reduce motion: show the final state briefly and move on.
            logoAlpha.snapTo(1f); logoScale.snapTo(1f); tag1.snapTo(1f); tag2.snapTo(1f)
            delay(700)
            sceneAlpha.snapTo(0f)
            onFinished()
            return@LaunchedEffect
        }
        logoAlpha.animateTo(1f, tween(T.LOGO_IN, easing = Motion.Decelerate))
        logoScale.animateTo(1f, tween(T.LOGO_IN, easing = Motion.Decelerate))
        delay(T.LOGO_HOLD.toLong())
        // NA expands into NaNote (the clip box reveals "Note" from the left).
        noteWidth.animateTo(1f, tween(T.EXPAND, easing = Motion.EmphasizedEasing))
        delay(T.EXPANDED_HOLD.toLong())
        // Note retracts into NA.
        noteWidth.animateTo(0f, tween(T.RETRACT, easing = Motion.EmphasizedEasing))
        tag1.animateTo(1f, tween(T.TAGLINE_1, easing = Motion.Decelerate))
        tag2.animateTo(1f, tween(T.TAGLINE_2, easing = Motion.Decelerate))
        delay(T.TAGLINE_HOLD.toLong())
        sceneAlpha.animateTo(0f, tween(T.EXIT, easing = Motion.Accelerate))
        onFinished()
    }

    val bg = if (dark) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val fg = if (dark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val blue = if (dark) Color(0xFF3B82F6) else Color(0xFF2563EB)
    val muted = if (dark) Color(0xFF94A3B8) else Color(0xFF64748B)
    val logoStyle = androidx.compose.ui.text.TextStyle(fontSize = 96.sp, fontWeight = FontWeight.Black, letterSpacing = (-2).sp)
    val measurer = rememberTextMeasurer()
    val notePx = remember { measurer.measure("Note", style = logoStyle).size.width.toFloat() }
    val density = androidx.compose.ui.platform.LocalDensity.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .graphicsLayer { alpha = sceneAlpha.value },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.graphicsLayer {
                    this.alpha = logoAlpha.value
                    scaleX = logoScale.value
                    scaleY = logoScale.value
                }
            ) {
                Text(text = "NA", color = blue, style = logoStyle)
                // "Note" is revealed by a clipping box that grows to the right of NA,
                // then shrinks back — the letters emerge from the mark itself.
                Box(
                    modifier = Modifier
                        .width(with(density) { (notePx * noteWidth.value).toDp() })
                        .clipToBounds()
                ) {
                    // Laid out at the full word width so it never re-wraps while the
                    // clipping box animates; the box crops it instead.
                    Text(
                        text = "Note",
                        color = fg,
                        style = logoStyle,
                        modifier = Modifier.width(with(density) { notePx.toDp() })
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
            Text(
                text = "Professional Local Note-Taking App",
                color = muted,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.graphicsLayer {
                    this.alpha = tag1.value
                    translationY = (1f - tag1.value) * 14.dp.toPx()
                }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Made by Ahmed Haidr",
                color = muted.copy(alpha = 0.85f),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.graphicsLayer {
                    this.alpha = tag2.value
                    translationY = (1f - tag2.value) * 12.dp.toPx()
                }
            )
        }
    }
}

/** Short splash for normal launches: the NA mark fades in, then the app appears. */
@Composable
fun BrandSplash(dark: Boolean, animate: Boolean, onFinished: () -> Unit) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (animate) alpha.animateTo(1f, tween(350, easing = Motion.Decelerate)) else alpha.snapTo(1f)
        delay(if (animate) 250 else 120)
        onFinished()
    }
    val bg = if (dark) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val blue = if (dark) Color(0xFF3B82F6) else Color(0xFF2563EB)
    Box(modifier = Modifier.fillMaxSize().background(bg), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .graphicsLayer { this.alpha = alpha.value; scaleX = 0.9f + 0.1f * alpha.value; scaleY = 0.9f + 0.1f * alpha.value }
                .background(blue, RoundedCornerShape(28.dp))
                .padding(22.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("NA", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Black)
        }
    }
}

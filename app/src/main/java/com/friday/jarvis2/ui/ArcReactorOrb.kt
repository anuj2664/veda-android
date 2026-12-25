package com.friday.jarvis2.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class OrbState { IDLE, LISTENING, THINKING, SPEAKING }

@Composable
fun ArcReactorOrb(
    state: OrbState = OrbState.IDLE,
    size: Dp = 220.dp,
    onClick: (() -> Unit)? = null
) {
    val transition = rememberInfiniteTransition(label = "jarvis_orb")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = when (state) {
                OrbState.THINKING -> 2200
                OrbState.LISTENING -> 4200
                OrbState.SPEAKING -> 3000
                OrbState.IDLE -> 9500
            }, easing = LinearEasing)
        ),
        label = "rotation"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = when (state) {
            OrbState.SPEAKING -> 1.12f
            OrbState.LISTENING -> 1.08f
            OrbState.THINKING -> 1.04f
            OrbState.IDLE -> 1.0f
        },
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val coreColor = when (state) {
        OrbState.THINKING -> Color(0xFFF59E0B)
        OrbState.SPEAKING -> Color(0xFF38BDF8)
        OrbState.LISTENING -> Color(0xFF10B981)
        OrbState.IDLE -> JarvisColors.ArcCyan
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .let { if (onClick != null) it.clickable { onClick() } else it }
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = this.size.minDimension / 2f

            // Ambient radial glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(coreColor.copy(alpha = 0.34f), Color.Transparent),
                    center = center,
                    radius = baseRadius * pulse
                ),
                radius = baseRadius * pulse,
                center = center
            )

            // Outer rotating dashed arc ring
            val outerDiameter = baseRadius * 1.72f
            val outerTopLeft = Offset(center.x - outerDiameter / 2f, center.y - outerDiameter / 2f)
            for (i in 0 until 6) {
                drawArc(
                    color = coreColor.copy(alpha = 0.55f),
                    startAngle = rotation + i * 60f,
                    sweepAngle = 36f,
                    useCenter = false,
                    topLeft = outerTopLeft,
                    size = Size(outerDiameter, outerDiameter),
                    style = Stroke(width = 4f, cap = StrokeCap.Round)
                )
            }

            // Counter-rotating inner technical ring
            val midDiameter = baseRadius * 1.3f
            val midTopLeft = Offset(center.x - midDiameter / 2f, center.y - midDiameter / 2f)
            for (i in 0 until 3) {
                drawArc(
                    color = Color(0xFF7DD3FC).copy(alpha = 0.8f),
                    startAngle = -rotation * 1.4f + i * 120f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = midTopLeft,
                    size = Size(midDiameter, midDiameter),
                    style = Stroke(width = 6f, cap = StrokeCap.Round)
                )
            }

            // Arc Reactor luminous core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, coreColor, Color(0xFF082F49)),
                    center = center,
                    radius = baseRadius * 0.44f * pulse
                ),
                radius = baseRadius * 0.44f * pulse,
                center = center
            )
        }
    }
}

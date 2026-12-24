package com.mosaabai.fleetcommander.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mosaabai.fleetcommander.core.AssistantOrbMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun assistantOrbTitle(mode: AssistantOrbMode, liveModelEnabled: Boolean = false): String = when (mode) {
    AssistantOrbMode.IDLE -> if (liveModelEnabled) "نموذج حي جاهز" else "مساعد محلي"
    AssistantOrbMode.LISTENING -> "أستمع إليك"
    AssistantOrbMode.TRANSCRIBING -> "أحوّل الصوت إلى نص"
    AssistantOrbMode.THINKING -> "يجهّز الرد"
    AssistantOrbMode.SPEAKING -> "يقرأ الرد بصوت محلي"
    AssistantOrbMode.ERROR -> "الصوت غير متاح"
}

fun assistantOrbHint(mode: AssistantOrbMode, liveModelEnabled: Boolean = false): String = when (mode) {
    AssistantOrbMode.IDLE -> if (liveModelEnabled) "جاهز بالنموذج الذي اعتمدته" else "بانتظار سؤالك"
    AssistantOrbMode.LISTENING -> "قل سؤالك؛ لا يبدأ الاستماع إلا بطلبك"
    AssistantOrbMode.TRANSCRIBING -> "راجع النص قبل إرساله"
    AssistantOrbMode.THINKING -> if (liveModelEnabled) "النموذج المختار يجهّز الرد" else "الرد المحلي قيد التجهيز"
    AssistantOrbMode.SPEAKING -> "يستخدم صوتًا مصريًا مثبتًا محليًا إن توفر"
    AssistantOrbMode.ERROR -> "اكتب سؤالك أو حاول الصوت مرة أخرى"
}

@Composable
fun AssistantNeuralOrb(
    mode: AssistantOrbMode,
    modifier: Modifier = Modifier,
    orbSize: Dp = 80.dp,
) {
    val stateColor = when (mode) {
        AssistantOrbMode.IDLE -> FleetDesignTokens.Accent
        AssistantOrbMode.LISTENING -> FleetDesignTokens.Success
        AssistantOrbMode.TRANSCRIBING,
        AssistantOrbMode.THINKING -> FleetDesignTokens.Intelligence
        AssistantOrbMode.SPEAKING -> FleetDesignTokens.Info
        AssistantOrbMode.ERROR -> FleetDesignTokens.Danger
    }
    val active = mode == AssistantOrbMode.LISTENING ||
        mode == AssistantOrbMode.TRANSCRIBING ||
        mode == AssistantOrbMode.THINKING ||
        mode == AssistantOrbMode.SPEAKING

    if (active) {
        val transition = rememberInfiniteTransition()
        val rotation by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (mode == AssistantOrbMode.THINKING) 3_200 else 5_200,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "assistant-orb-rotation",
        )
        val pulse by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (mode == AssistantOrbMode.THINKING) 1_300 else 1_800,
                ),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "assistant-orb-pulse",
        )
        OrbCanvas(stateColor, rotation, pulse, modifier, orbSize)
    } else {
        OrbCanvas(stateColor, 0f, 0f, modifier, orbSize)
    }
}

@Composable
private fun OrbCanvas(
    stateColor: Color,
    rotation: Float,
    pulse: Float,
    modifier: Modifier,
    orbSize: Dp,
) {
    Canvas(
        modifier = modifier
            .size(orbSize)
            .clearAndSetSemantics { },
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = size.minDimension * 0.34f
        val orbitRadius = size.minDimension * 0.405f
        val coreRadius = size.minDimension * (0.205f + pulse * 0.018f)
        val glowRadius = size.minDimension * (0.35f + pulse * 0.018f)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    stateColor.copy(alpha = 0.25f + pulse * 0.06f),
                    stateColor.copy(alpha = 0.075f),
                    Color.Transparent,
                ),
                center = center,
                radius = size.minDimension * 0.49f,
            ),
            radius = size.minDimension * 0.49f,
            center = center,
        )
        drawCircle(
            color = stateColor.copy(alpha = if (pulse > 0f) 0.10f + pulse * 0.055f else 0.10f),
            radius = glowRadius,
            center = center,
        )
        drawCircle(
            color = FleetDesignTokens.BorderStrong.copy(alpha = 0.82f),
            radius = orbitRadius,
            center = center,
            style = Stroke(width = 1.dp.toPx()),
        )
        drawCircle(
            color = stateColor.copy(alpha = 0.30f),
            radius = baseRadius,
            center = center,
            style = Stroke(width = 1.dp.toPx()),
        )
        drawArc(
            color = stateColor.copy(alpha = 0.96f),
            startAngle = rotation - 42f,
            sweepAngle = 82f,
            useCenter = false,
            topLeft = Offset(center.x - orbitRadius, center.y - orbitRadius),
            size = Size(orbitRadius * 2f, orbitRadius * 2f),
            style = Stroke(width = 2.3.dp.toPx(), cap = StrokeCap.Round),
        )
        drawArc(
            color = FleetDesignTokens.Intelligence.copy(alpha = 0.78f),
            startAngle = rotation + 145f,
            sweepAngle = 38f,
            useCenter = false,
            topLeft = Offset(center.x - baseRadius, center.y - baseRadius),
            size = Size(baseRadius * 2f, baseRadius * 2f),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
        )

        val rotationRadians = rotation * (PI.toFloat() / 180f)
        for (index in 0..2) {
            val angle = rotationRadians + index * (2f * PI.toFloat() / 3f)
            val point = Offset(
                x = center.x + cos(angle) * orbitRadius,
                y = center.y + sin(angle) * orbitRadius,
            )
            drawCircle(
                color = stateColor.copy(alpha = 0.96f),
                radius = if (index == 0) 2.9.dp.toPx() else 2.2.dp.toPx(),
                center = point,
            )
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    stateColor.copy(alpha = 0.96f),
                    stateColor.copy(alpha = 0.72f),
                    FleetDesignTokens.Surface.copy(alpha = 0.96f),
                ),
                center = Offset(center.x * 0.88f, center.y * 0.83f),
                radius = coreRadius * 1.85f,
            ),
            radius = coreRadius * 1.18f,
            center = center,
        )
        drawCircle(
            color = FleetDesignTokens.TextPrimary.copy(alpha = 0.92f),
            radius = coreRadius * 0.17f,
            center = Offset(center.x - coreRadius * 0.20f, center.y - coreRadius * 0.22f),
        )
    }
}

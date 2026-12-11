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

private val OrbIdle = Color(0xFF42E6D0)
private val OrbListening = Color(0xFF6FE3AE)
private val OrbThinking = Color(0xFF9B8CFF)
private val OrbSpeaking = Color(0xFF69B8FF)
private val OrbError = Color(0xFFFFB06E)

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
    val color = when (mode) {
        AssistantOrbMode.IDLE -> OrbIdle
        AssistantOrbMode.LISTENING -> OrbListening
        AssistantOrbMode.TRANSCRIBING,
        AssistantOrbMode.THINKING -> OrbThinking
        AssistantOrbMode.SPEAKING -> OrbSpeaking
        AssistantOrbMode.ERROR -> OrbError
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
                animation = tween(durationMillis = if (mode == AssistantOrbMode.THINKING) 2_600 else 3_600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "assistant-orb-rotation",
        )
        val pulse by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (mode == AssistantOrbMode.THINKING) 620 else 900),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "assistant-orb-pulse",
        )
        OrbCanvas(mode, color, rotation, pulse, modifier, orbSize)
    } else {
        OrbCanvas(mode, color, 0f, 0f, modifier, orbSize)
    }
}

@Composable
private fun OrbCanvas(
    mode: AssistantOrbMode,
    color: Color,
    rotation: Float,
    pulse: Float,
    modifier: Modifier,
    orbSize: Dp,
) {
    val active = mode == AssistantOrbMode.LISTENING ||
        mode == AssistantOrbMode.TRANSCRIBING ||
        mode == AssistantOrbMode.THINKING ||
        mode == AssistantOrbMode.SPEAKING

    Canvas(
        modifier = modifier
            .size(orbSize)
            .clearAndSetSemantics { },
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val orbitRadius = size.minDimension * 0.40f
        val coreRadius = size.minDimension * (0.23f + pulse * 0.025f)
        val haloRadius = size.minDimension * (0.30f + pulse * 0.035f)
        drawCircle(
            color = color.copy(alpha = if (active) 0.12f + pulse * 0.10f else 0.12f),
            radius = haloRadius * 1.55f,
            center = center,
        )
        drawCircle(color = color.copy(alpha = 0.20f), radius = haloRadius, center = center)
        drawCircle(
            color = color.copy(alpha = 0.72f),
            radius = orbitRadius,
            center = center,
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
        )
        drawArc(
            color = Color(0xFFDAFFFF),
            startAngle = rotation,
            sweepAngle = 74f,
            useCenter = false,
            topLeft = Offset(center.x - orbitRadius, center.y - orbitRadius),
            size = Size(orbitRadius * 2f, orbitRadius * 2f),
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
        )
        val rotationRadians = rotation * (PI.toFloat() / 180f)
        for (index in 0..2) {
            val angle = rotationRadians + index * (2f * PI.toFloat() / 3f)
            val point = Offset(
                x = center.x + cos(angle) * orbitRadius,
                y = center.y + sin(angle) * orbitRadius,
            )
            drawCircle(color = color, radius = 3.dp.toPx(), center = point)
        }
        drawCircle(color = Color(0xFF102633), radius = coreRadius * 1.18f, center = center)
        drawCircle(color = color, radius = coreRadius, center = center)
        drawCircle(color = Color(0xFFE8FFFF), radius = coreRadius * 0.32f, center = center)
    }
}

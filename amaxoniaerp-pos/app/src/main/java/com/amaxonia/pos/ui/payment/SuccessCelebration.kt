@file:Suppress("MagicNumber")

package com.amaxonia.pos.ui.payment

import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Fracciones genéricas de progreso usadas por todas las animaciones de celebración. */
private const val ANIMATION_START_FRACTION = 0f
private const val ANIMATION_END_FRACTION = 1f

/** Dimensiones del héroe de celebración. */
private const val HERO_HEIGHT_DP = 176
private const val HERO_CANVAS_SIZE_DP = 176

/** Tiempos y retardos de animación. */
private const val HALO_ENTRANCE_MS = 600
private const val DISC_SPRING_STIFFNESS = Spring.StiffnessMediumLow
private const val DISC_SPRING_DAMPING = Spring.DampingRatioMediumBouncy
private const val CHECK_DRAW_DELAY_MS = 280L
private const val CHECK_DRAW_DURATION_MS = 360

/** Partículas de confeti en la explosión de celebración. */
private const val CONFETTI_PARTICLE_COUNT = 16
private const val CONFETTI_RANDOM_SEED = 20260825L
private const val CONFETTI_START_DELAY_MS = 100L
private const val CONFETTI_DURATION_MS = 950

/**
 * Héroe visual de éxito de pago inspirado en la interfaz de referencia:
 * Halos concéntricos azulados con respiración suave, disco azul real con rebote elástico,
 * ilustración de teléfono con badge de check animado, estrellas centelleantes y partículas festivas.
 */
@Composable
internal fun CelebrationHero(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "HeroAmbientBreathing")
    val breathingPulse by infiniteTransition.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.025f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
        label = "BreathingPulse",
    )
    val sparkleTwinkle by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
        label = "SparkleTwinkle",
    )

    // Animación de entrada
    val entranceProgress = remember { Animatable(ANIMATION_START_FRACTION) }
    val discScale = remember { Animatable(ANIMATION_START_FRACTION) }
    val checkProgress = remember { Animatable(ANIMATION_START_FRACTION) }

    LaunchedEffect(Unit) {
        launch {
            entranceProgress.animateTo(
                targetValue = ANIMATION_END_FRACTION,
                animationSpec = tween(durationMillis = HALO_ENTRANCE_MS, easing = FastOutSlowInEasing),
            )
        }
        launch {
            discScale.animateTo(
                targetValue = ANIMATION_END_FRACTION,
                animationSpec = spring(dampingRatio = DISC_SPRING_DAMPING, stiffness = DISC_SPRING_STIFFNESS),
            )
        }
        launch {
            delay(CHECK_DRAW_DELAY_MS)
            checkProgress.animateTo(
                targetValue = ANIMATION_END_FRACTION,
                animationSpec = tween(durationMillis = CHECK_DRAW_DURATION_MS, easing = FastOutSlowInEasing),
            )
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(HERO_HEIGHT_DP.dp),
        contentAlignment = Alignment.Center,
    ) {
        ConfettiBurst(modifier = Modifier.size(HERO_CANVAS_SIZE_DP.dp))

        Canvas(
            modifier =
                Modifier
                    .size(HERO_CANVAS_SIZE_DP.dp)
                    .graphicsLayer {
                        alpha = entranceProgress.value
                    },
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f

            // 1. Halos verdes que "respiran"
            val outerHaloRadius = 80.dp.toPx() * entranceProgress.value * breathingPulse
            drawCircle(color = SuccessPalette.container, radius = outerHaloRadius, center = Offset(cx, cy))
            val midHaloRadius = 64.dp.toPx() * entranceProgress.value * (2f - breathingPulse)
            drawCircle(color = SuccessPalette.border.copy(alpha = 0.45f), radius = midHaloRadius, center = Offset(cx, cy))

            // 2. Disco esmeralda con resorte
            val discRadius = 46.dp.toPx() * discScale.value
            if (discRadius > 1f) {
                drawCircle(
                    color = SuccessPalette.accentDeep.copy(alpha = 0.22f),
                    radius = discRadius + 4.dp.toPx(),
                    center = Offset(cx, cy + 3.dp.toPx()),
                )
                drawCircle(
                    brush =
                        Brush.linearGradient(
                            colors = listOf(SuccessPalette.accent, SuccessPalette.accentDeep),
                            start = Offset(cx - discRadius, cy - discRadius),
                            end = Offset(cx + discRadius, cy + discRadius),
                        ),
                    radius = discRadius,
                    center = Offset(cx, cy),
                )
                // Brillo superior sutil
                drawCircle(
                    color = Color.White.copy(alpha = 0.14f),
                    radius = discRadius * 0.82f,
                    center = Offset(cx - discRadius * 0.18f, cy - discRadius * 0.22f),
                )
                drawSparkleStar(
                    cx = cx + discRadius * 0.62f,
                    cy = cy - discRadius * 0.62f,
                    radius = 4.dp.toPx(),
                    color = Color.White.copy(alpha = 0.8f * sparkleTwinkle),
                )

                // 3. Check blanco que se dibuja
                if (checkProgress.value > 0f) {
                    val checkPath =
                        Path().apply {
                            moveTo(cx - 17.dp.toPx(), cy + 1.dp.toPx())
                            lineTo(cx - 5.dp.toPx(), cy + 13.dp.toPx())
                            lineTo(cx + 18.dp.toPx(), cy - 11.dp.toPx())
                        }
                    val measurer = PathMeasure().apply { setPath(checkPath, forceClosed = false) }
                    val visibleSegment = Path()
                    measurer.getSegment(
                        startDistance = 0f,
                        stopDistance = measurer.length * checkProgress.value,
                        destination = visibleSegment,
                        startWithMoveTo = true,
                    )
                    drawPath(
                        path = visibleSegment,
                        color = Color.White,
                        style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
        }
    }
}

/** Dibuja una estrella de 4 puntas centelleante estilo chispa mágica. */
private fun DrawScope.drawSparkleStar(
    cx: Float,
    cy: Float,
    radius: Float,
    color: Color,
    rotationDegrees: Float = 0f,
) {
    if (radius <= 0f) return
    val innerRadius = radius * 0.28f
    val starPath =
        Path().apply {
            moveTo(cx, cy - radius)
            quadraticTo(cx, cy - innerRadius, cx + radius, cy)
            quadraticTo(cx + innerRadius, cy, cx, cy + radius)
            quadraticTo(cx, cy + innerRadius, cx - radius, cy)
            quadraticTo(cx - innerRadius, cy, cx, cy - radius)
            close()
        }
    rotate(rotationDegrees, pivot = Offset(cx, cy)) {
        drawPath(path = starPath, color = color)
    }
}

private data class ConfettiParticle(
    val angleRadians: Float,
    val travelFraction: Float,
    val sizeDp: Float,
    val color: Color,
    val delayFraction: Float,
)

/** Partículas determinísticas para una explosión radial limpia y festiva. */
private fun buildCelebrationParticles(): List<ConfettiParticle> {
    val random = Random(CONFETTI_RANDOM_SEED)
    val palette =
        listOf(
            Color(0xFF10B981), // Esmeralda
            Color(0xFF34D399), // Menta
            Color(0xFF201B82), // Índigo Flow
            Color(0xFF4F46E5), // Índigo 600
            Color(0xFFA37EE3), // Lavanda Flow
            Color(0xFFF59E0B), // Ámbar
        )

    return List(CONFETTI_PARTICLE_COUNT) { index ->
        val angleDegrees = (360f / CONFETTI_PARTICLE_COUNT) * index + random.nextFloat() * 10f
        ConfettiParticle(
            angleRadians = Math.toRadians(angleDegrees.toDouble()).toFloat(),
            travelFraction = 0.55f + random.nextFloat() * 0.35f,
            sizeDp = 3f + random.nextFloat() * 3.5f,
            color = palette[index % palette.size],
            delayFraction = random.nextFloat() * 0.2f,
        )
    }
}

@Composable
private fun ConfettiBurst(modifier: Modifier = Modifier) {
    val progress = remember { Animatable(ANIMATION_START_FRACTION) }
    LaunchedEffect(Unit) {
        delay(CONFETTI_START_DELAY_MS)
        progress.animateTo(
            targetValue = ANIMATION_END_FRACTION,
            animationSpec = tween(durationMillis = CONFETTI_DURATION_MS, easing = LinearEasing),
        )
    }
    val particles = remember { buildCelebrationParticles() }

    Canvas(modifier = modifier) {
        val maxRadius = size.minDimension / 2f
        particles.forEach { particle ->
            val localProgress =
                ((progress.value - particle.delayFraction) / (ANIMATION_END_FRACTION - particle.delayFraction))
                    .coerceIn(ANIMATION_START_FRACTION, ANIMATION_END_FRACTION)
            if (localProgress > ANIMATION_START_FRACTION && localProgress < ANIMATION_END_FRACTION) {
                val distance = maxRadius * particle.travelFraction * localProgress
                val particleCenter =
                    Offset(
                        x = center.x + (cos(particle.angleRadians) * distance),
                        y = center.y + (sin(particle.angleRadians) * distance),
                    )
                val alpha = (1f - localProgress).coerceIn(0f, 1f)
                drawCircle(
                    color = particle.color.copy(alpha = alpha),
                    radius = (particle.sizeDp.dp.toPx() / 2f) * (1f - localProgress * 0.5f),
                    center = particleCenter,
                )
            }
        }
    }
}

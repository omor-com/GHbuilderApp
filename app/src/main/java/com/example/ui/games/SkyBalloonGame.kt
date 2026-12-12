package com.example.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.SoundEffects
import com.example.ui.theme.BrandCobalt
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private enum class BalloonObjectType {
    STAR,
    SHIELD,
    STORM_CLOUD,
    MINE
}

private data class SkyObject(
    val xFraction: Float,
    val yFraction: Float,
    val radiusFraction: Float,
    val speed: Float,
    val driftSpeed: Float,
    val type: BalloonObjectType
)

private data class BurstEffect(
    val xFraction: Float,
    val yFraction: Float,
    val age: Float
)

@Composable
fun SkyBalloonGame(
    bestScore: Int,
    soundEffects: SoundEffects,
    onScoreCommitted: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current

    var isPlaying by remember { mutableStateOf(false) }
    var isGameOver by remember { mutableStateOf(false) }
    var score by remember { mutableIntStateOf(0) }
    var localBest by remember(bestScore) { mutableIntStateOf(bestScore) }
    var hasShield by remember { mutableStateOf(false) }

    // Smooth interpolated X steering
    var targetBalloonX by remember { mutableFloatStateOf(0.5f) }
    var balloonX by remember { mutableFloatStateOf(0.5f) }
    var balloonTilt by remember { mutableFloatStateOf(0f) }
    val balloonY = 0.77f

    var altitudeAcc by remember { mutableFloatStateOf(0f) }
    var spawnCooldown by remember { mutableFloatStateOf(0.45f) }
    var animTime by remember { mutableFloatStateOf(0f) }
    var skyScroll by remember { mutableFloatStateOf(0f) }

    val objects = remember { mutableStateListOf<SkyObject>() }
    val bursts = remember { mutableStateListOf<BurstEffect>() }

    fun startFlight() {
        objects.clear()
        bursts.clear()
        targetBalloonX = 0.5f
        balloonX = 0.5f
        balloonTilt = 0f
        altitudeAcc = 0f
        score = 0
        hasShield = false
        spawnCooldown = 0.45f
        isGameOver = false
        isPlaying = true
    }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var lastNanos = 0L
        while (isPlaying) {
            withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    return@withFrameNanos
                }
                val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.035f)
                lastNanos = frameNanos

                animTime += dt
                val difficulty = 1f + (score / 600f).coerceAtMost(1.45f)

                // Smooth buttery glide interpolation
                val dx = targetBalloonX - balloonX
                balloonX = (balloonX + dx * (14f * dt).coerceAtMost(1f)).coerceIn(0.08f, 0.92f)
                balloonTilt = (dx * 42f).coerceIn(-12f, 12f)

                skyScroll = (skyScroll + dt * 0.22f * difficulty) % 0.25f

                altitudeAcc += dt * 14f
                if (altitudeAcc >= 1f) {
                    val gained = altitudeAcc.toInt()
                    altitudeAcc -= gained
                    score += gained
                    if (score > localBest) localBest = score
                }

                // Update burst ripples
                val bIter = bursts.listIterator()
                while (bIter.hasNext()) {
                    val b = bIter.next()
                    val nextAge = b.age + dt
                    if (nextAge >= 0.4f) bIter.remove() else bIter.set(b.copy(age = nextAge))
                }

                spawnCooldown -= dt
                if (spawnCooldown <= 0f) {
                    val roll = Random.nextFloat()
                    val type = when {
                        roll < 0.08f && !hasShield -> BalloonObjectType.SHIELD
                        roll < 0.42f -> BalloonObjectType.STAR
                        roll < 0.72f -> BalloonObjectType.STORM_CLOUD
                        else -> BalloonObjectType.MINE
                    }
                    val radius = when (type) {
                        BalloonObjectType.STAR -> 0.038f
                        BalloonObjectType.SHIELD -> 0.044f
                        BalloonObjectType.STORM_CLOUD -> 0.064f
                        BalloonObjectType.MINE -> 0.048f
                    }
                    objects.add(
                        SkyObject(
                            xFraction = 0.12f + Random.nextFloat() * 0.76f,
                            yFraction = -0.10f,
                            radiusFraction = radius,
                            speed = (0.31f + Random.nextFloat() * 0.14f) * difficulty,
                            driftSpeed = if (type == BalloonObjectType.MINE) (Random.nextFloat() - 0.5f) * 0.14f else 0f,
                            type = type
                        )
                    )
                    spawnCooldown = (0.54f / difficulty).coerceAtLeast(0.24f)
                }

                val iter = objects.listIterator()
                while (iter.hasNext()) {
                    val item = iter.next()
                    val ny = item.yFraction + item.speed * dt
                    var nx = item.xFraction + item.driftSpeed * dt
                    if (nx < 0.08f || nx > 0.92f) nx = nx.coerceIn(0.08f, 0.92f)

                    if (ny > 1.15f) {
                        iter.remove()
                        continue
                    }
                    val updated = item.copy(xFraction = nx, yFraction = ny)
                    iter.set(updated)

                    val dist = hypot(balloonX - nx, (balloonY - ny) * 1.32f)
                    val hitThreshold = 0.056f + updated.radiusFraction * 0.85f
                    if (dist < hitThreshold) {
                        when (updated.type) {
                            BalloonObjectType.STAR -> {
                                score += 15
                                if (score > localBest) localBest = score
                                bursts.add(BurstEffect(nx, ny, 0f))
                                soundEffects.playCoin()
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                iter.remove()
                            }
                            BalloonObjectType.SHIELD -> {
                                hasShield = true
                                bursts.add(BurstEffect(nx, ny, 0f))
                                soundEffects.playMerge()
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                iter.remove()
                            }
                            BalloonObjectType.STORM_CLOUD, BalloonObjectType.MINE -> {
                                if (hasShield) {
                                    hasShield = false
                                    bursts.add(BurstEffect(balloonX, balloonY, 0f))
                                    soundEffects.playJump()
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    iter.remove()
                                } else {
                                    isPlaying = false
                                    isGameOver = true
                                    soundEffects.playGameOver()
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onScoreCommitted(score)
                                    break
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Minimal Monochrome HUD
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = "BEST $localBest",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            if (hasShield) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Shield Active",
                            tint = BrandCobalt
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "SHIELD",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.onSurface
            ) {
                Text(
                    text = "SCORE $score",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.surface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        // Play Store Crisp Monochrome Canvas
        Surface(
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(22.dp))
                    .pointerInput(isPlaying) {
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            if (isPlaying) {
                                targetBalloonX =
                                    (targetBalloonX + dragAmount / size.width).coerceIn(0.08f, 0.92f)
                            }
                        }
                    }
                    .pointerInput(isPlaying) {
                        detectTapGestures { offset ->
                            if (isPlaying) {
                                targetBalloonX = (offset.x / size.width).coerceIn(0.08f, 0.92f)
                            }
                        }
                    }
            ) {
                val skyWhite = Color(0xFFFFFFFF)
                val inkBlack = Color(0xFF141416)
                val softGray = Color(0xFFE5E7EB)
                val midGray = Color(0xFF52525B)

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(skyWhite)
                ) {
                    // Subtle scrolling altitude guide lines
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 14f))
                    for (i in 0..4) {
                        val lineY = ((i * 0.25f) + skyScroll) * size.height
                        if (lineY in 0f..size.height) {
                            drawLine(
                                color = softGray,
                                start = Offset(0f, lineY),
                                end = Offset(size.width, lineY),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = dashEffect
                            )
                        }
                    }

                    // Expanding collection bursts
                    bursts.forEach { b ->
                        val alpha = (1f - b.age / 0.4f).coerceIn(0f, 1f)
                        val r = (0.03f + b.age * 0.16f) * size.width
                        drawCircle(
                            color = inkBlack.copy(alpha = alpha * 0.4f),
                            radius = r,
                            center = Offset(b.xFraction * size.width, b.yFraction * size.height),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }

                    // Objects
                    objects.forEach { item ->
                        val cx = item.xFraction * size.width
                        val cy = item.yFraction * size.height
                        val r = item.radiusFraction * size.width

                        when (item.type) {
                            BalloonObjectType.STAR -> {
                                // Crisp white-filled black-bordered diamond coin
                                val diamond = Path().apply {
                                    moveTo(cx, cy - r)
                                    lineTo(cx + r, cy)
                                    lineTo(cx, cy + r)
                                    lineTo(cx - r, cy)
                                    close()
                                }
                                drawPath(diamond, color = inkBlack)
                                drawCircle(
                                    color = skyWhite,
                                    radius = r * 0.26f,
                                    center = Offset(cx, cy)
                                )
                            }
                            BalloonObjectType.SHIELD -> {
                                drawCircle(
                                    color = BrandCobalt.copy(alpha = 0.14f),
                                    radius = r,
                                    center = Offset(cx, cy)
                                )
                                drawCircle(
                                    color = BrandCobalt,
                                    radius = r,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 2.5.dp.toPx())
                                )
                            }
                            BalloonObjectType.STORM_CLOUD -> {
                                drawCircle(midGray, r * 0.65f, Offset(cx - r * 0.42f, cy + r * 0.08f))
                                drawCircle(inkBlack, r * 0.80f, Offset(cx, cy - r * 0.12f))
                                drawCircle(midGray, r * 0.62f, Offset(cx + r * 0.42f, cy + r * 0.08f))
                                val bolt = Path().apply {
                                    moveTo(cx + r * 0.05f, cy + r * 0.28f)
                                    lineTo(cx - r * 0.16f, cy + r * 0.72f)
                                    lineTo(cx + r * 0.04f, cy + r * 0.72f)
                                    lineTo(cx - r * 0.12f, cy + r * 1.12f)
                                }
                                drawPath(bolt, color = skyWhite, style = Stroke(width = 2.5.dp.toPx()))
                            }
                            BalloonObjectType.MINE -> {
                                drawCircle(inkBlack, r * 0.64f, Offset(cx, cy))
                                drawCircle(skyWhite, r * 0.24f, Offset(cx, cy))
                                for (k in 0..3) {
                                    val ang = k * (Math.PI / 2.0) + animTime * 2.2
                                    val dx = kotlin.math.cos(ang).toFloat() * r * 0.95f
                                    val dy = kotlin.math.sin(ang).toFloat() * r * 0.95f
                                    drawLine(
                                        color = inkBlack,
                                        start = Offset(cx - dx, cy - dy),
                                        end = Offset(cx + dx, cy + dy),
                                        strokeWidth = 2.5.dp.toPx()
                                    )
                                }
                            }
                        }
                    }

                    // Hot Air Balloon (crisp monochrome Play Store style)
                    val bx = balloonX * size.width
                    val by = balloonY * size.height
                    val br = size.width * 0.072f
                    val tiltPx = balloonTilt * 0.8f

                    if (hasShield) {
                        drawCircle(
                            color = BrandCobalt.copy(alpha = 0.10f),
                            radius = br * 1.65f,
                            center = Offset(bx, by + br * 0.15f)
                        )
                        drawCircle(
                            color = BrandCobalt,
                            radius = br * 1.65f,
                            center = Offset(bx, by + br * 0.15f),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }

                    // Cables
                    drawLine(
                        color = inkBlack,
                        start = Offset(bx - br * 0.45f, by + br * 0.72f),
                        end = Offset(bx - br * 0.22f - tiltPx * 0.2f, by + br * 1.32f),
                        strokeWidth = 1.6.dp.toPx()
                    )
                    drawLine(
                        color = inkBlack,
                        start = Offset(bx + br * 0.45f, by + br * 0.72f),
                        end = Offset(bx + br * 0.22f - tiltPx * 0.2f, by + br * 1.32f),
                        strokeWidth = 1.6.dp.toPx()
                    )

                    // Burner spark
                    val flameR = br * (0.16f + 0.05f * abs(sin(animTime * 12f)))
                    drawCircle(
                        color = inkBlack,
                        radius = flameR,
                        center = Offset(bx, by + br * 1.08f)
                    )

                    // Basket
                    drawRoundRect(
                        color = inkBlack,
                        topLeft = Offset(bx - br * 0.28f - tiltPx * 0.2f, by + br * 1.30f),
                        size = Size(br * 0.56f, br * 0.40f),
                        cornerRadius = CornerRadius(6f, 6f)
                    )

                    // Monochrome Striped Envelope
                    drawCircle(inkBlack, br, Offset(bx, by))
                    drawOval(
                        color = skyWhite,
                        topLeft = Offset(bx - br * 0.52f, by - br * 0.96f),
                        size = Size(br * 1.04f, br * 1.92f)
                    )
                    drawOval(
                        color = inkBlack,
                        topLeft = Offset(bx - br * 0.24f, by - br * 0.98f),
                        size = Size(br * 0.48f, br * 1.96f)
                    )
                    drawCircle(
                        color = inkBlack,
                        radius = br,
                        center = Offset(bx, by),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }

                if (!isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (isGameOver) "Storm Hit!" else "Sky Balloon",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (isGameOver) {
                                        "Score $score  •  Best $localBest"
                                    } else {
                                        "Slide or tap anywhere to glide. Collect diamond stars and shield bubbles."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = { startFlight() },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onSurface,
                                        contentColor = MaterialTheme.colorScheme.surface
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("balloon_play_button")
                                ) {
                                    Icon(
                                        imageVector = if (isGameOver) Icons.Rounded.Replay else Icons.Rounded.PlayArrow,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isGameOver) "Fly Again" else "Launch")
                                }
                            }
                        }
                    }
                }
            }
        }

        Text(
            text = "Drag or tap across the sky to steer effortlessly.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

package com.example.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.SoundEffects
import kotlin.random.Random

private data class DinoObstacle(
    val x: Float,
    val width: Float,
    val height: Float,
    val yOffsetFromGround: Float,
    val isBird: Boolean,
    val count: Int = 1
)

private data class DesertCloud(
    val x: Float,
    val yFraction: Float,
    val width: Float
)

private data class GroundBump(
    val x: Float,
    val width: Float,
    val yOffset: Float
)

@Composable
fun DinoDashGame(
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

    var dinoY by remember { mutableFloatStateOf(0f) }
    var dinoVelocity by remember { mutableFloatStateOf(0f) }
    var isDucking by remember { mutableStateOf(false) }
    var runTime by remember { mutableFloatStateOf(0f) }
    var distanceAcc by remember { mutableFloatStateOf(0f) }
    var nextMilestone by remember { mutableIntStateOf(100) }
    var spawnTimer by remember { mutableFloatStateOf(0.70f) }

    val obstacles = remember { mutableStateListOf<DinoObstacle>() }
    val clouds = remember {
        mutableStateListOf(
            DesertCloud(0.22f, 0.22f, 60f),
            DesertCloud(0.62f, 0.34f, 76f),
            DesertCloud(0.95f, 0.17f, 52f)
        )
    }
    val bumps = remember {
        mutableStateListOf<GroundBump>().apply {
            for (i in 0..20) {
                add(
                    GroundBump(
                        x = i * 32f + Random.nextFloat() * 14f,
                        width = 4f + Random.nextFloat() * 10f,
                        yOffset = 6f + Random.nextFloat() * 16f
                    )
                )
            }
        }
    }

    fun startNewRun() {
        obstacles.clear()
        dinoY = 0f
        dinoVelocity = 0f
        isDucking = false
        runTime = 0f
        distanceAcc = 0f
        score = 0
        nextMilestone = 100
        spawnTimer = 0.60f
        isGameOver = false
        isPlaying = true
    }

    fun triggerJump() {
        if (!isPlaying) {
            startNewRun()
            return
        }
        if (dinoY <= 2f) {
            isDucking = false
            dinoVelocity = 960f
            soundEffects.playJump()
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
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

                runTime += dt
                val speedMultiplier = 1f + (score / 500f).coerceAtMost(1.45f)
                val worldSpeed = 480f * speedMultiplier

                distanceAcc += dt * 18f * speedMultiplier
                val newScore = distanceAcc.toInt()
                if (newScore != score) {
                    score = newScore
                    if (score > localBest) localBest = score
                    if (score >= nextMilestone) {
                        nextMilestone += 100
                        soundEffects.playCoin()
                    }
                }

                val gravity = if (isDucking && dinoY > 0f) 4800f else 2550f
                if (dinoY > 0f || dinoVelocity > 0f) {
                    dinoY += dinoVelocity * dt
                    dinoVelocity -= gravity * dt
                    if (dinoY <= 0f) {
                        dinoY = 0f
                        dinoVelocity = 0f
                    }
                }

                for (i in bumps.indices) {
                    val b = bumps[i]
                    var nx = b.x - worldSpeed * dt * 0.85f
                    if (nx < -24f) nx += 640f
                    bumps[i] = b.copy(x = nx)
                }

                for (i in clouds.indices) {
                    val c = clouds[i]
                    var nx = c.x - dt * 0.07f
                    if (nx < -0.25f) nx = 1.2f
                    clouds[i] = c.copy(x = nx)
                }

                spawnTimer -= dt
                if (spawnTimer <= 0f) {
                    val allowBirds = score >= 160
                    val spawnBird = allowBirds && Random.nextFloat() < 0.28f
                    if (spawnBird) {
                        val heightLevel = when (Random.nextInt(3)) {
                            0 -> 28f
                            1 -> 58f
                            else -> 94f
                        }
                        obstacles.add(
                            DinoObstacle(
                                x = 1.12f,
                                width = 48f,
                                height = 30f,
                                yOffsetFromGround = heightLevel,
                                isBird = true
                            )
                        )
                    } else {
                        val clusterCount = if (score > 90 && Random.nextFloat() < 0.45f) {
                            if (Random.nextBoolean()) 2 else 3
                        } else {
                            1
                        }
                        val isTall = Random.nextFloat() < 0.5f
                        obstacles.add(
                            DinoObstacle(
                                x = 1.12f,
                                width = 24f * clusterCount + 6f,
                                height = if (isTall) 66f else 46f,
                                yOffsetFromGround = 0f,
                                isBird = false,
                                count = clusterCount
                            )
                        )
                    }
                    val minGap = (0.70f / speedMultiplier).coerceAtLeast(0.40f)
                    spawnTimer = minGap + Random.nextFloat() * 0.52f
                }

                val virtualWidth = 420f
                val ducked = isDucking && dinoY <= 2f
                val dinoLeft = 52f + 10f
                val dinoWidth = if (ducked) 58f else 44f
                val dinoHeight = if (ducked) 30f else 54f
                val dinoRight = dinoLeft + dinoWidth - 16f
                val dinoBottom = dinoY + 5f
                val dinoTop = dinoY + dinoHeight - 10f

                val iter = obstacles.listIterator()
                while (iter.hasNext()) {
                    val obs = iter.next()
                    val nextX = obs.x - (worldSpeed * dt) / virtualWidth
                    if (nextX < -0.25f) {
                        iter.remove()
                        continue
                    }
                    val updated = obs.copy(x = nextX)
                    iter.set(updated)

                    val obsLeft = nextX * virtualWidth + 6f
                    val obsRight = nextX * virtualWidth + updated.width - 6f
                    val obsBottom = updated.yOffsetFromGround + 5f
                    val obsTop = updated.yOffsetFromGround + updated.height - 6f

                    if (dinoRight > obsLeft && dinoLeft < obsRight &&
                        dinoTop > obsBottom && dinoBottom < obsTop
                    ) {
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

    val isNightPhase = (score / 500) % 2 == 1
    val paperBg = if (isNightPhase) Color(0xFF141416) else Color(0xFFFFFFFF)
    val inkColor = if (isNightPhase) Color(0xFFF3F4F6) else Color(0xFF18181B)
    val subtleInk = if (isNightPhase) Color(0xFF52525B) else Color(0xFFD4D4D8)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Compact HUD
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = "HI ${localBest.toString().padStart(5, '0')}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.onSurface
            ) {
                Text(
                    text = score.toString().padStart(5, '0'),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.surface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Full-Screen Play Canvas
        Surface(
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = { triggerJump() })
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { _, dragAmount ->
                                if (dragAmount > 12f) {
                                    isDucking = true
                                } else if (dragAmount < -12f) {
                                    isDucking = false
                                    triggerJump()
                                }
                            },
                            onDragEnd = { isDucking = false },
                            onDragCancel = { isDucking = false }
                        )
                    }
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(paperBg)
                ) {
                    val groundY = size.height * 0.78f
                    val unitScale = size.width / 420f

                    if (isNightPhase) {
                        drawCircle(
                            color = inkColor.copy(alpha = 0.85f),
                            radius = 16.dp.toPx(),
                            center = Offset(size.width * 0.82f, size.height * 0.16f)
                        )
                        drawCircle(
                            color = paperBg,
                            radius = 13.dp.toPx(),
                            center = Offset(size.width * 0.82f - 5.dp.toPx(), size.height * 0.16f - 2.dp.toPx())
                        )
                    }

                    clouds.forEach { cloud ->
                        val cx = cloud.x * size.width
                        val cy = cloud.yFraction * size.height
                        val cw = cloud.width * unitScale
                        drawRect(subtleInk, Offset(cx, cy), Size(cw, cw * 0.22f))
                        drawRect(subtleInk, Offset(cx + cw * 0.22f, cy - cw * 0.14f), Size(cw * 0.50f, cw * 0.18f))
                    }

                    drawLine(
                        color = inkColor,
                        start = Offset(0f, groundY),
                        end = Offset(size.width, groundY),
                        strokeWidth = 2.dp.toPx()
                    )
                    bumps.forEach { bump ->
                        val bx = bump.x * unitScale
                        if (bx in -20f..size.width) {
                            drawRect(
                                color = inkColor.copy(alpha = 0.45f),
                                topLeft = Offset(bx, groundY + bump.yOffset * unitScale),
                                size = Size(bump.width * unitScale, 2.dp.toPx())
                            )
                        }
                    }

                    obstacles.forEach { obs ->
                        val ox = obs.x * size.width
                        val ow = obs.width * unitScale
                        val oh = obs.height * unitScale
                        val oy = groundY - (obs.yOffsetFromGround * unitScale) - oh

                        if (obs.isBird) {
                            drawPixelBird(
                                x = ox,
                                y = oy,
                                w = ow,
                                h = oh,
                                flapUp = ((runTime * 7f).toInt() % 2 == 0),
                                color = inkColor
                            )
                        } else {
                            val singleW = ow / obs.count
                            for (c in 0 until obs.count) {
                                drawPixelCactus(
                                    x = ox + c * singleW,
                                    y = oy,
                                    w = singleW * 0.92f,
                                    h = if (c == 1 && obs.count > 2) oh * 0.8f else oh,
                                    groundY = groundY,
                                    color = inkColor
                                )
                            }
                        }
                    }

                    val dx = 52f * unitScale
                    val ducked = isDucking && dinoY <= 2f
                    val dw = (if (ducked) 58f else 44f) * unitScale
                    val dh = (if (ducked) 30f else 54f) * unitScale
                    val dy = groundY - (dinoY * unitScale) - dh
                    val strideFrame = ((runTime * 12f).toInt() % 2)

                    drawPixelDino(
                        x = dx,
                        y = dy,
                        w = dw,
                        h = dh,
                        isDucking = ducked,
                        isAirborne = dinoY > 2f,
                        strideFrame = strideFrame,
                        inkColor = inkColor,
                        eyeColor = paperBg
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
                                    text = if (isGameOver) "GAME OVER" else "Dino Dash",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (isGameOver) {
                                        "Score $score  •  Best $localBest"
                                    } else {
                                        "Tap anywhere to jump or hold Duck below to crouch."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(18.dp))
                                Button(
                                    onClick = { startNewRun() },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onSurface,
                                        contentColor = MaterialTheme.colorScheme.surface
                                    ),
                                    modifier = Modifier
                                        .height(54.dp)
                                        .testTag("dino_play_button")
                                ) {
                                    Icon(
                                        imageVector = if (isGameOver) Icons.Rounded.Replay else Icons.Rounded.PlayArrow,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isGameOver) "Play Again" else "Start Run",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Large Instant Touch-Down Controls
        var duckPressed by remember { mutableStateOf(false) }
        var jumpPressed by remember { mutableStateOf(false) }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (duckPressed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .weight(1f)
                    .height(72.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                duckPressed = true
                                isDucking = true
                                tryAwaitRelease()
                                isDucking = false
                                duckPressed = false
                            }
                        )
                    }
                    .testTag("dino_duck_button")
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = "Duck",
                        tint = if (duckPressed) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "DUCK",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (duckPressed) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (jumpPressed) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .weight(1f)
                    .height(72.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                jumpPressed = true
                                triggerJump()
                                tryAwaitRelease()
                                jumpPressed = false
                            }
                        )
                    }
                    .testTag("dino_jump_button")
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = "Jump",
                        tint = if (jumpPressed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isPlaying) "JUMP" else "START",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (jumpPressed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surface
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawPixelDino(
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    isDucking: Boolean,
    isAirborne: Boolean,
    strideFrame: Int,
    inkColor: Color,
    eyeColor: Color
) {
    if (isDucking) {
        drawRect(inkColor, Offset(x, y + h * 0.25f), Size(w * 0.62f, h * 0.48f))
        drawRect(inkColor, Offset(x + w * 0.56f, y + h * 0.08f), Size(w * 0.42f, h * 0.46f))
        drawRect(inkColor, Offset(x - w * 0.14f, y + h * 0.30f), Size(w * 0.18f, h * 0.22f))
        drawRect(eyeColor, Offset(x + w * 0.74f, y + h * 0.18f), Size(w * 0.08f, h * 0.14f))
        val leg1H = if (strideFrame == 0) h * 0.30f else h * 0.16f
        val leg2H = if (strideFrame == 1) h * 0.30f else h * 0.16f
        drawRect(inkColor, Offset(x + w * 0.20f, y + h * 0.70f), Size(w * 0.12f, leg1H))
        drawRect(inkColor, Offset(x + w * 0.42f, y + h * 0.70f), Size(w * 0.12f, leg2H))
    } else {
        drawRect(inkColor, Offset(x + w * 0.44f, y), Size(w * 0.54f, h * 0.30f))
        drawRect(inkColor, Offset(x + w * 0.44f, y + h * 0.28f), Size(w * 0.38f, h * 0.08f))
        drawRect(eyeColor, Offset(x + w * 0.60f, y + h * 0.08f), Size(w * 0.12f, h * 0.10f))
        drawRect(inkColor, Offset(x + w * 0.36f, y + h * 0.26f), Size(w * 0.32f, h * 0.24f))
        drawRect(inkColor, Offset(x + w * 0.14f, y + h * 0.38f), Size(w * 0.52f, h * 0.36f))
        drawRect(inkColor, Offset(x + w * 0.66f, y + h * 0.46f), Size(w * 0.18f, h * 0.09f))
        drawRect(inkColor, Offset(x - w * 0.08f, y + h * 0.36f), Size(w * 0.24f, h * 0.20f))
        drawRect(inkColor, Offset(x - w * 0.16f, y + h * 0.28f), Size(w * 0.12f, h * 0.16f))
        val leftH = if (isAirborne || strideFrame == 0) h * 0.26f else h * 0.14f
        val rightH = if (isAirborne || strideFrame == 1) h * 0.26f else h * 0.14f
        drawRect(inkColor, Offset(x + w * 0.22f, y + h * 0.74f), Size(w * 0.14f, leftH))
        drawRect(inkColor, Offset(x + w * 0.46f, y + h * 0.74f), Size(w * 0.14f, rightH))
    }
}

private fun DrawScope.drawPixelCactus(
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    groundY: Float,
    color: Color
) {
    val top = groundY - h
    val stemW = w * 0.36f
    val stemX = x + (w - stemW) / 2f
    drawRect(color, Offset(stemX, top), Size(stemW, h))
    drawRect(color, Offset(x, top + h * 0.28f), Size(w * 0.24f, h * 0.30f))
    drawRect(color, Offset(x, top + h * 0.48f), Size(stemX - x, h * 0.12f))
    drawRect(color, Offset(x + w * 0.76f, top + h * 0.18f), Size(w * 0.24f, h * 0.32f))
    drawRect(color, Offset(stemX + stemW, top + h * 0.40f), Size(x + w * 0.76f - (stemX + stemW), h * 0.12f))
}

private fun DrawScope.drawPixelBird(
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    flapUp: Boolean,
    color: Color
) {
    drawRect(color, Offset(x, y + h * 0.38f), Size(w * 0.28f, h * 0.24f))
    drawRect(color, Offset(x + w * 0.24f, y + h * 0.42f), Size(w * 0.56f, h * 0.26f))
    drawRect(color, Offset(x + w * 0.78f, y + h * 0.48f), Size(w * 0.22f, h * 0.14f))
    if (flapUp) {
        drawRect(color, Offset(x + w * 0.34f, y), Size(w * 0.26f, h * 0.44f))
    } else {
        drawRect(color, Offset(x + w * 0.34f, y + h * 0.64f), Size(w * 0.26f, h * 0.42f))
    }
}

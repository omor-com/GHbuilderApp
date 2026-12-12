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
import androidx.compose.material3.OutlinedButton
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
    var spawnTimer by remember { mutableFloatStateOf(0.75f) }

    val obstacles = remember { mutableStateListOf<DinoObstacle>() }
    val clouds = remember {
        mutableStateListOf(
            DesertCloud(0.22f, 0.22f, 54f),
            DesertCloud(0.62f, 0.34f, 68f),
            DesertCloud(0.95f, 0.17f, 46f)
        )
    }
    val bumps = remember {
        mutableStateListOf<GroundBump>().apply {
            for (i in 0..18) {
                add(
                    GroundBump(
                        x = i * 32f + Random.nextFloat() * 14f,
                        width = 4f + Random.nextFloat() * 10f,
                        yOffset = 6f + Random.nextFloat() * 14f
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
        spawnTimer = 0.65f
        isGameOver = false
        isPlaying = true
    }

    fun triggerJump() {
        if (!isPlaying) {
            startNewRun()
            return
        }
        if (dinoY <= 1.5f) {
            isDucking = false
            dinoVelocity = 920f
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

                // Responsive Chrome-style gravity + fast-fall when ducking
                val gravity = if (isDucking && dinoY > 0f) 4600f else 2550f
                if (dinoY > 0f || dinoVelocity > 0f) {
                    dinoY += dinoVelocity * dt
                    dinoVelocity -= gravity * dt
                    if (dinoY <= 0f) {
                        dinoY = 0f
                        dinoVelocity = 0f
                    }
                }

                // Scroll ground bumps smoothly
                for (i in bumps.indices) {
                    val b = bumps[i]
                    var nx = b.x - worldSpeed * dt * 0.85f
                    if (nx < -24f) nx += 600f
                    bumps[i] = b.copy(x = nx)
                }

                // Parallax clouds
                for (i in clouds.indices) {
                    val c = clouds[i]
                    var nx = c.x - dt * 0.07f
                    if (nx < -0.25f) nx = 1.2f
                    clouds[i] = c.copy(x = nx)
                }

                // Obstacle spawning
                spawnTimer -= dt
                if (spawnTimer <= 0f) {
                    val allowBirds = score >= 160
                    val spawnBird = allowBirds && Random.nextFloat() < 0.28f
                    if (spawnBird) {
                        val heightLevel = when (Random.nextInt(3)) {
                            0 -> 26f
                            1 -> 54f
                            else -> 88f
                        }
                        obstacles.add(
                            DinoObstacle(
                                x = 1.12f,
                                width = 44f,
                                height = 28f,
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
                                width = 22f * clusterCount + 6f,
                                height = if (isTall) 62f else 42f,
                                yOffsetFromGround = 0f,
                                isBird = false,
                                count = clusterCount
                            )
                        )
                    }
                    val minGap = (0.72f / speedMultiplier).coerceAtLeast(0.42f)
                    spawnTimer = minGap + Random.nextFloat() * 0.55f
                }

                // Forgiving hitboxes for crisp fair gameplay
                val virtualWidth = 420f
                val ducked = isDucking && dinoY <= 2f
                val dinoLeft = 56f + 8f
                val dinoWidth = if (ducked) 52f else 38f
                val dinoHeight = if (ducked) 26f else 48f
                val dinoRight = dinoLeft + dinoWidth - 14f
                val dinoBottom = dinoY + 4f
                val dinoTop = dinoY + dinoHeight - 8f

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
                    val obsBottom = updated.yOffsetFromGround + 4f
                    val obsTop = updated.yOffsetFromGround + updated.height - 5f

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
                    text = "HI ${localBest.toString().padStart(5, '0')}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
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
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        // Play Canvas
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
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = { triggerJump() })
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { _, dragAmount ->
                                if (dragAmount > 14f) {
                                    isDucking = true
                                } else if (dragAmount < -14f) {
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

                    // Night stars & crescent moon
                    if (isNightPhase) {
                        drawCircle(
                            color = inkColor.copy(alpha = 0.85f),
                            radius = 14.dp.toPx(),
                            center = Offset(size.width * 0.82f, size.height * 0.18f)
                        )
                        drawCircle(
                            color = paperBg,
                            radius = 11.dp.toPx(),
                            center = Offset(size.width * 0.82f - 5.dp.toPx(), size.height * 0.18f - 2.dp.toPx())
                        )
                    }

                    // Minimalist Pixel Clouds
                    clouds.forEach { cloud ->
                        val cx = cloud.x * size.width
                        val cy = cloud.yFraction * size.height
                        val cw = cloud.width * unitScale
                        drawRect(
                            color = subtleInk,
                            topLeft = Offset(cx, cy),
                            size = Size(cw, cw * 0.22f)
                        )
                        drawRect(
                            color = subtleInk,
                            topLeft = Offset(cx + cw * 0.22f, cy - cw * 0.14f),
                            size = Size(cw * 0.50f, cw * 0.18f)
                        )
                    }

                    // Horizon Line & Ground Bumps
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

                    // Obstacles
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

                    // Pixel Dinosaur
                    val dx = 56f * unitScale
                    val ducked = isDucking && dinoY <= 2f
                    val dw = (if (ducked) 54f else 38f) * unitScale
                    val dh = (if (ducked) 28f else 48f) * unitScale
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
                                        "Tap anywhere to jump. Swipe down or hold Duck to crouch."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = { startNewRun() },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onSurface,
                                        contentColor = MaterialTheme.colorScheme.surface
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("dino_play_button")
                                ) {
                                    Icon(
                                        imageVector = if (isGameOver) Icons.Rounded.Replay else Icons.Rounded.PlayArrow,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isGameOver) "Play Again" else "Start Run")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Tactile Monochrome Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = {},
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                isDucking = true
                                tryAwaitRelease()
                                isDucking = false
                            }
                        )
                    }
                    .testTag("dino_duck_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(imageVector = Icons.Rounded.ArrowDownward, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Duck")
            }

            Button(
                onClick = { triggerJump() },
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .testTag("dino_jump_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onSurface,
                    contentColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Icon(imageVector = Icons.Rounded.ArrowUpward, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isPlaying) "Jump" else "Start")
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
        // Sleek crouched runner silhouette
        drawRect(inkColor, Offset(x, y + h * 0.25f), Size(w * 0.62f, h * 0.48f))
        drawRect(inkColor, Offset(x + w * 0.56f, y + h * 0.08f), Size(w * 0.42f, h * 0.46f))
        drawRect(inkColor, Offset(x - w * 0.14f, y + h * 0.30f), Size(w * 0.18f, h * 0.22f))
        drawRect(eyeColor, Offset(x + w * 0.74f, y + h * 0.18f), Size(w * 0.08f, h * 0.14f))
        val leg1H = if (strideFrame == 0) h * 0.30f else h * 0.16f
        val leg2H = if (strideFrame == 1) h * 0.30f else h * 0.16f
        drawRect(inkColor, Offset(x + w * 0.20f, y + h * 0.70f), Size(w * 0.12f, leg1H))
        drawRect(inkColor, Offset(x + w * 0.42f, y + h * 0.70f), Size(w * 0.12f, leg2H))
    } else {
        // Classic Pixel T-Rex
        // Head + Snout
        drawRect(inkColor, Offset(x + w * 0.44f, y), Size(w * 0.54f, h * 0.30f))
        drawRect(inkColor, Offset(x + w * 0.44f, y + h * 0.28f), Size(w * 0.38f, h * 0.08f))
        // Eye
        drawRect(eyeColor, Offset(x + w * 0.60f, y + h * 0.08f), Size(w * 0.12f, h * 0.10f))
        // Neck & Torso
        drawRect(inkColor, Offset(x + w * 0.36f, y + h * 0.26f), Size(w * 0.32f, h * 0.24f))
        drawRect(inkColor, Offset(x + w * 0.14f, y + h * 0.38f), Size(w * 0.52f, h * 0.36f))
        // Tiny Arm
        drawRect(inkColor, Offset(x + w * 0.66f, y + h * 0.46f), Size(w * 0.18f, h * 0.09f))
        // Tail
        drawRect(inkColor, Offset(x - w * 0.08f, y + h * 0.36f), Size(w * 0.24f, h * 0.20f))
        drawRect(inkColor, Offset(x - w * 0.16f, y + h * 0.28f), Size(w * 0.12f, h * 0.16f))
        // Animated Legs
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
    // Left arm
    drawRect(color, Offset(x, top + h * 0.28f), Size(w * 0.24f, h * 0.30f))
    drawRect(color, Offset(x, top + h * 0.48f), Size(stemX - x, h * 0.12f))
    // Right arm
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
    // Head & beak
    drawRect(color, Offset(x, y + h * 0.38f), Size(w * 0.28f, h * 0.24f))
    // Body
    drawRect(color, Offset(x + w * 0.24f, y + h * 0.42f), Size(w * 0.56f, h * 0.26f))
    // Tail
    drawRect(color, Offset(x + w * 0.78f, y + h * 0.48f), Size(w * 0.22f, h * 0.14f))
    // Flapping wing
    if (flapUp) {
        drawRect(color, Offset(x + w * 0.34f, y), Size(w * 0.26f, h * 0.44f))
    } else {
        drawRect(color, Offset(x + w * 0.34f, y + h * 0.64f), Size(w * 0.26f, h * 0.42f))
    }
}

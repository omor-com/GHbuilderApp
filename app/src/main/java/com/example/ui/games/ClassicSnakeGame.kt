package com.example.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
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
import kotlin.math.sin
import kotlin.random.Random

private enum class SnakeDir { UP, DOWN, LEFT, RIGHT }

private data class GridPoint(val x: Int, val y: Int)

@Composable
fun ClassicSnakeGame(
    bestScore: Int,
    soundEffects: SoundEffects,
    onScoreCommitted: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridSize = 18
    val haptics = LocalHapticFeedback.current

    var snake by remember {
        mutableStateOf(listOf(GridPoint(9, 9), GridPoint(8, 9), GridPoint(7, 9)))
    }
    var prevSnake by remember {
        mutableStateOf(listOf(GridPoint(9, 9), GridPoint(8, 9), GridPoint(7, 9)))
    }
    var currentDir by remember { mutableStateOf(SnakeDir.RIGHT) }
    val dirQueue = remember { mutableStateListOf<SnakeDir>() }

    var food by remember { mutableStateOf(GridPoint(14, 9)) }
    var bonusStar by remember { mutableStateOf<GridPoint?>(null) }
    var bonusTicksLeft by remember { mutableIntStateOf(0) }

    var isPlaying by remember { mutableStateOf(false) }
    var isGameOver by remember { mutableStateOf(false) }
    var score by remember { mutableIntStateOf(0) }
    var localBest by remember(bestScore) { mutableIntStateOf(bestScore) }
    var stepProgress by remember { mutableFloatStateOf(1f) }
    var pulseTime by remember { mutableFloatStateOf(0f) }

    fun spawnPoint(occupied: List<GridPoint>): GridPoint {
        val occupiedSet = occupied.toSet()
        val free = buildList {
            for (x in 0 until gridSize) {
                for (y in 0 until gridSize) {
                    val p = GridPoint(x, y)
                    if (p !in occupiedSet) add(p)
                }
            }
        }
        return if (free.isEmpty()) GridPoint(0, 0) else free[Random.nextInt(free.size)]
    }

    fun startNewGame() {
        val initial = listOf(GridPoint(9, 9), GridPoint(8, 9), GridPoint(7, 9))
        snake = initial
        prevSnake = initial
        currentDir = SnakeDir.RIGHT
        dirQueue.clear()
        food = spawnPoint(initial)
        bonusStar = null
        bonusTicksLeft = 0
        score = 0
        stepProgress = 1f
        isGameOver = false
        isPlaying = true
    }

    fun isOpposite(a: SnakeDir, b: SnakeDir): Boolean = when (a) {
        SnakeDir.UP -> b == SnakeDir.DOWN
        SnakeDir.DOWN -> b == SnakeDir.UP
        SnakeDir.LEFT -> b == SnakeDir.RIGHT
        SnakeDir.RIGHT -> b == SnakeDir.LEFT
    }

    fun requestDir(next: SnakeDir) {
        val lastPlanned = dirQueue.lastOrNull() ?: currentDir
        if (next != lastPlanned && !isOpposite(next, lastPlanned) && dirQueue.size < 2) {
            dirQueue.add(next)
        }
    }

    // Smooth 60fps interpolated step engine
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var lastNanos = 0L
        var stepTimer = 0f

        while (isPlaying) {
            withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    return@withFrameNanos
                }
                val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.04f)
                lastNanos = frameNanos

                pulseTime += dt * 4f
                val stepDuration = (0.165f - (score / 25) * 0.004f).coerceAtLeast(0.082f)
                stepTimer += dt

                while (stepTimer >= stepDuration && isPlaying) {
                    stepTimer -= stepDuration
                    if (dirQueue.isNotEmpty()) {
                        currentDir = dirQueue.removeAt(0)
                    }

                    val head = snake.first()
                    val nextHead = when (currentDir) {
                        SnakeDir.UP -> GridPoint(head.x, head.y - 1)
                        SnakeDir.DOWN -> GridPoint(head.x, head.y + 1)
                        SnakeDir.LEFT -> GridPoint(head.x - 1, head.y)
                        SnakeDir.RIGHT -> GridPoint(head.x + 1, head.y)
                    }

                    val hitWall = nextHead.x !in 0 until gridSize || nextHead.y !in 0 until gridSize
                    val ateFood = nextHead == food
                    val bodyToCheck = if (ateFood) snake else snake.dropLast(1)
                    val hitSelf = nextHead in bodyToCheck

                    if (hitWall || hitSelf) {
                        isPlaying = false
                        isGameOver = true
                        soundEffects.playGameOver()
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onScoreCommitted(score)
                        return@withFrameNanos
                    }

                    prevSnake = snake
                    val updatedSnake = buildList {
                        add(nextHead)
                        addAll(if (ateFood) snake else snake.dropLast(1))
                    }
                    snake = updatedSnake

                    if (ateFood) {
                        score += 10
                        if (score > localBest) localBest = score
                        soundEffects.playCoin()
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        food = spawnPoint(updatedSnake)
                        if (bonusStar == null && score % 50 == 0) {
                            bonusStar = spawnPoint(updatedSnake + food)
                            bonusTicksLeft = 36
                        }
                    }

                    if (bonusStar != null && nextHead == bonusStar) {
                        score += 30
                        if (score > localBest) localBest = score
                        soundEffects.playMerge()
                        bonusStar = null
                        bonusTicksLeft = 0
                    } else if (bonusStar != null) {
                        bonusTicksLeft -= 1
                        if (bonusTicksLeft <= 0) {
                            bonusStar = null
                        }
                    }
                }

                stepProgress = (stepTimer / stepDuration).coerceIn(0f, 1f)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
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

        // Crisp Monochrome Board
        Surface(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .weight(1f, fill = false)
                .widthIn(max = 420.dp)
                .aspectRatio(1f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
                    .pointerInput(isPlaying) {
                        var totalDx = 0f
                        var totalDy = 0f
                        var handled = false
                        detectDragGestures(
                            onDragStart = {
                                totalDx = 0f
                                totalDy = 0f
                                handled = false
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                if (!isPlaying || handled) return@detectDragGestures
                                totalDx += dragAmount.x
                                totalDy += dragAmount.y
                                val threshold = 24f
                                if (abs(totalDx) > threshold || abs(totalDy) > threshold) {
                                    handled = true
                                    if (abs(totalDx) > abs(totalDy)) {
                                        requestDir(if (totalDx > 0) SnakeDir.RIGHT else SnakeDir.LEFT)
                                    } else {
                                        requestDir(if (totalDy > 0) SnakeDir.DOWN else SnakeDir.UP)
                                    }
                                }
                            }
                        )
                    }
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFFFFFFF))
                ) {
                    val cell = size.width / gridSize
                    val inkBlack = Color(0xFF141416)
                    val gridLine = Color(0xFFF1F3F4)

                    for (i in 1 until gridSize) {
                        val pos = i * cell
                        drawLine(gridLine, Offset(pos, 0f), Offset(pos, size.height), strokeWidth = 1f)
                        drawLine(gridLine, Offset(0f, pos), Offset(size.width, pos), strokeWidth = 1f)
                    }

                    // Food orb
                    val fx = (food.x + 0.5f) * cell
                    val fy = (food.y + 0.5f) * cell
                    val pulse = 1f + 0.14f * sin(pulseTime)
                    drawCircle(
                        color = inkBlack.copy(alpha = 0.14f),
                        radius = cell * 0.44f * pulse,
                        center = Offset(fx, fy)
                    )
                    drawCircle(
                        color = inkBlack,
                        radius = cell * 0.32f,
                        center = Offset(fx, fy)
                    )

                    // Bonus diamond
                    bonusStar?.let { star ->
                        val bx = (star.x + 0.5f) * cell
                        val by = (star.y + 0.5f) * cell
                        drawCircle(
                            color = BrandCobalt.copy(alpha = 0.18f),
                            radius = cell * 0.48f * pulse,
                            center = Offset(bx, by)
                        )
                        drawCircle(
                            color = BrandCobalt,
                            radius = cell * 0.34f,
                            center = Offset(bx, by),
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                    }

                    // Interpolated smooth snake segments
                    snake.forEachIndexed { index, pt ->
                        val prevPt = prevSnake.getOrNull(index) ?: pt
                        val interpX = prevPt.x + (pt.x - prevPt.x) * stepProgress
                        val interpY = prevPt.y + (pt.y - prevPt.y) * stepProgress
                        val pad = cell * 0.08f
                        val segAlpha = if (index == 0) 1f else (1f - index * 0.025f).coerceAtLeast(0.45f)

                        drawRoundRect(
                            color = inkBlack.copy(alpha = segAlpha),
                            topLeft = Offset(interpX * cell + pad, interpY * cell + pad),
                            size = Size(cell - pad * 2, cell - pad * 2),
                            cornerRadius = CornerRadius(cell * 0.32f, cell * 0.32f)
                        )

                        if (index == 0) {
                            val cx = (interpX + 0.5f) * cell
                            val cy = (interpY + 0.5f) * cell
                            val eyeR = cell * 0.09f
                            val eyeDelta = cell * 0.17f
                            when (currentDir) {
                                SnakeDir.UP, SnakeDir.DOWN -> {
                                    val ey = cy + (if (currentDir == SnakeDir.UP) -eyeDelta * 0.6f else eyeDelta * 0.6f)
                                    drawCircle(Color.White, eyeR, Offset(cx - eyeDelta, ey))
                                    drawCircle(Color.White, eyeR, Offset(cx + eyeDelta, ey))
                                }
                                SnakeDir.LEFT, SnakeDir.RIGHT -> {
                                    val ex = cx + (if (currentDir == SnakeDir.LEFT) -eyeDelta * 0.6f else eyeDelta * 0.6f)
                                    drawCircle(Color.White, eyeR, Offset(ex, cy - eyeDelta))
                                    drawCircle(Color.White, eyeR, Offset(ex, cy + eyeDelta))
                                }
                            }
                        }
                    }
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
                                modifier = Modifier.padding(horizontal = 26.dp, vertical = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (isGameOver) "Game Over" else "Classic Snake",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (isGameOver) {
                                        "Score $score  •  Best $localBest"
                                    } else {
                                        "Swipe anywhere or use the directional pad."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = { startNewGame() },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onSurface,
                                        contentColor = MaterialTheme.colorScheme.surface
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("snake_play_button")
                                ) {
                                    Icon(
                                        imageVector = if (isGameOver) Icons.Rounded.Replay else Icons.Rounded.PlayArrow,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isGameOver) "Play Again" else "Start Game")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Tactile Monochrome D-Pad
        val padColors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledTonalIconButton(
                onClick = { requestDir(SnakeDir.UP) },
                colors = padColors,
                modifier = Modifier
                    .size(54.dp)
                    .testTag("snake_up_button")
            ) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move Up")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                FilledTonalIconButton(
                    onClick = { requestDir(SnakeDir.LEFT) },
                    colors = padColors,
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("snake_left_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Move Left")
                }
                FilledTonalIconButton(
                    onClick = { requestDir(SnakeDir.DOWN) },
                    colors = padColors,
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("snake_down_button")
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move Down")
                }
                FilledTonalIconButton(
                    onClick = { requestDir(SnakeDir.RIGHT) },
                    colors = padColors,
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("snake_right_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Move Right")
                }
            }
        }
    }
}

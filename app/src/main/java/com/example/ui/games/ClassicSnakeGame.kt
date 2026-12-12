package com.example.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.SoundEffects
import com.example.ui.theme.BrandCobalt
import kotlin.math.abs
import kotlin.math.floor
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
    val cols = 16
    val haptics = LocalHapticFeedback.current

    var rows by remember { mutableIntStateOf(20) }
    var snake by remember {
        mutableStateOf(listOf(GridPoint(8, 10), GridPoint(7, 10), GridPoint(6, 10)))
    }
    var prevSnake by remember {
        mutableStateOf(listOf(GridPoint(8, 10), GridPoint(7, 10), GridPoint(6, 10)))
    }
    var currentDir by remember { mutableStateOf(SnakeDir.RIGHT) }
    val dirQueue = remember { mutableStateListOf<SnakeDir>() }

    var food by remember { mutableStateOf(GridPoint(12, 10)) }
    var bonusStar by remember { mutableStateOf<GridPoint?>(null) }
    var bonusTicksLeft by remember { mutableIntStateOf(0) }

    var isPlaying by remember { mutableStateOf(false) }
    var isGameOver by remember { mutableStateOf(false) }
    var score by remember { mutableIntStateOf(0) }
    var localBest by remember(bestScore) { mutableIntStateOf(bestScore) }
    var stepProgress by remember { mutableFloatStateOf(1f) }
    var pulseTime by remember { mutableFloatStateOf(0f) }

    fun spawnPoint(occupied: List<GridPoint>, rowCount: Int): GridPoint {
        val occupiedSet = occupied.toSet()
        val free = buildList {
            for (x in 0 until cols) {
                for (y in 0 until rowCount) {
                    val p = GridPoint(x, y)
                    if (p !in occupiedSet) add(p)
                }
            }
        }
        return if (free.isEmpty()) GridPoint(0, 0) else free[Random.nextInt(free.size)]
    }

    fun startNewGame() {
        val centerY = (rows / 2).coerceIn(2, rows - 3)
        val initial = listOf(GridPoint(7, centerY), GridPoint(6, centerY), GridPoint(5, centerY))
        snake = initial
        prevSnake = initial
        currentDir = SnakeDir.RIGHT
        dirQueue.clear()
        food = spawnPoint(initial, rows)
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
        if (!isPlaying) return
        val lastPlanned = dirQueue.lastOrNull() ?: currentDir
        if (next != lastPlanned && !isOpposite(next, lastPlanned) && dirQueue.size < 3) {
            dirQueue.add(next)
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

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
                val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.035f)
                lastNanos = frameNanos

                pulseTime += dt * 4.5f
                val stepDuration = (0.155f - (score / 30) * 0.004f).coerceAtLeast(0.080f)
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

                    val hitWall = nextHead.x !in 0 until cols || nextHead.y !in 0 until rows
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
                        food = spawnPoint(updatedSnake, rows)
                        if (bonusStar == null && score % 50 == 0) {
                            bonusStar = spawnPoint(updatedSnake + food, rows)
                            bonusTicksLeft = 40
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
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Ultra-compact HUD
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
                    text = "BEST $localBest",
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
                    text = "SCORE $score",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.surface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Full-screen dynamically sized rectangular board
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val cellSizeDp = maxWidth / cols
            val computedRows = floor(maxHeight / cellSizeDp).toInt().coerceIn(14, 28)
            if (computedRows != rows && !isPlaying) {
                rows = computedRows
            }

            val boardW = cellSizeDp * cols
            val boardH = cellSizeDp * rows

            Surface(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.size(width = boardW, height = boardH)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(18.dp))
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
                                    val threshold = 18f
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
                        val cell = size.width / cols
                        val inkBlack = Color(0xFF141416)
                        val gridLine = Color(0xFFF1F3F4)

                        for (x in 1 until cols) {
                            val px = x * cell
                            drawLine(gridLine, Offset(px, 0f), Offset(px, size.height), strokeWidth = 1f)
                        }
                        for (y in 1 until rows) {
                            val py = y * cell
                            drawLine(gridLine, Offset(0f, py), Offset(size.width, py), strokeWidth = 1f)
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
                            radius = cell * 0.34f,
                            center = Offset(fx, fy)
                        )

                        // Bonus orb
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
                                radius = cell * 0.36f,
                                center = Offset(bx, by),
                                style = Stroke(width = 2.5.dp.toPx())
                            )
                        }

                        // Interpolated smooth snake
                        snake.forEachIndexed { index, pt ->
                            val prevPt = prevSnake.getOrNull(index) ?: pt
                            val interpX = prevPt.x + (pt.x - prevPt.x) * stepProgress
                            val interpY = prevPt.y + (pt.y - prevPt.y) * stepProgress
                            val pad = cell * 0.06f
                            val segAlpha = if (index == 0) 1f else (1f - index * 0.02f).coerceAtLeast(0.48f)

                            drawRoundRect(
                                color = inkBlack.copy(alpha = segAlpha),
                                topLeft = Offset(interpX * cell + pad, interpY * cell + pad),
                                size = Size(cell - pad * 2, cell - pad * 2),
                                cornerRadius = CornerRadius(cell * 0.34f, cell * 0.34f)
                            )

                            if (index == 0) {
                                val cx = (interpX + 0.5f) * cell
                                val cy = (interpY + 0.5f) * cell
                                val eyeR = cell * 0.10f
                                val eyeDelta = cell * 0.18f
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
                                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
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
                                            "Swipe the board or tap the large arrow pads below."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
                                    Button(
                                        onClick = { startNewGame() },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.onSurface,
                                            contentColor = MaterialTheme.colorScheme.surface
                                        ),
                                        modifier = Modifier
                                            .height(54.dp)
                                            .testTag("snake_play_button")
                                    ) {
                                        Icon(
                                            imageVector = if (isGameOver) Icons.Rounded.Replay else Icons.Rounded.PlayArrow,
                                            contentDescription = null
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isGameOver) "Play Again" else "Start Game",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Large Ergonomic Touch-Down Arcade D-Pad
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SnakeControlPad(
                icon = Icons.Rounded.KeyboardArrowUp,
                contentDescription = "Move Up",
                onTouchDown = { requestDir(SnakeDir.UP) },
                modifier = Modifier
                    .fillMaxWidth(0.36f)
                    .height(64.dp)
                    .testTag("snake_up_button")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SnakeControlPad(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "Move Left",
                    onTouchDown = { requestDir(SnakeDir.LEFT) },
                    modifier = Modifier
                        .weight(1f)
                        .height(68.dp)
                        .testTag("snake_left_button")
                )
                SnakeControlPad(
                    icon = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Move Down",
                    onTouchDown = { requestDir(SnakeDir.DOWN) },
                    modifier = Modifier
                        .weight(1f)
                        .height(68.dp)
                        .testTag("snake_down_button")
                )
                SnakeControlPad(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Move Right",
                    onTouchDown = { requestDir(SnakeDir.RIGHT) },
                    modifier = Modifier
                        .weight(1f)
                        .height(68.dp)
                        .testTag("snake_right_button")
                )
            }
        }
    }
}

@Composable
private fun SnakeControlPad(
    icon: ImageVector,
    contentDescription: String,
    onTouchDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (pressed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onTouchDown()
                        tryAwaitRelease()
                        pressed = false
                    }
                )
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (pressed) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(38.dp)
            )
        }
    }
}

package com.example.ui.games

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SoundEffects
import com.example.ui.theme.BrandCobalt
import kotlin.math.abs
import kotlin.random.Random

private enum class MoveDir { LEFT, RIGHT, UP, DOWN }

@Composable
fun Merge2048Game(
    bestScore: Int,
    soundEffects: SoundEffects,
    onScoreCommitted: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current

    var board by remember { mutableStateOf(createInitial2048Board()) }
    var previousBoard by remember { mutableStateOf<List<Int>?>(null) }
    var previousScore by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var localBest by remember(bestScore) { mutableIntStateOf(bestScore) }
    var hasWon2048 by remember { mutableStateOf(false) }
    var continueAfterWin by remember { mutableStateOf(false) }
    var isGameOver by remember { mutableStateOf(false) }

    fun resetGame() {
        board = createInitial2048Board()
        previousBoard = null
        previousScore = 0
        score = 0
        hasWon2048 = false
        continueAfterWin = false
        isGameOver = false
    }

    fun applyMove(dir: MoveDir) {
        if (isGameOver || (hasWon2048 && !continueAfterWin)) return

        val (nextBoard, gained, moved, merged) = slide2048Board(board, dir)
        if (!moved) return

        previousBoard = board
        previousScore = score

        val spawnedBoard = spawnTile(nextBoard)
        board = spawnedBoard
        score += gained
        if (score > localBest) {
            localBest = score
            onScoreCommitted(localBest)
        }

        if (merged) {
            soundEffects.playMerge()
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }

        if (!hasWon2048 && spawnedBoard.any { it >= 2048 }) {
            hasWon2048 = true
            soundEffects.playOnlineRestored()
        } else if (!hasMovesLeft(spawnedBoard)) {
            isGameOver = true
            soundEffects.playGameOver()
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onScoreCommitted(score)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.onSurface
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "SCORE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                        )
                        Text(
                            text = "$score",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.surface
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "BEST",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "$localBest",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val prev = previousBoard ?: return@OutlinedButton
                        board = prev
                        score = previousScore
                        previousBoard = null
                        isGameOver = false
                    },
                    enabled = previousBoard != null,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("2048_undo_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                }

                Button(
                    onClick = { resetGame() },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.onSurface,
                        contentColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("2048_reset_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "New Game")
                }
            }
        }

        // Full-Screen Swipeable Area housing maximum square 4x4 Grid
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    var totalDx = 0f
                    var totalDy = 0f
                    var swiped = false
                    detectDragGestures(
                        onDragStart = {
                            totalDx = 0f
                            totalDy = 0f
                            swiped = false
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            if (swiped) return@detectDragGestures
                            totalDx += dragAmount.x
                            totalDy += dragAmount.y
                            val threshold = 22f
                            if (abs(totalDx) > threshold || abs(totalDy) > threshold) {
                                swiped = true
                                if (abs(totalDx) > abs(totalDy)) {
                                    applyMove(if (totalDx > 0) MoveDir.RIGHT else MoveDir.LEFT)
                                } else {
                                    applyMove(if (totalDy > 0) MoveDir.DOWN else MoveDir.UP)
                                }
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val boardSide = minOf(maxWidth, maxHeight)

            Surface(
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.size(boardSide)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFE5E7EB))
                        .padding(10.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (row in 0 until 4) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                for (col in 0 until 4) {
                                    val value = board[row * 4 + col]
                                    MonochromeTileCell(
                                        value = value,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxSize()
                                    )
                                }
                            }
                        }
                    }

                    if (isGameOver || (hasWon2048 && !continueAfterWin)) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.50f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.padding(20.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = if (hasWon2048 && !continueAfterWin) "2048 Achieved!" else "No Moves Left",
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Score $score  •  Best $localBest",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (hasWon2048 && !continueAfterWin) {
                                            OutlinedButton(
                                                onClick = { continueAfterWin = true },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.height(50.dp)
                                            ) {
                                                Text("Keep Playing")
                                            }
                                        }
                                        Button(
                                            onClick = { resetGame() },
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.onSurface,
                                                contentColor = MaterialTheme.colorScheme.surface
                                            ),
                                            modifier = Modifier.height(50.dp)
                                        ) {
                                            Text("New Game")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonochromeTileCell(
    value: Int,
    modifier: Modifier = Modifier
) {
    val popScale by animateFloatAsState(
        targetValue = if (value > 0) 1f else 0.96f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "tile_scale"
    )

    val bgColor = when (value) {
        0 -> Color(0xFFF3F4F6)
        2 -> Color(0xFFFFFFFF)
        4 -> Color(0xFFF1F5F9)
        8 -> Color(0xFFE2E8F0)
        16 -> Color(0xFFCBD5E1)
        32 -> Color(0xFF94A3B8)
        64 -> Color(0xFF64748B)
        128 -> Color(0xFF475569)
        256 -> Color(0xFF334155)
        512 -> Color(0xFF1E293B)
        1024 -> Color(0xFF0F172A)
        2048 -> BrandCobalt
        else -> Color(0xFF000000)
    }
    val textColor = when (value) {
        2, 4, 8, 16 -> Color(0xFF111111)
        else -> Color.White
    }
    val fontSize = when {
        value >= 1024 -> 22.sp
        value >= 128 -> 26.sp
        else -> 30.sp
    }

    Box(
        modifier = modifier
            .scale(popScale)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        if (value > 0) {
            Text(
                text = value.toString(),
                color = textColor,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.headlineSmall
            )
        }
    }
}

private fun createInitial2048Board(): List<Int> {
    val empty = MutableList(16) { 0 }
    return spawnTile(spawnTile(empty))
}

private fun spawnTile(board: List<Int>): List<Int> {
    val emptyIndices = board.indices.filter { board[it] == 0 }
    if (emptyIndices.isEmpty()) return board
    val target = emptyIndices[Random.nextInt(emptyIndices.size)]
    val mutable = board.toMutableList()
    mutable[target] = if (Random.nextFloat() < 0.9f) 2 else 4
    return mutable
}

private data class SlideResult(
    val board: List<Int>,
    val scoreGained: Int,
    val moved: Boolean,
    val merged: Boolean
)

private fun slide2048Line(line: List<Int>): Triple<List<Int>, Int, Boolean> {
    val nonZero = line.filter { it != 0 }
    val result = mutableListOf<Int>()
    var gained = 0
    var mergedAny = false
    var i = 0
    while (i < nonZero.size) {
        if (i + 1 < nonZero.size && nonZero[i] == nonZero[i + 1]) {
            val combined = nonZero[i] * 2
            result.add(combined)
            gained += combined
            mergedAny = true
            i += 2
        } else {
            result.add(nonZero[i])
            i += 1
        }
    }
    while (result.size < 4) result.add(0)
    return Triple(result, gained, mergedAny)
}

private fun slide2048Board(board: List<Int>, dir: MoveDir): SlideResult {
    val next = board.toMutableList()
    var totalGained = 0
    var anyMerged = false

    for (index in 0 until 4) {
        val lineIndices = when (dir) {
            MoveDir.LEFT -> List(4) { c -> index * 4 + c }
            MoveDir.RIGHT -> List(4) { c -> index * 4 + (3 - c) }
            MoveDir.UP -> List(4) { r -> r * 4 + index }
            MoveDir.DOWN -> List(4) { r -> (3 - r) * 4 + index }
        }
        val originalLine = lineIndices.map { board[it] }
        val (slid, gained, merged) = slide2048Line(originalLine)
        totalGained += gained
        if (merged) anyMerged = true
        lineIndices.forEachIndexed { pos, boardIdx ->
            next[boardIdx] = slid[pos]
        }
    }

    return SlideResult(
        board = next,
        scoreGained = totalGained,
        moved = next != board,
        merged = anyMerged
    )
}

private fun hasMovesLeft(board: List<Int>): Boolean {
    if (board.any { it == 0 }) return true
    for (r in 0 until 4) {
        for (c in 0 until 4) {
            val v = board[r * 4 + c]
            if (c + 1 < 4 && board[r * 4 + (c + 1)] == v) return true
            if (r + 1 < 4 && board[(r + 1) * 4 + c] == v) return true
        }
    }
    return false
}

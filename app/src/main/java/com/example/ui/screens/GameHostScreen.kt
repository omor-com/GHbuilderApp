package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ArcadeHighScores
import com.example.data.SoundEffects
import com.example.ui.components.OnlineRestoredBanner
import com.example.ui.games.ClassicSnakeGame
import com.example.ui.games.DinoDashGame
import com.example.ui.games.Merge2048Game
import com.example.ui.games.SkyBalloonGame
import com.example.ui.viewmodel.ArcadeGame

@Composable
fun GameHostScreen(
    game: ArcadeGame,
    highScores: ArcadeHighScores,
    showOnlineBanner: Boolean,
    isSoundMuted: Boolean,
    soundEffects: SoundEffects,
    onToggleSound: () -> Unit,
    onScoreCommitted: (Int) -> Unit,
    onBackToArcade: () -> Unit,
    onSwitchToWebPortal: () -> Unit,
    onDismissOnlineBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        onBackToArcade()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBackToArcade,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("game_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to Offline Arcade"
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = game.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(
                        onClick = onToggleSound,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("game_sound_toggle")
                    ) {
                        Icon(
                            imageVector = if (isSoundMuted) {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = stringResource(
                                if (isSoundMuted) R.string.sound_off else R.string.sound_on
                            ),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            }
        }

        // Full-screen game container with floating non-intrusive online notification overlay
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (game) {
                ArcadeGame.DINO_DASH -> DinoDashGame(
                    bestScore = highScores.dinoBest,
                    soundEffects = soundEffects,
                    onScoreCommitted = onScoreCommitted
                )
                ArcadeGame.SKY_BALLOON -> SkyBalloonGame(
                    bestScore = highScores.balloonBest,
                    soundEffects = soundEffects,
                    onScoreCommitted = onScoreCommitted
                )
                ArcadeGame.CLASSIC_SNAKE -> ClassicSnakeGame(
                    bestScore = highScores.snakeBest,
                    soundEffects = soundEffects,
                    onScoreCommitted = onScoreCommitted
                )
                ArcadeGame.MERGE_2048 -> Merge2048Game(
                    bestScore = highScores.merge2048Best,
                    soundEffects = soundEffects,
                    onScoreCommitted = onScoreCommitted
                )
            }

            // Floating overlay so the game canvas never resizes or interrupts gameplay
            OnlineRestoredBanner(
                visible = showOnlineBanner,
                onOpenApp = onSwitchToWebPortal,
                onDismiss = onDismissOnlineBanner,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

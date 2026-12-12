package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.NotificationHelper
import com.example.data.SoundEffects
import com.example.ui.screens.GameHostScreen
import com.example.ui.screens.OfflineArcadeScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.WebPortalScreen
import com.example.ui.theme.GHBuilderTheme
import com.example.ui.viewmodel.AppDestination
import com.example.ui.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private lateinit var soundEffects: SoundEffects

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        soundEffects = SoundEffects(applicationContext)
        NotificationHelper.ensureChannel(applicationContext)
        handleNotificationIntent(intent)

        setContent {
            val destination by viewModel.destination.collectAsStateWithLifecycle()
            val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
            val highScores by viewModel.highScores.collectAsStateWithLifecycle()
            val showOnlineBanner by viewModel.showOnlineRestoredBanner.collectAsStateWithLifecycle()
            val isSoundMuted by viewModel.isSoundMuted.collectAsStateWithLifecycle()

            LaunchedEffect(isSoundMuted) {
                soundEffects.isMuted = isSoundMuted
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { _ -> }

            // Request POST_NOTIFICATIONS gracefully when entering offline arcade on Android 13+
            LaunchedEffect(destination) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    (destination is AppDestination.OfflineArcade || destination is AppDestination.PlayingGame)
                ) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            // Emit sound + system notification when internet returns during offline gameplay
            LaunchedEffect(Unit) {
                viewModel.onlineRestoredEvent.collect {
                    soundEffects.playOnlineRestored()
                    NotificationHelper.showOnlineRestoredNotification(applicationContext)
                }
            }

            GHBuilderTheme {
                AnimatedContent(
                    targetState = destination,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "root_navigation"
                ) { currentDest ->
                    when (currentDest) {
                        AppDestination.Booting -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background)
                            )
                        }

                        is AppDestination.Splash -> {
                            SplashScreen(
                                isOfflineMode = currentDest.isOfflineMode,
                                durationMs = currentDest.durationMs
                            )
                        }

                        AppDestination.WebPortal -> {
                            NotificationHelper.cancelOnlineRestoredNotification(applicationContext)
                            WebPortalScreen(
                                isOnline = isOnline,
                                onOpenOfflineArcade = { viewModel.openOfflineArcade() }
                            )
                        }

                        AppDestination.OfflineArcade -> {
                            OfflineArcadeScreen(
                                isOnline = isOnline,
                                showOnlineBanner = showOnlineBanner,
                                highScores = highScores,
                                isSoundMuted = isSoundMuted,
                                onToggleSound = { viewModel.toggleSoundMuted() },
                                onLaunchGame = { game -> viewModel.launchGame(game) },
                                onSwitchToWebPortal = { viewModel.switchToWebPortal() },
                                onDismissOnlineBanner = { viewModel.dismissOnlineBanner() }
                            )
                        }

                        is AppDestination.PlayingGame -> {
                            GameHostScreen(
                                game = currentDest.game,
                                highScores = highScores,
                                showOnlineBanner = showOnlineBanner,
                                isSoundMuted = isSoundMuted,
                                soundEffects = soundEffects,
                                onToggleSound = { viewModel.toggleSoundMuted() },
                                onScoreCommitted = { score ->
                                    viewModel.recordScore(currentDest.game, score)
                                },
                                onBackToArcade = { viewModel.exitGameToArcade() },
                                onSwitchToWebPortal = { viewModel.switchToWebPortal() },
                                onDismissOnlineBanner = { viewModel.dismissOnlineBanner() }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(NotificationHelper.EXTRA_SWITCH_TO_WEB, false) == true) {
            viewModel.switchToWebPortal()
            NotificationHelper.cancelOnlineRestoredNotification(applicationContext)
        }
    }

    override fun onDestroy() {
        soundEffects.release()
        super.onDestroy()
    }
}

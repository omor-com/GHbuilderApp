package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferences
import com.example.data.ArcadeHighScores
import com.example.data.NetworkMonitor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ArcadeGame(
    val title: String,
    val subtitle: String,
    val badge: String
) {
    DINO_DASH(
        title = "Dino Dash",
        subtitle = "Browser-style endless runner. Jump cacti and dodge flying birds.",
        badge = "RUNNER"
    ),
    SKY_BALLOON(
        title = "Sky Balloon",
        subtitle = "Play-style hot air balloon flight. Collect stars and avoid storms.",
        badge = "ARCADE"
    ),
    CLASSIC_SNAKE(
        title = "Classic Snake",
        subtitle = "Steer the neon serpent, grab glowing orbs, and beat your record.",
        badge = "RETRO"
    ),
    MERGE_2048(
        title = "2048 Merge",
        subtitle = "Slide and combine matching numbers to forge the 2048 tile.",
        badge = "PUZZLE"
    )
}

sealed interface AppDestination {
    data object Booting : AppDestination
    data class Splash(val isOfflineMode: Boolean, val durationMs: Long) : AppDestination
    data object WebPortal : AppDestination
    data object OfflineArcade : AppDestination
    data class PlayingGame(val game: ArcadeGame) : AppDestination
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val MAIN_WEBSITE_URL = "https://ghbuilder.web.app"
        const val ALLOWED_HOST = "ghbuilder.web.app"
        private const val ONLINE_SPLASH_MS = 3000L
        private const val OFFLINE_SPLASH_MS = 2000L
    }

    private val preferences = AppPreferences(application)
    private val networkMonitor = NetworkMonitor(application)

    private val _destination = MutableStateFlow<AppDestination>(AppDestination.Booting)
    val destination: StateFlow<AppDestination> = _destination.asStateFlow()

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnlineFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = networkMonitor.isCurrentlyOnline()
    )

    val highScores: StateFlow<ArcadeHighScores> = preferences.highScoresFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ArcadeHighScores()
    )

    val isSoundMuted: StateFlow<Boolean> = preferences.isSoundMutedFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = false
    )

    private val _showOnlineRestoredBanner = MutableStateFlow(false)
    val showOnlineRestoredBanner: StateFlow<Boolean> = _showOnlineRestoredBanner.asStateFlow()

    private val _onlineRestoredEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val onlineRestoredEvent: SharedFlow<Unit> = _onlineRestoredEvent.asSharedFlow()

    private var wasOfflineInSession = false
    private var launchJob: Job? = null

    init {
        startLaunchSequence()
        observeConnectivityForOfflineBanner()
    }

    private fun startLaunchSequence() {
        launchJob = viewModelScope.launch {
            val onlineNow = networkMonitor.isCurrentlyOnline()
            val showSplash = preferences.shouldShowSplash()

            if (!showSplash) {
                // Reopened within 2-3 hour cooldown -> enter directly
                if (onlineNow) {
                    _destination.value = AppDestination.WebPortal
                } else {
                    wasOfflineInSession = true
                    _destination.value = AppDestination.OfflineArcade
                }
                return@launch
            }

            val duration = if (onlineNow) ONLINE_SPLASH_MS else OFFLINE_SPLASH_MS
            _destination.value = AppDestination.Splash(
                isOfflineMode = !onlineNow,
                durationMs = duration
            )

            delay(duration)
            preferences.markSplashShown()

            // Re-check latest connectivity state gently, honoring offline mode if started offline
            val stillOnline = isOnline.value
            if (!onlineNow && !stillOnline) {
                wasOfflineInSession = true
                _destination.value = AppDestination.OfflineArcade
            } else if (!onlineNow && stillOnline) {
                // Came online during 2s offline splash: let user either go to WebPortal or Arcade;
                // since splash already said preparing offline, enter OfflineArcade with online banner!
                wasOfflineInSession = true
                _destination.value = AppDestination.OfflineArcade
                _showOnlineRestoredBanner.value = true
                _onlineRestoredEvent.tryEmit(Unit)
            } else if (stillOnline) {
                _destination.value = AppDestination.WebPortal
            } else {
                wasOfflineInSession = true
                _destination.value = AppDestination.OfflineArcade
            }
        }
    }

    private fun observeConnectivityForOfflineBanner() {
        viewModelScope.launch {
            var previousOnline = isOnline.value
            isOnline.collect { nowOnline ->
                val dest = _destination.value
                val isInOfflineExperience =
                    dest is AppDestination.OfflineArcade || dest is AppDestination.PlayingGame

                if (!nowOnline && isInOfflineExperience) {
                    wasOfflineInSession = true
                }

                if (!previousOnline && nowOnline && isInOfflineExperience) {
                    // Internet came back while user is in Offline Arcade or mid-game!
                    // Do NOT kick them out of the game; show banner + notification instead.
                    _showOnlineRestoredBanner.value = true
                    _onlineRestoredEvent.tryEmit(Unit)
                }

                if (!nowOnline) {
                    _showOnlineRestoredBanner.value = false
                }

                previousOnline = nowOnline
            }
        }
    }

    fun dismissOnlineBanner() {
        _showOnlineRestoredBanner.value = false
    }

    fun switchToWebPortal() {
        launchJob?.cancel()
        _showOnlineRestoredBanner.value = false
        wasOfflineInSession = false
        _destination.value = AppDestination.WebPortal
    }

    fun openOfflineArcade() {
        if (!isOnline.value) {
            wasOfflineInSession = true
            _destination.value = AppDestination.OfflineArcade
        }
    }

    fun launchGame(game: ArcadeGame) {
        _destination.value = AppDestination.PlayingGame(game)
    }

    fun exitGameToArcade() {
        _destination.value = AppDestination.OfflineArcade
    }

    fun toggleSoundMuted() {
        viewModelScope.launch {
            preferences.setSoundMuted(!isSoundMuted.value)
        }
    }

    fun recordScore(game: ArcadeGame, score: Int) {
        viewModelScope.launch {
            when (game) {
                ArcadeGame.DINO_DASH -> preferences.updateDinoBest(score)
                ArcadeGame.SKY_BALLOON -> preferences.updateBalloonBest(score)
                ArcadeGame.CLASSIC_SNAKE -> preferences.updateSnakeBest(score)
                ArcadeGame.MERGE_2048 -> preferences.update2048Best(score)
            }
        }
    }
}

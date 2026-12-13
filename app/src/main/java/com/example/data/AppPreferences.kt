package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ghbuilder_prefs")

data class ArcadeHighScores(
    val dinoBest: Int = 0,
    val balloonBest: Int = 0,
    val snakeBest: Int = 0,
    val merge2048Best: Int = 0
)

class AppPreferences(private val context: Context) {

    companion object {
        // 2.5 hours cooldown before showing the splash loading screen again
        const val SPLASH_COOLDOWN_MS: Long = 2L * 60L * 60L * 1000L + 30L * 60L * 1000L

        private val KEY_LAST_SPLASH_MS = longPreferencesKey("last_splash_timestamp_ms")
        private val KEY_SOUND_MUTED = booleanPreferencesKey("sound_muted")
        private val KEY_DINO_BEST = intPreferencesKey("dino_best_score")
        private val KEY_BALLOON_BEST = intPreferencesKey("balloon_best_score")
        private val KEY_SNAKE_BEST = intPreferencesKey("snake_best_score")
        private val KEY_2048_BEST = intPreferencesKey("merge_2048_best_score")
        private val KEY_DOWNLOAD_FOLDER_URI = stringPreferencesKey("download_folder_tree_uri")
    }

    val highScoresFlow: Flow<ArcadeHighScores> = context.dataStore.data.map { prefs ->
        ArcadeHighScores(
            dinoBest = prefs[KEY_DINO_BEST] ?: 0,
            balloonBest = prefs[KEY_BALLOON_BEST] ?: 0,
            snakeBest = prefs[KEY_SNAKE_BEST] ?: 0,
            merge2048Best = prefs[KEY_2048_BEST] ?: 0
        )
    }

    val isSoundMutedFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_SOUND_MUTED] ?: false
    }

    suspend fun shouldShowSplash(nowMs: Long = System.currentTimeMillis()): Boolean {
        val lastMs = context.dataStore.data.first()[KEY_LAST_SPLASH_MS] ?: 0L
        if (lastMs <= 0L) return true
        return (nowMs - lastMs) >= SPLASH_COOLDOWN_MS
    }

    suspend fun markSplashShown(nowMs: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LAST_SPLASH_MS] = nowMs
        }
    }

    suspend fun setSoundMuted(muted: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SOUND_MUTED] = muted
        }
    }

    suspend fun updateDinoBest(score: Int) {
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_DINO_BEST] ?: 0
            if (score > current) prefs[KEY_DINO_BEST] = score
        }
    }

    suspend fun updateBalloonBest(score: Int) {
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_BALLOON_BEST] ?: 0
            if (score > current) prefs[KEY_BALLOON_BEST] = score
        }
    }

    suspend fun updateSnakeBest(score: Int) {
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_SNAKE_BEST] ?: 0
            if (score > current) prefs[KEY_SNAKE_BEST] = score
        }
    }

    suspend fun update2048Best(score: Int) {
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_2048_BEST] ?: 0
            if (score > current) prefs[KEY_2048_BEST] = score
        }
    }

    suspend fun getDownloadFolderUri(): String? {
        return context.dataStore.data.first()[KEY_DOWNLOAD_FOLDER_URI]
    }

    suspend fun setDownloadFolderUri(uriString: String?) {
        context.dataStore.edit { prefs ->
            if (uriString.isNullOrBlank()) {
                prefs.remove(KEY_DOWNLOAD_FOLDER_URI)
            } else {
                prefs[KEY_DOWNLOAD_FOLDER_URI] = uriString
            }
        }
    }
}

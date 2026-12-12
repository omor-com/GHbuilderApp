package com.example.data

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.R

class SoundEffects(context: Context) {

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val soundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(audioAttributes)
        .build()

    private val jumpId = soundPool.load(context, R.raw.sfx_jump, 1)
    private val coinId = soundPool.load(context, R.raw.sfx_coin, 1)
    private val mergeId = soundPool.load(context, R.raw.sfx_merge, 1)
    private val gameOverId = soundPool.load(context, R.raw.sfx_gameover, 1)
    private val onlineId = soundPool.load(context, R.raw.sfx_online, 1)

    @Volatile
    var isMuted: Boolean = false

    fun playJump() {
        if (!isMuted) soundPool.play(jumpId, 0.7f, 0.7f, 1, 0, 1f)
    }

    fun playCoin() {
        if (!isMuted) soundPool.play(coinId, 0.7f, 0.7f, 1, 0, 1f)
    }

    fun playMerge() {
        if (!isMuted) soundPool.play(mergeId, 0.75f, 0.75f, 1, 0, 1f)
    }

    fun playGameOver() {
        if (!isMuted) soundPool.play(gameOverId, 0.75f, 0.75f, 1, 0, 1f)
    }

    fun playOnlineRestored() {
        if (!isMuted) soundPool.play(onlineId, 0.7f, 0.7f, 1, 0, 1f)
    }

    fun release() {
        soundPool.release()
    }
}

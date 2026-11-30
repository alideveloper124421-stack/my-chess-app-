package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.R

enum class GameSound {
    MOVE,
    CASTLE,
    CHECK,
    PROMOTE,
    WIN,
    LOSE,
    DRAW,
    CLICK,
    BUTTON
}

class SoundManager(context: Context) {

    private val soundPool: SoundPool
    private val soundIds = mutableMapOf<GameSound, Int>()

    @Volatile
    var isEnabled: Boolean = true

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(attrs)
            .build()

        soundIds[GameSound.MOVE] = soundPool.load(context, R.raw.movesound, 1)
        soundIds[GameSound.CASTLE] = soundPool.load(context, R.raw.castl, 1)
        soundIds[GameSound.CHECK] = soundPool.load(context, R.raw.check, 1)
        soundIds[GameSound.PROMOTE] = soundPool.load(context, R.raw.promote, 1)
        soundIds[GameSound.WIN] = soundPool.load(context, R.raw.win, 1)
        soundIds[GameSound.LOSE] = soundPool.load(context, R.raw.lose, 1)
        soundIds[GameSound.DRAW] = soundPool.load(context, R.raw.draw, 1)
        soundIds[GameSound.CLICK] = soundPool.load(context, R.raw.click, 1)
        soundIds[GameSound.BUTTON] = soundPool.load(context, R.raw.buttons, 1)
    }

    fun play(sound: GameSound) {
        if (!isEnabled) return
        val id = soundIds[sound] ?: return
        soundPool.play(id, 0.92f, 0.92f, 1, 0, 1.0f)
    }

    fun release() {
        soundPool.release()
    }
}

package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.chess.BoardTheme
import com.example.chess.EngineThinkMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.helperPrefsStore by preferencesDataStore(name = "stockfish_helper_prefs")

data class HelperSettings(
    val boardTheme: BoardTheme = BoardTheme.BEVEL_CLASSIC,
    val soundEnabled: Boolean = true,
    val showCoordinates: Boolean = true,
    val showLegalHints: Boolean = true,
    val showEvalBadges: Boolean = true,
    val humanTimerEnabled: Boolean = true,
    val showOpponentThreatArrow: Boolean = true,
    val thinkMode: EngineThinkMode = EngineThinkMode.BALANCED_1500MS,
    val customReleaseUrl: String = ""
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val BOARD_THEME = stringPreferencesKey("board_theme")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val SHOW_COORDINATES = booleanPreferencesKey("show_coordinates")
        val SHOW_LEGAL_HINTS = booleanPreferencesKey("show_legal_hints")
        val SHOW_EVAL_BADGES = booleanPreferencesKey("show_eval_badges")
        val HUMAN_TIMER_ENABLED = booleanPreferencesKey("human_timer_enabled")
        val SHOW_OPPONENT_THREAT_ARROW = booleanPreferencesKey("show_opponent_threat_arrow")
        val THINK_MODE = stringPreferencesKey("think_mode")
        val CUSTOM_RELEASE_URL = stringPreferencesKey("custom_release_url")
    }

    val settingsFlow: Flow<HelperSettings> = context.helperPrefsStore.data.map { prefs ->
        HelperSettings(
            boardTheme = BoardTheme.fromId(prefs[Keys.BOARD_THEME] ?: BoardTheme.BEVEL_CLASSIC.id),
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            showCoordinates = prefs[Keys.SHOW_COORDINATES] ?: true,
            showLegalHints = prefs[Keys.SHOW_LEGAL_HINTS] ?: true,
            showEvalBadges = prefs[Keys.SHOW_EVAL_BADGES] ?: true,
            humanTimerEnabled = prefs[Keys.HUMAN_TIMER_ENABLED] ?: true,
            showOpponentThreatArrow = prefs[Keys.SHOW_OPPONENT_THREAT_ARROW] ?: true,
            thinkMode = runCatching {
                EngineThinkMode.valueOf(prefs[Keys.THINK_MODE] ?: EngineThinkMode.BALANCED_1500MS.name)
            }.getOrDefault(EngineThinkMode.BALANCED_1500MS),
            customReleaseUrl = prefs[Keys.CUSTOM_RELEASE_URL] ?: ""
        )
    }

    suspend fun setBoardTheme(theme: BoardTheme) {
        context.helperPrefsStore.edit { it[Keys.BOARD_THEME] = theme.id }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.helperPrefsStore.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun setShowCoordinates(show: Boolean) {
        context.helperPrefsStore.edit { it[Keys.SHOW_COORDINATES] = show }
    }

    suspend fun setShowLegalHints(show: Boolean) {
        context.helperPrefsStore.edit { it[Keys.SHOW_LEGAL_HINTS] = show }
    }

    suspend fun setShowEvalBadges(show: Boolean) {
        context.helperPrefsStore.edit { it[Keys.SHOW_EVAL_BADGES] = show }
    }

    suspend fun setHumanTimerEnabled(enabled: Boolean) {
        context.helperPrefsStore.edit { it[Keys.HUMAN_TIMER_ENABLED] = enabled }
    }

    suspend fun setShowOpponentThreatArrow(show: Boolean) {
        context.helperPrefsStore.edit { it[Keys.SHOW_OPPONENT_THREAT_ARROW] = show }
    }

    suspend fun setThinkMode(mode: EngineThinkMode) {
        context.helperPrefsStore.edit { it[Keys.THINK_MODE] = mode.name }
    }

    suspend fun setCustomReleaseUrl(url: String) {
        context.helperPrefsStore.edit { it[Keys.CUSTOM_RELEASE_URL] = url.trim() }
    }
}

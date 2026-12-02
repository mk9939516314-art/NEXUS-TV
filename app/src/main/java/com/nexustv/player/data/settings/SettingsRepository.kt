package com.nexustv.player.data.settings

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nexustv.player.domain.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.nexusDataStore by preferencesDataStore("nexus_settings")

object SettingKeys {
    val PLAYLIST_URL = stringPreferencesKey("playlist_url")
    val AUTO_REFRESH = booleanPreferencesKey("auto_refresh")
    val REFRESH_HOURS = intPreferencesKey("refresh_hours")
    val LAST_SUCCESS = longPreferencesKey("last_success")
    val LAST_ATTEMPT = longPreferencesKey("last_attempt")
    val LAST_STATUS = stringPreferencesKey("last_status")
    val LAST_STATUS_ERROR = booleanPreferencesKey("last_status_error")
    val ETAG = stringPreferencesKey("etag")
    val PLAYLIST_EPG = stringPreferencesKey("playlist_epg")
    val EPG_URL = stringPreferencesKey("epg_url")
    val LAST_EPG = longPreferencesKey("last_epg")
    val THEME = stringPreferencesKey("theme")
    val START = stringPreferencesKey("start_screen")
    val ASPECT = stringPreferencesKey("aspect")
    val AUTO_PLAY = booleanPreferencesKey("auto_play")
    val AUTO_FULLSCREEN = booleanPreferencesKey("auto_fullscreen")
    val PREFER_HW = booleanPreferencesKey("prefer_hw")
    val SUBTITLES = stringPreferencesKey("subtitles")
    val KEEP_ON = booleanPreferencesKey("keep_screen_on")
    val GRID = booleanPreferencesKey("grid_view")
    val SORT = stringPreferencesKey("sort_mode")
    val LAST_CHANNEL = stringPreferencesKey("last_channel")
}

private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
    enumValues<T>().firstOrNull { it.name == this } ?: default

class SettingsRepository(context: Context) {
    private val ds = context.applicationContext.nexusDataStore

    val settings: Flow<AppSettings> = ds.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    suspend fun edit(block: (MutablePreferences) -> Unit) {
        ds.edit { block(it) }
    }

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        ds.edit { it[key] = value }
    }

    suspend fun ensureDefaults() {
        ds.edit { if (!it.contains(SettingKeys.PLAYLIST_URL)) it[SettingKeys.PLAYLIST_URL] = Defaults.PLAYLIST_URL }
    }

    suspend fun reset() {
        ds.edit { it.clear() }
        ensureDefaults()
    }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            playlistUrl = this[SettingKeys.PLAYLIST_URL]?.takeIf { it.isNotBlank() } ?: d.playlistUrl,
            autoRefresh = this[SettingKeys.AUTO_REFRESH] ?: d.autoRefresh,
            refreshIntervalHours = this[SettingKeys.REFRESH_HOURS] ?: d.refreshIntervalHours,
            lastSuccessAt = this[SettingKeys.LAST_SUCCESS] ?: 0L,
            lastAttemptAt = this[SettingKeys.LAST_ATTEMPT] ?: 0L,
            lastStatus = this[SettingKeys.LAST_STATUS],
            lastStatusIsError = this[SettingKeys.LAST_STATUS_ERROR] ?: false,
            etag = this[SettingKeys.ETAG],
            playlistEpgUrl = this[SettingKeys.PLAYLIST_EPG] ?: "",
            epgUrl = this[SettingKeys.EPG_URL] ?: "",
            lastEpgAt = this[SettingKeys.LAST_EPG] ?: 0L,
            theme = this[SettingKeys.THEME].toEnum(d.theme),
            startScreen = this[SettingKeys.START].toEnum(d.startScreen),
            aspect = this[SettingKeys.ASPECT].toEnum(d.aspect),
            autoPlay = this[SettingKeys.AUTO_PLAY] ?: d.autoPlay,
            autoFullscreen = this[SettingKeys.AUTO_FULLSCREEN] ?: d.autoFullscreen,
            preferHardware = this[SettingKeys.PREFER_HW] ?: d.preferHardware,
            subtitleMode = this[SettingKeys.SUBTITLES].toEnum(d.subtitleMode),
            keepScreenOn = this[SettingKeys.KEEP_ON] ?: d.keepScreenOn,
            gridView = this[SettingKeys.GRID] ?: d.gridView,
            sortMode = this[SettingKeys.SORT].toEnum(d.sortMode),
            lastChannelId = this[SettingKeys.LAST_CHANNEL]
        )
    }
}

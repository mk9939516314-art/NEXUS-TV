package com.nexustv.player.domain.model

object Defaults {
    const val PLAYLIST_URL = "https://iptv-org.github.io/iptv/index.m3u"
    const val REFRESH_HOURS = 24
}

enum class ThemeMode(val label: String) { SYSTEM("System"), DARK("Dark"), AMOLED("AMOLED black"), LIGHT("Light") }
enum class StartScreen(val label: String) { HOME("Home"), CHANNELS("Channels"), GUIDE("Guide"), LIBRARY("Library") }
enum class AspectMode(val label: String) { FIT("Fit"), FILL("Stretch"), ZOOM("Zoom") }
enum class SubtitleMode(val label: String) { OFF("Off"), AUTO("Match device language") }
enum class SortMode(val label: String) { NAME("Name"), COUNTRY("Country"), CATEGORY("Category") }

data class AppSettings(
    val playlistUrl: String = Defaults.PLAYLIST_URL,
    val autoRefresh: Boolean = true,
    val refreshIntervalHours: Int = Defaults.REFRESH_HOURS,
    val lastSuccessAt: Long = 0L,
    val lastAttemptAt: Long = 0L,
    val lastStatus: String? = null,
    val lastStatusIsError: Boolean = false,
    val etag: String? = null,
    val playlistEpgUrl: String = "",
    val epgUrl: String = "",
    val lastEpgAt: Long = 0L,
    val theme: ThemeMode = ThemeMode.DARK,
    val startScreen: StartScreen = StartScreen.HOME,
    val aspect: AspectMode = AspectMode.FIT,
    val autoPlay: Boolean = true,
    val autoFullscreen: Boolean = false,
    val preferHardware: Boolean = true,
    val subtitleMode: SubtitleMode = SubtitleMode.OFF,
    val keepScreenOn: Boolean = true,
    val gridView: Boolean = true,
    val sortMode: SortMode = SortMode.NAME,
    val lastChannelId: String? = null
)

package com.nexustv.player.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.nexustv.player.BuildConfig
import com.nexustv.player.data.repository.PlaylistStatus
import com.nexustv.player.data.settings.SettingKeys
import com.nexustv.player.di.AppContainer
import com.nexustv.player.domain.model.*
import com.nexustv.player.ui.appViewModel
import com.nexustv.player.ui.components.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val status: StateFlow<PlaylistStatus> = c.playlist.status.stateIn(viewModelScope, SharingStarted.Eagerly, PlaylistStatus(false, 0, null, false))
    val channelCount: StateFlow<Int> = c.channelRepo.channels.map { it?.size ?: 0 }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun <T> set(key: androidx.datastore.preferences.core.Preferences.Key<T>, value: T) { viewModelScope.launch { c.settings.set(key, value) } }
    fun clearMessage() { _message.value = null }

    fun refreshPlaylist() { viewModelScope.launch { _message.value = c.playlist.refresh(force = true).message() } }

    /** Returns an error message, or null when the URL was accepted. */
    fun savePlaylistUrl(url: String): String? {
        val u = url.trim()
        if (!(u.startsWith("http://", true) || u.startsWith("https://", true)) || u.length < 12) return "Enter a full http:// or https:// address."
        viewModelScope.launch {
            c.settings.edit { it[SettingKeys.PLAYLIST_URL] = u; it.remove(SettingKeys.ETAG) }
            _message.value = c.playlist.refresh(force = true).message()
        }
        return null
    }

    fun restoreDefaultPlaylist() { savePlaylistUrl(Defaults.PLAYLIST_URL) }

    fun saveEpgUrl(url: String): String? {
        val u = url.trim()
        if (u.isNotEmpty() && !(u.startsWith("http://", true) || u.startsWith("https://", true))) return "Enter a full http:// or https:// address, or leave empty."
        viewModelScope.launch { c.settings.set(SettingKeys.EPG_URL, u) }
        return null
    }

    fun refreshEpg() { viewModelScope.launch { _message.value = c.epg.refresh().message() } }
    fun clearTempCache() { c.clearImageCache(); _message.value = "Temporary cache cleared" }
    fun clearPlaylistCache() {
        viewModelScope.launch {
            c.settings.edit { it.remove(SettingKeys.ETAG) }
            c.epg.clear(); c.channelRepo.clearBrokenFlags(); c.clearImageCache()
            _message.value = "Cache cleared. Your channels and favourites were kept."
        }
    }
    fun clearHistory() { viewModelScope.launch { c.channelRepo.clearHistory(); _message.value = "Watch history cleared" } }
    fun resetAll() { viewModelScope.launch { c.resetAllData(); _message.value = "Application data reset" } }
}

@Composable
fun SettingsScreen(nav: NavController) {
    val vm = appViewModel { SettingsViewModel(it) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val count by vm.channelCount.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    var dialog by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(message) { message?.let { snack.showSnackbar(it); vm.clearMessage() } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Text("Settings", style = MaterialTheme.typography.headlineMedium)
                }
            }
            item {
                Section("General") {
                    SettingRow("Theme", s.theme.label) { dialog = "theme" }
                    SettingRow("Language", "English (follows the app's available translations)")
                    SettingRow("Default startup screen", s.startScreen.label) { dialog = "start" }
                }
            }
            item {
                Section("Playback") {
                    SettingRow("Default aspect ratio", s.aspect.label) { dialog = "aspect" }
                    Toggle("Auto-play", "Start playing as soon as a channel opens", s.autoPlay) { vm.set(SettingKeys.AUTO_PLAY, it) }
                    Toggle("Auto-fullscreen", "Open channels in landscape", s.autoFullscreen) { vm.set(SettingKeys.AUTO_FULLSCREEN, it) }
                    Toggle("Hardware decoding", "Turn off to prefer software decoders if video is glitchy", s.preferHardware) { vm.set(SettingKeys.PREFER_HW, it) }
                    SettingRow("Preferred subtitles", s.subtitleMode.label) { dialog = "subs" }
                    Toggle("Keep screen on", "Prevent the screen from sleeping while watching", s.keepScreenOn) { vm.set(SettingKeys.KEEP_ON, it) }
                }
            }
            item {
                Section("Playlist") {
                    SettingRow("Playlist URL", s.playlistUrl) { dialog = "playlist" }
                    SettingRow("Refresh playlist now", if (status.refreshing) "Refreshing…" else "$count channels · updated ${relativeTime(status.lastSuccessAt)}") { if (!status.refreshing) vm.refreshPlaylist() }
                    status.message?.let { SettingRow("Last refresh status", it) }
                    Toggle("Automatic refresh", "Update the playlist in the background", s.autoRefresh) { vm.set(SettingKeys.AUTO_REFRESH, it) }
                    if (s.autoRefresh) SettingRow("Refresh interval", intervalLabel(s.refreshIntervalHours)) { dialog = "interval" }
                    SettingRow("Guide (XMLTV) URL", s.epgUrl.ifBlank { if (s.playlistEpgUrl.isNotBlank()) "Using the playlist's guide" else "Not set" }) { dialog = "epg" }
                    SettingRow("Load guide now", if (s.lastEpgAt > 0) "Last loaded ${relativeTime(s.lastEpgAt)}" else "Downloads programme listings") { vm.refreshEpg() }
                    SettingRow("Clear cache", "Clears guide data, stream-failure marks and logo images") { dialog = "clearcache" }
                    SettingRow("Restore default playlist", "Use the preconfigured iptv-org playlist") { dialog = "restore" }
                }
            }
            item {
                Section("Storage") {
                    SettingRow("Clear temporary cache", "Removes downloaded channel logos") { vm.clearTempCache() }
                    SettingRow("Clear watch history", "Empties Continue Watching and Recently Watched") { dialog = "history" }
                    SettingRow("Reset application data", "Removes favourites, history and settings, then reloads the default playlist") { dialog = "reset" }
                }
            }
            item {
                Section("About") {
                    SettingRow("NEXUS TV", "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    SettingRow("Developer", "NEXUS TV Project")
                    SettingRow("Open-source licenses") { dialog = "licenses" }
                    SettingRow("Privacy") { dialog = "privacy" }
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    val close = { dialog = "" }
    when (dialog) {
        "theme" -> ChoiceDialog("Theme", ThemeMode.entries, s.theme, { it.label }, { vm.set(SettingKeys.THEME, it.name) }, close)
        "start" -> ChoiceDialog("Default startup screen", StartScreen.entries, s.startScreen, { it.label }, { vm.set(SettingKeys.START, it.name) }, close)
        "aspect" -> ChoiceDialog("Default aspect ratio", AspectMode.entries, s.aspect, { it.label }, { vm.set(SettingKeys.ASPECT, it.name) }, close)
        "subs" -> ChoiceDialog("Preferred subtitles", SubtitleMode.entries, s.subtitleMode, { it.label }, { vm.set(SettingKeys.SUBTITLES, it.name) }, close)
        "interval" -> ChoiceDialog("Refresh interval", listOf(6, 12, 24, 48, 168), s.refreshIntervalHours, ::intervalLabel, { vm.set(SettingKeys.REFRESH_HOURS, it) }, close)
        "playlist" -> TextDialog("Playlist URL", s.playlistUrl, "https://…/playlist.m3u", { vm.savePlaylistUrl(it) }, close, "Save & refresh")
        "epg" -> TextDialog("Guide (XMLTV) URL", s.epgUrl, "https://…/guide.xml", { vm.saveEpgUrl(it) }, close, "Save")
        "clearcache" -> ConfirmDialog("Clear cache?", "Guide data, stream-failure marks and cached logos are removed. Channels and favourites stay.", "Clear", { vm.clearPlaylistCache() }, close)
        "restore" -> ConfirmDialog("Restore default playlist?", "The playlist URL goes back to ${Defaults.PLAYLIST_URL} and is refreshed.", "Restore", { vm.restoreDefaultPlaylist() }, close)
        "history" -> ConfirmDialog("Clear watch history?", "This can't be undone.", "Clear", { vm.clearHistory() }, close)
        "reset" -> ConfirmDialog("Reset application data?", "Favourites, hidden channels, history and all settings are erased.", "Reset", { vm.resetAll() }, close)
        "licenses" -> InfoDialog("Open-source licenses", LICENSES, close)
        "privacy" -> InfoDialog("Privacy", PRIVACY, close)
    }
}

private fun intervalLabel(h: Int) = if (h % 24 == 0) "Every ${h / 24} day" + (if (h > 24) "s" else "") else "Every $h hours"

private const val PRIVACY = "NEXUS TV has no accounts and collects no analytics. Your favourites, history and settings stay on this device.\n\n" +
    "The app downloads the playlist from the address in Settings and plays streams directly from the broadcasters' servers, so those servers can see your IP address. " +
    "Channel logos are fetched from the addresses listed in the playlist.\n\n" +
    "NEXUS TV doesn't host or provide any streams and never bypasses authentication, DRM or geo-restrictions."

private const val LICENSES = "NEXUS TV is built with these open-source projects, all under the Apache License 2.0:\n\n" +
    "• AndroidX (Jetpack Compose, Room, DataStore, WorkManager, Navigation, Lifecycle)\n" +
    "• AndroidX Media3 (ExoPlayer)\n• Kotlin and kotlinx.coroutines\n• OkHttp\n• Coil\n• Material Icons\n\n" +
    "Full license text: https://www.apache.org/licenses/LICENSE-2.0"

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 8.dp))
        Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp), 0.05f), content = content)
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (onClick != null) Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange)
    }
}

@Composable
private fun TextDialog(title: String, initial: String, hint: String, onSave: (String) -> String?, onDismiss: () -> Unit, saveLabel: String) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it; error = null }, placeholder = { Text(hint) },
                isError = error != null, supportingText = if (error != null) ({ Text(error ?: "") }) else null, minLines = 2
            )
        },
        confirmButton = { TextButton(onClick = { val e = onSave(text); if (e == null) onDismiss() else error = e }) { Text(saveLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun InfoDialog(title: String, body: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { Text(body, Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

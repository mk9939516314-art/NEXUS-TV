package com.nexustv.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.nexustv.player.data.repository.PlaylistStatus
import com.nexustv.player.di.AppContainer
import com.nexustv.player.domain.CountryResolver
import com.nexustv.player.domain.model.CategoryInfo
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.CountryInfo
import com.nexustv.player.ui.LocalContainer
import com.nexustv.player.ui.appViewModel
import com.nexustv.player.ui.components.*
import com.nexustv.player.ui.navigation.Routes
import com.nexustv.player.ui.navigation.play
import com.nexustv.player.ui.theme.Brand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.NumberFormat

data class HomeUi(
    val loaded: Boolean = false,
    val total: Int = 0,
    val featured: Channel? = null,
    val resume: Channel? = null,
    val recents: List<Channel> = emptyList(),
    val favourites: List<Channel> = emptyList(),
    val discover: List<Channel> = emptyList(),
    val preview: List<Channel> = emptyList(),
    val countries: List<CountryInfo> = emptyList(),
    val categories: List<CategoryInfo> = emptyList(),
    val all: List<Channel> = emptyList()
)

internal fun buildHome(list: List<Channel>, countries: List<CountryInfo>, categories: List<CategoryInfo>): HomeUi {
    val day = (System.currentTimeMillis() / 86_400_000L).toInt()
    val withLogo = list.filter { it.logoUrl != null && !it.isBroken }
    val recents = list.filter { it.lastWatchedAt > 0 }.sortedByDescending { it.lastWatchedAt }.take(20)
    val featured = withLogo.takeIf { it.isNotEmpty() }?.let { it[Math.floorMod(day * 7919, it.size)] }
    val discover = if (withLogo.size <= 20) withLogo else {
        val start = Math.floorMod(day * 31, withLogo.size)
        (0 until 20).map { withLogo[(start + it * 37) % withLogo.size] }.distinctBy { it.id }
    }
    return HomeUi(
        loaded = true, total = list.size, featured = featured, resume = recents.firstOrNull(),
        recents = recents, favourites = list.filter { it.isFavourite }.sortedBy { it.favOrder },
        discover = discover, preview = list.take(30),
        countries = countries.sortedByDescending { it.count }.take(24), categories = categories, all = list
    )
}

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    val ui: StateFlow<HomeUi> = combine(c.channelRepo.channels, c.channelRepo.catalog) { list, cat ->
        if (list == null) HomeUi() else buildHome(list, cat.countries, cat.categories)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUi())

    val status: StateFlow<PlaylistStatus> = c.playlist.status
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistStatus(false, 0, null, false))
    val online: StateFlow<Boolean> = c.online

    fun refresh() { viewModelScope.launch { c.playlist.refresh(force = true) } }
    fun toggleFavourite(ch: Channel) { viewModelScope.launch { c.channelRepo.toggleFavourite(ch.id) } }
    fun hide(ch: Channel) { viewModelScope.launch { c.channelRepo.setHidden(ch.id, true) } }
}

@Composable
fun HomeScreen(nav: NavController) {
    val container = LocalContainer.current
    val vm = appViewModel { HomeViewModel(it) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf<Channel?>(null) }
    val play: (Channel, List<Channel>) -> Unit = { c, q -> nav.play(container, c, q) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            NexusLogo()
            Spacer(Modifier.weight(1f))
            ConnectionPill(online)
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = { nav.navigate(Routes.SEARCH) }) { Icon(Icons.Filled.Search, "Search") }
            IconButton(onClick = { nav.navigate(Routes.SETTINGS) }) { Icon(Icons.Filled.Settings, "Settings") }
        }

        when {
            !ui.loaded || (ui.total == 0 && status.refreshing) -> Column {
                if (ui.loaded) Text("Downloading your channel list…", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LoadingSkeleton()
            }
            ui.total == 0 -> EmptyState(
                icon = if (!online) Icons.Filled.CloudOff else Icons.Filled.Tv,
                title = if (!online) "No internet connection" else "Playlist unavailable",
                message = status.message ?: "Your channel list hasn't been downloaded yet.",
                actionLabel = "Try again", onAction = vm::refresh, modifier = Modifier.padding(top = 60.dp)
            )
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                item { PlaylistStatusLine(ui.total, status, vm::refresh) }
                ui.featured?.let { f -> item { Hero(f) { play(f, ui.discover.ifEmpty { listOf(f) }) } } }
                ui.resume?.let { r -> item { ContinueCard(r) { play(r, ui.recents) } } }
                if (ui.recents.size > 1) item { ChannelSection("Recently Watched", ui.recents, null, play, ui.recents) { menu = it } }
                if (ui.favourites.isNotEmpty()) item { ChannelSection("Favourite Channels", ui.favourites, { nav.navigate(Routes.LIBRARY) }, play, ui.favourites) { menu = it } }
                if (ui.discover.isNotEmpty()) item { ChannelSection("Discover", ui.discover, null, play, ui.discover) { menu = it } }
                item { ChannelSection("All Channels", ui.preview, { nav.navigate(Routes.BROWSE_BASE) }, play, ui.all) { menu = it } }
                if (ui.countries.isNotEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader("Countries", onSeeAll = { nav.navigate(Routes.BROWSE_BASE) })
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(ui.countries, key = { it.code }) { c -> CountryChip(c, { nav.navigate(Routes.browse(country = c.code)) }) }
                        }
                    }
                }
                if (ui.categories.isNotEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader("Categories")
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(ui.categories, key = { it.name }) { c -> CategoryCard(c, { nav.navigate(Routes.browse(category = c.name)) }, Modifier.width(150.dp).height(96.dp)) }
                        }
                    }
                }
            }
        }
    }

    menu?.let { ch ->
        ChannelMenuSheet(ch, { menu = null }, { play(ch, listOf(ch)) }, { vm.toggleFavourite(ch) }, { vm.hide(ch) })
    }
}

@Composable
private fun PlaylistStatusLine(total: Int, status: PlaylistStatus, onRefresh: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "${NumberFormat.getIntegerInstance().format(total)} channels · updated ${relativeTime(status.lastSuccessAt)}",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (status.isError && status.message != null) {
                Text(status.message, style = MaterialTheme.typography.labelSmall, color = Brand.Warning, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (status.refreshing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Brand.Cyan)
        else IconButton(onClick = onRefresh, Modifier.size(32.dp)) { Icon(Icons.Filled.Refresh, "Refresh playlist", Modifier.size(18.dp)) }
    }
}

@Composable
private fun Hero(channel: Channel, onWatch: () -> Unit) {
    val colors = categoryColors(channel.primaryCategory ?: channel.name)
    Box(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(206.dp).clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(colors.map { it.copy(alpha = 0.55f) })).clickable(onClick = onWatch)
    ) {
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xE608090D), Color(0x4D08090D)))))
        ChannelLogo(channel, Modifier.align(Alignment.CenterEnd).padding(end = 20.dp).size(112.dp), 24.dp)
        Column(Modifier.align(Alignment.CenterStart).padding(start = 22.dp, end = 150.dp)) {
            Text("FEATURED", style = MaterialTheme.typography.labelSmall, color = Brand.Cyan)
            Spacer(Modifier.height(6.dp))
            Text(channel.name, style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(channel.primaryCategory, channel.countryName).joinToString(" · ").ifEmpty { "Live channel" },
                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f), maxLines = 1
            )
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Watch now", onWatch, icon = Icons.Filled.PlayArrow)
        }
    }
}

@Composable
private fun ContinueCard(channel: Channel, onClick: () -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Continue Watching", style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp), 0.06f).clickable(onClick = onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(channel, Modifier.size(64.dp), 14.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(channel.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Last watched ${relativeTime(channel.lastWatchedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Brand.gradient), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, "Resume", tint = Color(0xFF05070C))
            }
        }
    }
}

@Composable
private fun ChannelSection(
    title: String, channels: List<Channel>, onSeeAll: (() -> Unit)?,
    onPlay: (Channel, List<Channel>) -> Unit, queue: List<Channel>, onMenu: (Channel) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(title, onSeeAll = onSeeAll)
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(channels, key = { it.id }) { c -> ChannelCard(c, { onPlay(c, queue) }, { onMenu(c) }, Modifier.width(156.dp)) }
        }
    }
}

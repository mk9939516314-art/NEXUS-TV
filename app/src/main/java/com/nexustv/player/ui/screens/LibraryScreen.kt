package com.nexustv.player.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.nexustv.player.di.AppContainer
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.ui.LocalContainer
import com.nexustv.player.ui.appViewModel
import com.nexustv.player.ui.components.*
import com.nexustv.player.ui.navigation.play
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(private val c: AppContainer) : ViewModel() {
    val favourites: StateFlow<List<Channel>> = c.channelRepo.channels
        .map { l -> l?.filter { it.isFavourite }?.sortedBy { it.favOrder } ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val history: StateFlow<List<Channel>> = c.channelRepo.channels
        .map { l -> l?.filter { it.lastWatchedAt > 0 }?.sortedByDescending { it.lastWatchedAt } ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val hidden: StateFlow<List<Channel>> = c.channelRepo.hidden
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun move(id: String, dir: Int) { viewModelScope.launch { c.channelRepo.moveFavourite(id, dir) } }
    fun toggleFavourite(id: String) { viewModelScope.launch { c.channelRepo.toggleFavourite(id) } }
    fun unhide(id: String) { viewModelScope.launch { c.channelRepo.setHidden(id, false) } }
    fun clearHistory() { viewModelScope.launch { c.channelRepo.clearHistory() } }
}

@Composable
fun LibraryScreen(nav: NavController) {
    val container = LocalContainer.current
    val vm = appViewModel { LibraryViewModel(it) }
    val favourites by vm.favourites.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val hidden by vm.hidden.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val pad = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp)

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Library", subtitle = "Favourites, history and hidden channels") {
            if (tab == 1 && history.isNotEmpty()) IconButton(onClick = { confirmClear = true }) { Icon(Icons.Filled.Delete, "Clear history") }
        }
        TabRow(selectedTabIndex = tab, containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.primary) {
            listOf("Favourites", "History", "Hidden").forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
        }
        when (tab) {
            0 -> if (favourites.isEmpty()) EmptyState(Icons.Filled.FavoriteBorder, "No favourites yet", "Long-press any channel and choose “Add to favourites”, or tap the heart in the player.", Modifier.padding(top = 40.dp))
            else LazyColumn(contentPadding = pad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(favourites, key = { it.id }) { c ->
                    ChannelRow(c, { nav.play(container, c, favourites) }, {}, trailing = {
                        Row {
                            IconButton(onClick = { vm.move(c.id, -1) }) { Icon(Icons.Filled.KeyboardArrowUp, "Move up") }
                            IconButton(onClick = { vm.move(c.id, +1) }) { Icon(Icons.Filled.KeyboardArrowDown, "Move down") }
                        }
                    })
                }
            }
            1 -> if (history.isEmpty()) EmptyState(Icons.Filled.History, "Nothing watched yet", "Channels you watch will show up here.", Modifier.padding(top = 40.dp))
            else LazyColumn(contentPadding = pad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(history, key = { it.id }) { c ->
                    ChannelRow(c, { nav.play(container, c, history) }, {}, trailing = {
                        Text(relativeTime(c.lastWatchedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    })
                }
            }
            else -> if (hidden.isEmpty()) EmptyState(Icons.Filled.VisibilityOff, "No hidden channels", "Channels you hide from the long-press menu appear here so you can bring them back.", Modifier.padding(top = 40.dp))
            else LazyColumn(contentPadding = pad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(hidden, key = { it.id }) { c ->
                    ChannelRow(c, { vm.unhide(c.id) }, {}, trailing = {
                        IconButton(onClick = { vm.unhide(c.id) }) { Icon(Icons.Filled.Visibility, "Unhide") }
                    })
                }
            }
        }
    }
    if (confirmClear) ConfirmDialog("Clear watch history?", "Your Continue Watching and Recently Watched lists will be emptied. Favourites are kept.", "Clear", { vm.clearHistory() }, { confirmClear = false })
}

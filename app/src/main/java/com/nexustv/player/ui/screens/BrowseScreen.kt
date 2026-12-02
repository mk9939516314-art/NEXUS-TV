package com.nexustv.player.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.nexustv.player.data.settings.SettingKeys
import com.nexustv.player.di.AppContainer
import com.nexustv.player.domain.CountryResolver
import com.nexustv.player.domain.filterBy
import com.nexustv.player.domain.model.Catalog
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.ChannelQuery
import com.nexustv.player.domain.model.SortMode
import com.nexustv.player.ui.LocalContainer
import com.nexustv.player.ui.appViewModel
import com.nexustv.player.ui.components.*
import com.nexustv.player.ui.navigation.play
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.NumberFormat

data class BrowseUi(val loaded: Boolean = false, val channels: List<Channel> = emptyList(), val query: ChannelQuery = ChannelQuery(), val grid: Boolean = true, val catalog: Catalog = Catalog.EMPTY)

class BrowseViewModel(private val c: AppContainer) : ViewModel() {
    private val filter = MutableStateFlow(ChannelQuery())

    val ui: StateFlow<BrowseUi> = combine(
        c.channelRepo.channels, filter, c.channelRepo.catalog, c.settings.settings.map { it.gridView }.distinctUntilChanged()
    ) { list, q, cat, grid -> BrowseUi(list != null, (list ?: emptyList()).filterBy(q), q, grid, cat) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowseUi())

    init {
        viewModelScope.launch {
            c.settings.settings.map { it.sortMode }.distinctUntilChanged().collect { s -> filter.update { it.copy(sort = s) } }
        }
    }

    fun apply(country: String?, category: String?) = filter.update { it.copy(countryCode = country, category = category) }
    fun setCountry(code: String?) = filter.update { it.copy(countryCode = code) }
    fun setCategory(name: String?) = filter.update { it.copy(category = name) }
    fun clearFilters() = filter.update { it.copy(countryCode = null, category = null) }
    fun setSort(m: SortMode) { viewModelScope.launch { c.settings.set(SettingKeys.SORT, m.name) } }
    fun setGrid(g: Boolean) { viewModelScope.launch { c.settings.set(SettingKeys.GRID, g) } }
    fun toggleFavourite(ch: Channel) { viewModelScope.launch { c.channelRepo.toggleFavourite(ch.id) } }
    fun hide(ch: Channel) { viewModelScope.launch { c.channelRepo.setHidden(ch.id, true) } }
}

@Composable
fun BrowseScreen(nav: NavController, country: String?, category: String?) {
    val container = LocalContainer.current
    val vm = appViewModel { BrowseViewModel(it) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf<Channel?>(null) }
    var sortOpen by remember { mutableStateOf(false) }

    LaunchedEffect(country, category) {
        if (country != null || category != null) { vm.apply(country, category); tab = 0 }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Channels", subtitle = "${NumberFormat.getIntegerInstance().format(ui.channels.size)} shown") {
            IconButton(onClick = { vm.setGrid(!ui.grid) }) {
                if (ui.grid) Icon(Icons.AutoMirrored.Filled.ViewList, "Switch to list") else Icon(Icons.Filled.GridView, "Switch to grid")
            }
            Box {
                IconButton(onClick = { sortOpen = true }) { Icon(Icons.Filled.Sort, "Sort") }
                DropdownMenu(sortOpen, { sortOpen = false }) {
                    SortMode.entries.forEach { m ->
                        DropdownMenuItem(
                            text = { Text("Sort by ${m.label.lowercase()}" + if (m == ui.query.sort) "  ✓" else "") },
                            onClick = { vm.setSort(m); sortOpen = false }
                        )
                    }
                }
            }
            IconButton(onClick = { nav.navigate(com.nexustv.player.ui.navigation.Routes.SEARCH) }) { Icon(Icons.Filled.Search, "Search") }
        }
        TabRow(selectedTabIndex = tab, containerColor = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.primary) {
            listOf("Channels", "Countries", "Categories").forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
        }

        when (tab) {
            0 -> {
                val q = ui.query
                if (q.countryCode != null || q.category != null) {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        q.countryCode?.let { code ->
                            item { FilterChip(true, { vm.setCountry(null) }, { Text("${CountryResolver.flag(code)} ${CountryResolver.displayName(code)}") }, trailingIcon = { Icon(Icons.Filled.Close, "Remove filter", Modifier.width(16.dp)) }) }
                        }
                        q.category?.let { cat ->
                            item { FilterChip(true, { vm.setCategory(null) }, { Text(cat) }, trailingIcon = { Icon(Icons.Filled.Close, "Remove filter", Modifier.width(16.dp)) }) }
                        }
                    }
                }
                when {
                    !ui.loaded -> LoadingSkeleton()
                    ui.channels.isEmpty() -> EmptyState(
                        Icons.Filled.SearchOff, "No channels found",
                        if (q.countryCode != null || q.category != null) "Nothing matches these filters." else "Your channel list is empty. Pull a fresh playlist from Settings.",
                        actionLabel = if (q.countryCode != null || q.category != null) "Clear filters" else null,
                        onAction = vm::clearFilters, modifier = Modifier.padding(top = 40.dp)
                    )
                    else -> ChannelCollection(ui.channels, ui.grid, { nav.play(container, it, ui.channels) }, { menu = it })
                }
            }
            1 -> LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ui.catalog.countries, key = { it.code }) { c ->
                    Row(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp), 0.05f).clickable { vm.setCountry(c.code); tab = 0 }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(CountryResolver.flag(c.code), style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.width(12.dp))
                        Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Text("${c.count}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (ui.catalog.countries.isEmpty()) item { EmptyState(Icons.Filled.SearchOff, "No countries yet", "Country information appears once channels with country metadata are loaded.") }
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(2), contentPadding = PaddingValues(20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(ui.catalog.categories, key = { it.name }) { c ->
                    CategoryCard(c, { vm.setCategory(c.name); tab = 0 }, Modifier.height(100.dp))
                }
            }
        }
    }

    menu?.let { ch -> ChannelMenuSheet(ch, { menu = null }, { nav.play(container, ch, listOf(ch)) }, { vm.toggleFavourite(ch) }, { vm.hide(ch) }) }
}

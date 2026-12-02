package com.nexustv.player.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.nexustv.player.di.AppContainer
import com.nexustv.player.domain.CountryResolver
import com.nexustv.player.domain.filterBy
import com.nexustv.player.domain.model.Catalog
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.ChannelQuery
import com.nexustv.player.ui.LocalContainer
import com.nexustv.player.ui.appViewModel
import com.nexustv.player.ui.components.*
import com.nexustv.player.ui.navigation.Routes
import com.nexustv.player.ui.navigation.play
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(FlowPreview::class)
class SearchViewModel(private val c: AppContainer) : ViewModel() {
    private val text = MutableStateFlow("")
    val results: StateFlow<List<Channel>> = combine(c.channelRepo.channels, text.debounce(120)) { list, t ->
        if (t.isBlank() || list == null) emptyList() else list.filterBy(ChannelQuery(text = t))
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val catalog: StateFlow<Catalog> = c.channelRepo.catalog
    fun setText(t: String) { text.value = t }
    fun toggleFavourite(ch: Channel) { viewModelScope.launch { c.channelRepo.toggleFavourite(ch.id) } }
    fun hide(ch: Channel) { viewModelScope.launch { c.channelRepo.setHidden(ch.id, true) } }
}

@Composable
fun SearchScreen(nav: NavController) {
    val container = LocalContainer.current
    val vm = appViewModel { SearchViewModel(it) }
    val results by vm.results.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf<Channel?>(null) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(text) { vm.setText(text) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                placeholder = { Text("Search channels, countries, categories") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (text.isNotEmpty()) IconButton(onClick = { text = "" }) { Icon(Icons.Filled.Close, "Clear") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = RoundedCornerShape(50),
                modifier = Modifier.weight(1f).focusRequester(focus)
            )
        }
        when {
            text.isBlank() -> Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (catalog.categories.isNotEmpty()) {
                    SectionHeader("Browse by category")
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(catalog.categories.take(14), key = { it.name }) { c ->
                            AssistChip(onClick = { nav.navigate(Routes.browse(category = c.name)) }, label = { Text(c.name) })
                        }
                    }
                }
                if (catalog.countries.isNotEmpty()) {
                    SectionHeader("Browse by country")
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(catalog.countries.sortedByDescending { it.count }.take(16), key = { it.code }) { c ->
                            AssistChip(onClick = { nav.navigate(Routes.browse(country = c.code)) }, label = { Text("${CountryResolver.flag(c.code)} ${c.name}") })
                        }
                    }
                }
            }
            results.isEmpty() -> EmptyState(Icons.Filled.SearchOff, "No channels found", "Try a different name, country or category.", Modifier.padding(top = 40.dp))
            else -> ChannelCollection(results, grid = false, onClick = { nav.play(container, it, results) }, onLongClick = { menu = it }, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp))
        }
    }
    menu?.let { ch -> ChannelMenuSheet(ch, { menu = null }, { nav.play(container, ch, listOf(ch)) }, { vm.toggleFavourite(ch) }, { vm.hide(ch) }) }
}

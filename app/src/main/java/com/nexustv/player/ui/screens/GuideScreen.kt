package com.nexustv.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.nexustv.player.domain.model.Programme
import com.nexustv.player.ui.LocalContainer
import com.nexustv.player.ui.appViewModel
import com.nexustv.player.ui.components.*
import com.nexustv.player.ui.navigation.Routes
import com.nexustv.player.ui.navigation.play
import com.nexustv.player.ui.theme.Brand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private const val WINDOW_MS = 3 * 3_600_000L
private const val HALF_HOUR = 30 * 60_000L
private const val LABEL_DP = 132
private const val DP_PER_MIN = 4f

class GuideViewModel(private val c: AppContainer) : ViewModel() {
    val country = MutableStateFlow<String?>(null)
    val category = MutableStateFlow<String?>(null)
    val windowStart = MutableStateFlow(initialStart())
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val epgCount: StateFlow<Int> = c.epg.programmeCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), -1)
    val catalog: StateFlow<Catalog> = c.channelRepo.catalog

    val rows: StateFlow<List<Channel>> = combine(c.channelRepo.channels, country, category, windowStart, epgCount) { list, co, ca, ws, n ->
        if (list == null || n <= 0) emptyList() else {
            val ids = c.epg.idsWithData(ws, ws + WINDOW_MS)
            list.filter { it.tvgId != null && it.tvgId in ids }.filterBy(ChannelQuery(countryCode = co, category = ca))
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun shift(dir: Int) { windowStart.value = windowStart.value + dir * WINDOW_MS }
    fun jumpToNow() { windowStart.value = initialStart() }
    fun refresh() {
        viewModelScope.launch {
            _busy.value = true
            _message.value = c.epg.refresh().message()
            _busy.value = false
        }
    }
    fun clearMessage() { _message.value = null }
    suspend fun programmes(tvgId: String, from: Long, to: Long) = c.epg.programmes(tvgId, from, to)

    private fun initialStart(): Long = (System.currentTimeMillis() / HALF_HOUR) * HALF_HOUR - HALF_HOUR
}

@Composable
fun GuideScreen(nav: NavController) {
    val container = LocalContainer.current
    val vm = appViewModel { GuideViewModel(it) }
    val rows by vm.rows.collectAsStateWithLifecycle()
    val count by vm.epgCount.collectAsStateWithLifecycle()
    val start by vm.windowStart.collectAsStateWithLifecycle()
    val country by vm.country.collectAsStateWithLifecycle()
    val category by vm.category.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val scroll = rememberScrollState()
    var selected by remember { mutableStateOf<Programme?>(null) }
    var pickCountry by remember { mutableStateOf(false) }
    var pickCategory by remember { mutableStateOf(false) }
    val end = start + WINDOW_MS
    val timeFmt = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Guide", subtitle = if (count > 0) "${timeFmt.format(Date(start))} – ${timeFmt.format(Date(end))}" else "Programme listings") {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else IconButton(onClick = vm::refresh) { Icon(Icons.Filled.Refresh, "Load guide") }
        }
        message?.let { m ->
            Text(m, Modifier.padding(horizontal = 20.dp).clickable { vm.clearMessage() }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }

        if (count <= 0) {
            EmptyState(
                Icons.Filled.EventBusy, "No guide data available",
                "NEXUS TV only shows real programme listings. The playlist doesn't include a guide, so add an XMLTV guide URL in Settings, then load it here.",
                Modifier.padding(top = 40.dp), actionLabel = "Open settings", onAction = { nav.navigate(Routes.SETTINGS) }
            )
        } else {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AssistChip(onClick = { pickCountry = true }, label = { Text(country?.let { CountryResolver.displayName(it) } ?: "All countries") })
                AssistChip(onClick = { pickCategory = true }, label = { Text(category ?: "All categories") })
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { vm.shift(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Earlier") }
                TextButton(onClick = vm::jumpToNow) { Text("Now") }
                IconButton(onClick = { vm.shift(+1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Later") }
            }
            // time ruler
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(LABEL_DP.dp))
                Row(Modifier.weight(1f).horizontalScroll(scroll)) {
                    repeat((WINDOW_MS / HALF_HOUR).toInt()) { i ->
                        Box(Modifier.width((30 * DP_PER_MIN).dp).padding(vertical = 6.dp)) {
                            Text(timeFmt.format(Date(start + i * HALF_HOUR)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (rows.isEmpty()) {
                EmptyState(Icons.Filled.EventBusy, "No listings here", "No channel has programme data for this time window and filter.", Modifier.padding(top = 30.dp))
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
                    items(rows, key = { it.id }) { ch ->
                        GuideRow(ch, start, end, scroll, count, vm, onPlay = { nav.play(container, ch, rows) }, onProgramme = { selected = it })
                    }
                }
            }
        }
    }

    selected?.let { p ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(p.title) },
            text = { Text("${timeFmt.format(Date(p.start))} – ${timeFmt.format(Date(p.stop))}" + (p.description?.let { "\n\n$it" } ?: "")) },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("Close") } }
        )
    }
    if (pickCountry) ChoiceDialog<String?>("Country", listOf<String?>(null) + catalog.countries.map { it.code }, country,
        { it?.let { c -> CountryResolver.flag(c) + " " + CountryResolver.displayName(c) } ?: "All countries" }, { vm.country.value = it }, { pickCountry = false })
    if (pickCategory) ChoiceDialog<String?>("Category", listOf<String?>(null) + catalog.categories.map { it.name }, category,
        { it ?: "All categories" }, { vm.category.value = it }, { pickCategory = false })
}

@Composable
private fun GuideRow(
    channel: Channel, from: Long, to: Long, scroll: androidx.compose.foundation.ScrollState, version: Int,
    vm: GuideViewModel, onPlay: () -> Unit, onProgramme: (Programme) -> Unit
) {
    val progs by produceState(emptyList<Programme>(), channel.tvgId, from, version) {
        value = channel.tvgId?.let { vm.programmes(it, from, to) } ?: emptyList()
    }
    val now = System.currentTimeMillis()
    val current = progs.firstOrNull { it.start <= now && it.stop > now }
    Row(Modifier.fillMaxWidth().height(68.dp).padding(vertical = 3.dp)) {
        Row(Modifier.width(LABEL_DP.dp).fillMaxHeight().clickable(onClick = onPlay).padding(start = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(channel, Modifier.size(34.dp), 8.dp)
            Column(Modifier.padding(start = 8.dp)) {
                Text(channel.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (current != null) Text("Now: ${current.title}", style = MaterialTheme.typography.labelSmall, color = Brand.Cyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(scroll)) {
            var cursor = from
            for (p in progs) {
                val s = maxOf(p.start, cursor)
                val e = minOf(p.stop, to)
                if (e <= s) continue
                val gap = (s - cursor) / 60_000f
                if (gap > 0) Spacer(Modifier.width((gap * DP_PER_MIN).dp))
                val isNow = p.start <= now && p.stop > now
                Box(
                    Modifier.width(((e - s) / 60_000f * DP_PER_MIN - 3f).coerceAtLeast(8f).dp).fillMaxHeight().padding(end = 3.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isNow) Brand.Cyan.copy(alpha = 0.16f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                        .clickable { onProgramme(p) }.padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(p.title, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                cursor = e
            }
        }
    }
}

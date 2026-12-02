package com.nexustv.player.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexustv.player.domain.model.Channel

@Composable
fun ChannelCollection(
    channels: List<Channel>,
    grid: Boolean,
    onClick: (Channel) -> Unit,
    onLongClick: (Channel) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)
) {
    if (grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp), modifier = modifier.fillMaxSize(), contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(channels, key = { it.id }) { c -> ChannelCard(c, { onClick(c) }, { onLongClick(c) }) }
        }
    } else {
        LazyColumn(modifier.fillMaxSize(), contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(channels, key = { it.id }) { c -> ChannelRow(c, { onClick(c) }, { onLongClick(c) }) }
        }
    }
}

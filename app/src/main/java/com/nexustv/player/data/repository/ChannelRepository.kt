package com.nexustv.player.data.repository

import com.nexustv.player.data.db.ChannelDao
import com.nexustv.player.data.db.toDomain
import com.nexustv.player.domain.buildCatalog
import com.nexustv.player.domain.model.Catalog
import com.nexustv.player.domain.model.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

class ChannelRepository(private val dao: ChannelDao, scope: CoroutineScope) {
    /** Visible (non-hidden) channels, alphabetical. null until the database has been read. */
    val channels: StateFlow<List<Channel>?> = dao.observeVisible()
        .map { rows -> rows.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, null)

    val catalog: StateFlow<Catalog> = channels
        .map { buildCatalog(it ?: emptyList()) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, Catalog.EMPTY)

    val favouriteIds: StateFlow<Set<String>> = channels
        .map { list -> list?.filter { it.isFavourite }?.map { it.id }?.toSet() ?: emptySet() }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    val hidden: Flow<List<Channel>> = dao.observeHidden().map { rows -> rows.map { it.toDomain() } }.flowOn(Dispatchers.Default)

    suspend fun get(id: String): Channel? = dao.getById(id)?.toDomain()

    suspend fun toggleFavourite(id: String) {
        val c = dao.getById(id) ?: return
        if (c.isFavourite) dao.setFavourite(id, false, 0) else dao.setFavourite(id, true, dao.maxFavOrder() + 1)
    }

    suspend fun setHidden(id: String, hidden: Boolean) = dao.setHidden(id, hidden)

    /** Moves a favourite up (-1) or down (+1) in the custom order. */
    suspend fun moveFavourite(id: String, direction: Int) {
        val favs = channels.value?.filter { it.isFavourite }?.sortedBy { it.favOrder } ?: return
        val i = favs.indexOfFirst { it.id == id }
        val j = i + direction
        if (i < 0 || j !in favs.indices) return
        // Re-number so orders are unique, then swap the two neighbours.
        val ids = favs.map { it.id }.toMutableList()
        ids[i] = ids[j].also { ids[j] = ids[i] }
        ids.forEachIndexed { idx, cid -> dao.setFavOrder(cid, idx + 1) }
    }

    suspend fun clearHistory() = dao.clearHistory()
    suspend fun clearBrokenFlags() = dao.clearBroken()
}

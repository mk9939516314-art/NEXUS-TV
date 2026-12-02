package com.nexustv.player.data.repository

import com.nexustv.player.data.db.ChannelDao
import com.nexustv.player.data.db.toEntity
import com.nexustv.player.data.db.ChannelIds
import com.nexustv.player.data.network.await
import com.nexustv.player.data.parser.M3uParser
import com.nexustv.player.data.settings.SettingKeys
import com.nexustv.player.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.NumberFormat

sealed interface RefreshResult {
    data class Success(val count: Int, val skipped: Int, val duplicates: Int) : RefreshResult
    data object NotModified : RefreshResult
    data object NoInternet : RefreshResult
    data object Timeout : RefreshResult
    data class Http(val code: Int) : RefreshResult
    data object Empty : RefreshResult
    data class Invalid(val reason: String) : RefreshResult
    data class Failure(val reason: String) : RefreshResult
    data object AlreadyRunning : RefreshResult

    val isSuccess: Boolean get() = this is Success || this is NotModified

    fun message(): String = when (this) {
        is Success -> "Loaded ${NumberFormat.getIntegerInstance().format(count)} channels"
        NotModified -> "Playlist is up to date"
        NoInternet -> "No internet connection. Showing your saved channels."
        Timeout -> "The playlist server took too long to respond."
        is Http -> "The playlist server returned error $code."
        Empty -> "The playlist had no playable channels. Your saved channels were kept."
        is Invalid -> reason
        is Failure -> reason
        AlreadyRunning -> "A refresh is already running."
    }
}

data class PlaylistStatus(val refreshing: Boolean, val lastSuccessAt: Long, val message: String?, val isError: Boolean)

class PlaylistRepository(
    private val client: OkHttpClient,
    private val dao: ChannelDao,
    private val settings: SettingsRepository,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    private val mutex = Mutex()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    val status: Flow<PlaylistStatus> = combine(settings.settings, _refreshing) { s, r ->
        PlaylistStatus(r, s.lastSuccessAt, s.lastStatus, s.lastStatusIsError)
    }

    /** Loads the preconfigured playlist on first launch; later launches only refresh when stale. */
    suspend fun bootstrap() {
        settings.ensureDefaults()
        val s = settings.current()
        val stale = now() - s.lastSuccessAt > s.refreshIntervalHours * 3_600_000L
        if (dao.count() == 0) refresh(force = true)
        else if (s.autoRefresh && stale) refresh(force = false)
    }

    suspend fun refresh(force: Boolean): RefreshResult {
        if (!mutex.tryLock()) return RefreshResult.AlreadyRunning
        try {
            _refreshing.value = true
            val result = withContext(Dispatchers.IO) { doRefresh(force) }
            record(result)
            return result
        } finally {
            _refreshing.value = false
            mutex.unlock()
        }
    }

    private suspend fun record(r: RefreshResult) {
        val t = now()
        settings.edit {
            it[SettingKeys.LAST_ATTEMPT] = t
            it[SettingKeys.LAST_STATUS] = r.message()
            it[SettingKeys.LAST_STATUS_ERROR] = !r.isSuccess
            if (r.isSuccess) it[SettingKeys.LAST_SUCCESS] = t
        }
    }

    private suspend fun doRefresh(force: Boolean): RefreshResult {
        val s = settings.current()
        val url = s.playlistUrl.trim().toHttpUrlOrNull()
            ?: return RefreshResult.Invalid("The playlist address isn't a valid web URL.")
        val req = Request.Builder().url(url).header("Accept", "*/*").apply {
            if (!force && s.etag != null && dao.count() > 0) header("If-None-Match", s.etag)
        }.build()

        return try {
            client.newCall(req).await().use { resp -> handle(resp) }
        } catch (e: UnknownHostException) {
            RefreshResult.NoInternet
        } catch (e: SocketTimeoutException) {
            RefreshResult.Timeout
        } catch (e: IOException) {
            RefreshResult.Failure(e.message?.let { "Couldn't download the playlist: $it" } ?: "Couldn't download the playlist.")
        }
    }

    private suspend fun handle(resp: Response): RefreshResult {
        if (resp.code == 304) return RefreshResult.NotModified
        if (!resp.isSuccessful) return RefreshResult.Http(resp.code)
        val body = resp.body ?: return RefreshResult.Empty
        val parsed = body.charStream().buffered().use { M3uParser.parse(it) }
        if (parsed.channels.isEmpty()) return RefreshResult.Empty

        val existing = dao.getAll().associateBy { it.id }
        val entities = parsed.channels.map { p -> p.toEntity(existing[ChannelIds.forUrl(p.streamUrl)]) }
        dao.replaceAll(entities)

        val etag = resp.header("ETag")
        settings.edit {
            if (etag != null) it[SettingKeys.ETAG] = etag else it.remove(SettingKeys.ETAG)
            it[SettingKeys.PLAYLIST_EPG] = parsed.epgUrls.joinToString(",")
        }
        return RefreshResult.Success(entities.size, parsed.skipped, parsed.duplicates)
    }
}

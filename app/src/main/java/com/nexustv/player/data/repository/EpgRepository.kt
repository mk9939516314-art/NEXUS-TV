package com.nexustv.player.data.repository

import android.util.Xml
import com.nexustv.player.data.db.ChannelDao
import com.nexustv.player.data.db.EpgDao
import com.nexustv.player.data.db.ProgrammeEntity
import com.nexustv.player.data.db.toDomain
import com.nexustv.player.data.network.await
import com.nexustv.player.data.network.maybeGunzip
import com.nexustv.player.data.parser.XmltvTime
import com.nexustv.player.data.settings.SettingKeys
import com.nexustv.player.data.settings.SettingsRepository
import com.nexustv.player.domain.model.Programme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.InputStream
import java.net.UnknownHostException

sealed interface EpgResult {
    data object NoSource : EpgResult
    data object NoInternet : EpgResult
    data class Success(val programmes: Int) : EpgResult
    data class Failure(val reason: String) : EpgResult

    fun message(): String = when (this) {
        NoSource -> "No guide source is configured. Add an XMLTV URL in Settings."
        NoInternet -> "No internet connection."
        is Success -> if (programmes == 0) "The guide loaded but has no listings for your channels." else "Guide updated ($programmes listings)"
        is Failure -> reason
    }
}

object XmltvParser {
    /** Streams an XMLTV document, emitting only programmes for wanted channels inside [from, to]. */
    fun parse(input: InputStream, wanted: Set<String>, from: Long, to: Long, sink: (ProgrammeEntity) -> Unit) {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, null)
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && p.name == "programme") {
                val channel = p.getAttributeValue(null, "channel")
                val start = XmltvTime.parse(p.getAttributeValue(null, "start"))
                val stop = XmltvTime.parse(p.getAttributeValue(null, "stop"))
                var title: String? = null
                var desc: String? = null
                while (true) {
                    ev = p.next()
                    if (ev == XmlPullParser.END_DOCUMENT || (ev == XmlPullParser.END_TAG && p.name == "programme")) break
                    if (ev == XmlPullParser.START_TAG) {
                        when (p.name) {
                            "title" -> { val t = p.nextText(); if (title == null) title = t.trim() }
                            "desc" -> { val d = p.nextText(); if (desc == null) desc = d.trim() }
                        }
                    }
                }
                if (channel != null && start != null && stop != null && !title.isNullOrBlank() &&
                    channel in wanted && stop > from && start < to
                ) {
                    sink(ProgrammeEntity(channelTvgId = channel, start = start, stop = stop, title = title, description = desc?.ifBlank { null }))
                }
            }
            ev = p.next()
        }
    }
}

class EpgRepository(
    private val client: OkHttpClient,
    private val epgDao: EpgDao,
    private val channelDao: ChannelDao,
    private val settings: SettingsRepository,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    val programmeCount: Flow<Int> = epgDao.observeCount()

    suspend fun programmes(tvgId: String, from: Long, to: Long): List<Programme> =
        epgDao.forChannel(tvgId, from, to).map { it.toDomain() }

    suspend fun idsWithData(from: Long, to: Long): Set<String> = epgDao.idsWithData(from, to).toHashSet()

    suspend fun clear() = epgDao.deleteAll()

    /** Uses the user's XMLTV URL if set, otherwise the guide URL(s) advertised by the playlist itself. */
    suspend fun refresh(): EpgResult = withContext(Dispatchers.IO) {
        val s = settings.current()
        val urls = if (s.epgUrl.isNotBlank()) listOf(s.epgUrl.trim())
        else s.playlistEpgUrl.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (urls.isEmpty()) return@withContext EpgResult.NoSource
        val wanted = channelDao.allTvgIds().toHashSet()
        if (wanted.isEmpty()) return@withContext EpgResult.NoSource

        val t = now()
        val from = t - 2 * 3_600_000L
        val to = t + 48 * 3_600_000L
        val collected = ArrayList<ProgrammeEntity>()
        try {
            for (u in urls) {
                val req = Request.Builder().url(u).build()
                client.newCall(req).await().use { resp ->
                    if (!resp.isSuccessful) throw IOException("Guide server returned error ${resp.code}")
                    val body = resp.body ?: throw IOException("Empty guide response")
                    body.byteStream().maybeGunzip().buffered().use { XmltvParser.parse(it, wanted, from, to) { e -> collected += e } }
                }
            }
        } catch (e: UnknownHostException) {
            return@withContext EpgResult.NoInternet
        } catch (e: XmlPullParserException) {
            return@withContext EpgResult.Failure("The guide file isn't valid XMLTV.")
        } catch (e: IllegalArgumentException) {
            return@withContext EpgResult.Failure("The guide address isn't a valid URL.")
        } catch (e: IOException) {
            return@withContext EpgResult.Failure(e.message ?: "Couldn't download the guide.")
        }
        epgDao.replaceAll(collected)
        settings.set(SettingKeys.LAST_EPG, t)
        EpgResult.Success(collected.size)
    }
}

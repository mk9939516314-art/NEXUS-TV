package com.nexustv.player.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.nexustv.player.data.parser.ParsedChannel
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.Programme
import java.security.MessageDigest

@Entity(
    tableName = "channels",
    indices = [Index("name"), Index("countryCode"), Index("isFavourite"), Index("lastWatchedAt"), Index("isHidden")]
)
data class ChannelEntity(
    @PrimaryKey val id: String,
    val name: String,
    val tvgId: String?,
    val tvgName: String?,
    val logoUrl: String?,
    val groupTitle: String?,
    /** ";News;Sports;" so a category can be matched with LIKE '%;News;%'. Empty when unknown. */
    val categories: String,
    val countryCode: String?,
    val streamUrl: String,
    val userAgent: String?,
    val referrer: String?,
    val isFavourite: Boolean = false,
    val favOrder: Int = 0,
    val isHidden: Boolean = false,
    val isBroken: Boolean = false,
    val brokenAt: Long = 0L,
    val lastWatchedAt: Long = 0L,
    val watchCount: Int = 0
)

@Entity(tableName = "programmes", indices = [Index(value = ["channelTvgId", "start"]), Index("stop")])
data class ProgrammeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val channelTvgId: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val description: String?
)

object ChannelIds {
    fun forUrl(url: String): String =
        MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
}

fun ChannelEntity.toDomain() = Channel(
    id = id, name = name, tvgId = tvgId, tvgName = tvgName, logoUrl = logoUrl, groupTitle = groupTitle,
    categories = categories.split(';').filter { it.isNotBlank() }, countryCode = countryCode,
    streamUrl = streamUrl, userAgent = userAgent, referrer = referrer, isFavourite = isFavourite,
    favOrder = favOrder, isHidden = isHidden, isBroken = isBroken, lastWatchedAt = lastWatchedAt
)

/** Converts a parsed entry to a row, carrying over the user's state from a previous copy of the same channel. */
fun ParsedChannel.toEntity(old: ChannelEntity?) = ChannelEntity(
    id = ChannelIds.forUrl(streamUrl), name = name, tvgId = tvgId, tvgName = tvgName, logoUrl = logoUrl,
    groupTitle = groupTitle,
    categories = if (categories.isEmpty()) "" else categories.joinToString(";", prefix = ";", postfix = ";"),
    countryCode = countryCode, streamUrl = streamUrl, userAgent = userAgent, referrer = referrer,
    isFavourite = old?.isFavourite ?: false, favOrder = old?.favOrder ?: 0,
    isHidden = old?.isHidden ?: false, isBroken = old?.isBroken ?: false, brokenAt = old?.brokenAt ?: 0L,
    lastWatchedAt = old?.lastWatchedAt ?: 0L, watchCount = old?.watchCount ?: 0
)

fun ProgrammeEntity.toDomain() = Programme(channelTvgId, start, stop, title, description)

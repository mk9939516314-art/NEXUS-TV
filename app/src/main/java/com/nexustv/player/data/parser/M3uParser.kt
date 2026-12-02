package com.nexustv.player.data.parser

import com.nexustv.player.domain.CountryResolver
import java.io.BufferedReader
import java.io.StringReader

data class ParsedChannel(
    val name: String,
    val tvgId: String?,
    val tvgName: String?,
    val logoUrl: String?,
    val groupTitle: String?,
    val categories: List<String>,
    val countryCode: String?,
    val streamUrl: String,
    val userAgent: String?,
    val referrer: String?
)

data class ParseResult(
    val channels: List<ParsedChannel>,
    val skipped: Int,
    val duplicates: Int,
    val epgUrls: List<String>,
    val hasHeader: Boolean
)

/** Streaming, forgiving M3U/M3U8 parser. Never throws on malformed input. */
object M3uParser {
    private val ATTR = Regex("""([A-Za-z0-9_.\-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"',]+))""")

    private class Pending(val attrs: Map<String, String>, val title: String?) {
        var userAgent: String? = null
        var referrer: String? = null
        var group: String? = null
    }

    fun parse(text: String): ParseResult = parse(BufferedReader(StringReader(text)))

    fun parse(reader: BufferedReader): ParseResult {
        val channels = ArrayList<ParsedChannel>()
        val seen = HashSet<String>()
        val epg = LinkedHashSet<String>()
        var skipped = 0
        var duplicates = 0
        var header = false
        var pending: Pending? = null
        var first = true

        while (true) {
            var raw = reader.readLine() ?: break
            if (first) { raw = raw.removePrefix("\uFEFF"); first = false }
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    header = true
                    val a = parseAttributes(line.substring(7))
                    (a["url-tvg"] ?: a["x-tvg-url"] ?: a["tvg-url"])
                        ?.split(',')?.map { it.trim() }
                        ?.filter { it.startsWith("http", ignoreCase = true) }
                        ?.let { epg.addAll(it) }
                }
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    if (pending != null) skipped++ // previous EXTINF never got a URL
                    pending = parseExtInf(line)
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(':')
                    val key = opt.substringBefore('=').trim().lowercase()
                    val value = opt.substringAfter('=', "").trim().trim('"').ifEmpty { null }
                    when (key) {
                        "http-user-agent" -> pending?.userAgent = value
                        "http-referrer", "http-referer" -> pending?.referrer = value
                    }
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> pending?.let {
                    if (it.group == null) it.group = line.substringAfter(':').trim()
                }
                line.startsWith("#") -> Unit
                else -> {
                    val p = pending
                    pending = null
                    if (p == null || !isStreamUrl(line)) { skipped++; continue }
                    if (!seen.add(line)) { duplicates++; continue }
                    channels += build(p, line)
                }
            }
        }
        if (pending != null) skipped++
        return ParseResult(channels, skipped, duplicates, epg.toList(), header)
    }

    private fun isStreamUrl(s: String) =
        s.startsWith("http://", ignoreCase = true) || s.startsWith("https://", ignoreCase = true)

    private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

    private fun build(p: Pending, url: String): ParsedChannel {
        val a = p.attrs
        val tvgId = a["tvg-id"].clean()
        val tvgName = a["tvg-name"].clean()
        val name = p.title.clean() ?: tvgName
            ?: url.substringAfter("://").substringBefore('/').substringBefore(':').ifEmpty { "Unnamed channel" }
        val group = a["group-title"].clean() ?: p.group.clean()
        val categories = group?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?.distinctBy { it.lowercase() } ?: emptyList()
        val logo = a["tvg-logo"].clean()?.takeIf {
            it.startsWith("http://", true) || it.startsWith("https://", true)
        }
        return ParsedChannel(
            name = name,
            tvgId = tvgId,
            tvgName = tvgName,
            logoUrl = logo,
            groupTitle = group,
            categories = categories,
            countryCode = CountryResolver.resolve(a["tvg-country"], tvgId),
            streamUrl = url,
            userAgent = p.userAgent,
            referrer = p.referrer
        )
    }

    private fun parseExtInf(line: String): Pending {
        val body = line.substringAfter(':', "")
        var quote: Char? = null
        var comma = -1
        for (i in body.indices) {
            val c = body[i]
            if (quote != null) {
                if (c == quote) quote = null
            } else if ((c == '"' || c == '\'') && i > 0 && body[i - 1] == '=') {
                quote = c
            } else if (c == ',') {
                comma = i
                break
            }
        }
        val head = if (comma >= 0) body.substring(0, comma) else body
        val title = if (comma >= 0) body.substring(comma + 1).trim() else null
        return Pending(parseAttributes(head), title)
    }

    internal fun parseAttributes(s: String): Map<String, String> {
        val out = HashMap<String, String>()
        for (m in ATTR.findAll(s)) {
            val v = m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value ?: ""
            out.putIfAbsent(m.groupValues[1].lowercase(), v)
        }
        return out
    }
}

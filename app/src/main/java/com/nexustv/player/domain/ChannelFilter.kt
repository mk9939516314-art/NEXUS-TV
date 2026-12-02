package com.nexustv.player.domain

import com.nexustv.player.domain.model.*

private val PREFERRED = listOf(
    "Entertainment", "Movies", "News", "Sports", "Music", "Kids",
    "Education", "Documentary", "Religious", "General"
)

fun buildCatalog(channels: List<Channel>): Catalog {
    val countries = HashMap<String, Int>()
    val categories = HashMap<String, Pair<String, Int>>()
    for (c in channels) {
        c.countryCode?.let { countries[it] = (countries[it] ?: 0) + 1 }
        for (cat in c.categories) {
            val key = cat.lowercase()
            val cur = categories[key]
            categories[key] = (cur?.first ?: cat) to ((cur?.second ?: 0) + 1)
        }
    }
    val countryList = countries.map { (code, n) -> CountryInfo(code, CountryResolver.displayName(code), n) }
        .sortedBy { it.name.lowercase() }
    val rank = { name: String ->
        PREFERRED.indexOfFirst { it.equals(name, true) }.let { if (it < 0) Int.MAX_VALUE else it }
    }
    val categoryList = categories.values.map { CategoryInfo(it.first, it.second) }
        .sortedWith(compareBy<CategoryInfo> { rank(it.name) }.thenBy { it.name.lowercase() })
    return Catalog(countryList, categoryList)
}

fun List<Channel>.filterBy(q: ChannelQuery): List<Channel> {
    val text = q.text.trim().lowercase()
    var out = this.filter { c ->
        (q.countryCode == null || c.countryCode.equals(q.countryCode, true)) &&
            (q.category == null || c.hasCategory(q.category)) &&
            (!q.favouritesOnly || c.isFavourite) &&
            (text.isEmpty() || c.searchKey.contains(text))
    }
    out = when (q.sort) {
        SortMode.NAME -> out
        SortMode.COUNTRY -> out.sortedWith(compareBy<Channel> { it.countryName?.lowercase() ?: "\uFFFF" }.thenBy { it.name.lowercase() })
        SortMode.CATEGORY -> out.sortedWith(compareBy<Channel> { it.primaryCategory?.lowercase() ?: "\uFFFF" }.thenBy { it.name.lowercase() })
    }
    if (text.isNotEmpty()) out = out.sortedBy { if (it.name.lowercase().startsWith(text)) 0 else 1 }
    return out
}

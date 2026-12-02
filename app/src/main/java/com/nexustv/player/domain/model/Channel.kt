package com.nexustv.player.domain.model

import com.nexustv.player.domain.CountryResolver

data class Channel(
    val id: String,
    val name: String,
    val tvgId: String?,
    val tvgName: String?,
    val logoUrl: String?,
    val groupTitle: String?,
    val categories: List<String>,
    val countryCode: String?,
    val streamUrl: String,
    val userAgent: String?,
    val referrer: String?,
    val isFavourite: Boolean = false,
    val favOrder: Int = 0,
    val isHidden: Boolean = false,
    val isBroken: Boolean = false,
    val lastWatchedAt: Long = 0L
) {
    val countryName: String? by lazy(LazyThreadSafetyMode.NONE) { countryCode?.let { CountryResolver.displayName(it) } }

    val searchKey: String by lazy(LazyThreadSafetyMode.NONE) {
        listOfNotNull(name, tvgName, countryName, countryCode, categories.joinToString(" "))
            .joinToString(" ").lowercase()
    }

    val primaryCategory: String? get() = categories.firstOrNull()

    val initials: String
        get() = name.split(' ', '-', '.', '_')
            .mapNotNull { w -> w.firstOrNull { it.isLetterOrDigit() } }
            .take(2).joinToString("").uppercase().ifEmpty { "TV" }

    fun hasCategory(category: String): Boolean = categories.any { it.equals(category, ignoreCase = true) }
}

data class Programme(
    val channelTvgId: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val description: String?
)

data class CountryInfo(val code: String, val name: String, val count: Int)
data class CategoryInfo(val name: String, val count: Int)
data class Catalog(val countries: List<CountryInfo>, val categories: List<CategoryInfo>) {
    companion object { val EMPTY = Catalog(emptyList(), emptyList()) }
}

data class ChannelQuery(
    val text: String = "",
    val countryCode: String? = null,
    val category: String? = null,
    val favouritesOnly: Boolean = false,
    val sort: SortMode = SortMode.NAME
)

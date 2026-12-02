package com.nexustv.player

import com.nexustv.player.domain.buildCatalog
import com.nexustv.player.domain.filterBy
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.ChannelQuery
import com.nexustv.player.domain.model.SortMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelFilterTest {
    private fun ch(name: String, country: String?, cats: List<String>, fav: Boolean = false) = Channel(
        id = name, name = name, tvgId = null, tvgName = null, logoUrl = null,
        groupTitle = cats.joinToString(";"), categories = cats, countryCode = country,
        streamUrl = "http://x/$name", userAgent = null, referrer = null, isFavourite = fav
    )

    private val all = listOf(
        ch("Alpha News", "US", listOf("News")),
        ch("Beta Sports", "GB", listOf("Sports", "General")),
        ch("Gamma Kids", "FR", listOf("Kids")),
        ch("Delta News", "GB", listOf("News"), fav = true),
        ch("No Meta", null, emptyList())
    )

    @Test fun filtersByCountry() =
        assertEquals(listOf("Beta Sports", "Delta News"), all.filterBy(ChannelQuery(countryCode = "gb")).map { it.name })

    @Test fun filtersByCategoryCaseInsensitive() =
        assertEquals(listOf("Alpha News", "Delta News"), all.filterBy(ChannelQuery(category = "news")).map { it.name })

    @Test fun uncategorisedChannelsNeverMatchACategory() =
        assertEquals(false, all.filterBy(ChannelQuery(category = "General")).any { it.name == "No Meta" })

    @Test fun searchMatchesNameCountryAndCategory() {
        assertEquals(listOf("Gamma Kids"), all.filterBy(ChannelQuery(text = "gamma")).map { it.name })
        assertEquals(listOf("Gamma Kids"), all.filterBy(ChannelQuery(text = "france")).map { it.name })
        assertEquals(listOf("Alpha News", "Delta News"), all.filterBy(ChannelQuery(text = "news")).map { it.name })
    }

    @Test fun nameMatchesRankFirst() {
        val list = listOf(ch("Zed Sports", "US", listOf("Sports")), ch("Sports One", "US", listOf("Other")))
        assertEquals("Sports One", list.filterBy(ChannelQuery(text = "sports")).first().name)
    }

    @Test fun favouritesOnly() =
        assertEquals(listOf("Delta News"), all.filterBy(ChannelQuery(favouritesOnly = true)).map { it.name })

    @Test fun sortsByCountryPuttingUnknownLast() {
        val names = all.filterBy(ChannelQuery(sort = SortMode.COUNTRY)).map { it.name }
        assertEquals("No Meta", names.last())
        assertEquals("Gamma Kids", names.first()) // France sorts before United Kingdom/States
    }

    @Test fun catalogCountsAndOrdersCategories() {
        val cat = buildCatalog(all)
        assertEquals(3, cat.countries.size)
        assertEquals(listOf("News", "Sports", "Kids", "General"), cat.categories.map { it.name })
        assertEquals(2, cat.categories.first { it.name == "News" }.count)
    }
}

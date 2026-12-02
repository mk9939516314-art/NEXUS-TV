package com.nexustv.player

import com.nexustv.player.domain.CountryResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CountryResolverTest {
    @Test fun readsTvgIdSuffix() {
        assertEquals("US", CountryResolver.resolve(null, "CNN.us"))
        assertEquals("FR", CountryResolver.resolve(null, "TF1.fr@HD"))
        assertEquals("GB", CountryResolver.resolve(null, "BBCOne.uk"))
    }
    @Test fun explicitAttributeWins() = assertEquals("DE", CountryResolver.resolve("de", "x.us"))
    @Test fun attributeMayBeCountryName() = assertEquals("JP", CountryResolver.resolve("Japan", null))
    @Test fun unknownIsNull() {
        assertNull(CountryResolver.resolve(null, "Something"))
        assertNull(CountryResolver.resolve(null, null))
        assertNull(CountryResolver.resolve("zz", "x.zz"))
    }
    @Test fun displayName() = assertEquals("France", CountryResolver.displayName("FR"))
}

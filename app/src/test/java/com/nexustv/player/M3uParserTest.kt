package com.nexustv.player

import com.nexustv.player.data.parser.M3uParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {

    @Test fun extractsAllMetadata() {
        val r = M3uParser.parse(
            """
            #EXTM3U
            #EXTINF:-1 tvg-id="BBCOne.uk@SD" tvg-name="BBC One" tvg-logo="https://img.example/bbc.png" group-title="General;News",BBC One
            https://stream.example/bbc.m3u8
            """.trimIndent()
        )
        assertEquals(1, r.channels.size)
        val c = r.channels[0]
        assertEquals("BBC One", c.name)
        assertEquals("BBCOne.uk@SD", c.tvgId)
        assertEquals("BBC One", c.tvgName)
        assertEquals("https://img.example/bbc.png", c.logoUrl)
        assertEquals(listOf("General", "News"), c.categories)
        assertEquals("GB", c.countryCode)
        assertEquals("https://stream.example/bbc.m3u8", c.streamUrl)
    }

    @Test fun supportsQuotedAndUnquotedAttributes() {
        val r = M3uParser.parse(
            "#EXTINF:-1 tvg-id=abc.us tvg-logo='https://x/y.png' group-title=\"Sports\",Name, With Comma\nhttp://a/b.ts"
        )
        val c = r.channels.single()
        assertEquals("abc.us", c.tvgId)
        assertEquals("https://x/y.png", c.logoUrl)
        assertEquals("Name, With Comma", c.name)
        assertEquals("US", c.countryCode)
    }

    @Test fun commaInsideQuotedAttributeDoesNotSplitTitle() {
        val r = M3uParser.parse("#EXTINF:-1 tvg-name=\"A, B\" group-title=\"X\",Real Title\nhttp://a/b")
        assertEquals("Real Title", r.channels.single().name)
        assertEquals("A, B", r.channels.single().tvgName)
    }

    @Test fun missingLogoAndMetadataDoNotCrash() {
        val r = M3uParser.parse("#EXTINF:-1,Plain Channel\nhttp://host.example:8080/live/1")
        val c = r.channels.single()
        assertNull(c.logoUrl)
        assertNull(c.tvgId)
        assertNull(c.countryCode)
        assertTrue(c.categories.isEmpty())
        assertEquals("Plain Channel", c.name)
    }

    @Test fun nonHttpLogoIsIgnored() {
        val r = M3uParser.parse("#EXTINF:-1 tvg-logo=\"not a url\",X\nhttp://a/b")
        assertNull(r.channels.single().logoUrl)
    }

    @Test fun emptyNameFallsBackToTvgNameThenHost() {
        val r = M3uParser.parse(
            "#EXTINF:-1 tvg-name=\"Fallback\",\nhttp://a/1\n#EXTINF:-1,\nhttp://host.example/2"
        )
        assertEquals("Fallback", r.channels[0].name)
        assertEquals("host.example", r.channels[1].name)
    }

    @Test fun malformedEntriesAreSkippedAndCounted() {
        val r = M3uParser.parse(
            """
            #EXTM3U
            #EXTINF:-1,No URL follows
            #EXTINF:-1,Good
            http://a/good
            http://orphan.example/no-extinf
            #EXTINF:-1,Bad scheme
            ftp://nope/x
            #EXTINF:-1,Dangling
            """.trimIndent()
        )
        assertEquals(1, r.channels.size)
        assertEquals("Good", r.channels[0].name)
        assertEquals(4, r.skipped)
    }

    @Test fun emptyPlaylistsYieldNoChannels() {
        assertTrue(M3uParser.parse("").channels.isEmpty())
        assertTrue(M3uParser.parse("   \n\n").channels.isEmpty())
        val r = M3uParser.parse("#EXTM3U\n")
        assertTrue(r.channels.isEmpty())
        assertTrue(r.hasHeader)
    }

    @Test fun duplicateStreamUrlsAreRemoved() {
        val r = M3uParser.parse("#EXTINF:-1,A\nhttp://a/1\n#EXTINF:-1,A again\nhttp://a/1\n#EXTINF:-1,B\nhttp://a/2")
        assertEquals(2, r.channels.size)
        assertEquals(1, r.duplicates)
    }

    @Test fun readsVlcOptionsAndEpgHeader() {
        val r = M3uParser.parse(
            """
            #EXTM3U url-tvg="https://epg.example/a.xml,https://epg.example/b.xml.gz"
            #EXTINF:-1,Chan
            #EXTVLCOPT:http-referrer=https://ref.example/
            #EXTVLCOPT:http-user-agent=MyAgent/1.0
            http://a/1
            """.trimIndent()
        )
        assertEquals("https://ref.example/", r.channels[0].referrer)
        assertEquals("MyAgent/1.0", r.channels[0].userAgent)
        assertEquals(2, r.epgUrls.size)
    }

    @Test fun handlesBomAndWindowsLineEndings() {
        val r = M3uParser.parse("\uFEFF#EXTM3U\r\n#EXTINF:-1,One\r\nhttp://a/1\r\n")
        assertEquals(1, r.channels.size)
        assertEquals("One", r.channels[0].name)
    }

    @Test fun categoriesFromGroupAreSplitAndDeduplicated() {
        val r = M3uParser.parse("#EXTINF:-1 group-title=\"News; news ;Sports;\",X\nhttp://a/1")
        assertEquals(listOf("News", "Sports"), r.channels[0].categories)
    }

    @Test fun parsesLargePlaylistQuickly() {
        val sb = StringBuilder("#EXTM3U\n")
        repeat(50_000) { sb.append("#EXTINF:-1 tvg-id=\"c$it.us\" group-title=\"News\",Chan $it\nhttp://h/$it.m3u8\n") }
        val t = System.currentTimeMillis()
        val r = M3uParser.parse(sb.toString())
        assertEquals(50_000, r.channels.size)
        assertTrue("took too long", System.currentTimeMillis() - t < 5_000)
    }
}

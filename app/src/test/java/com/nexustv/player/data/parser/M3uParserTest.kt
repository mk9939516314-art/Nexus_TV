package com.nexustv.player.data.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {
    private val parser = M3uParser()

    @Test fun parsesMetadataFromExtinf() {
        val r = parser.parse(
            """
            #EXTM3U x-tvg-url="https://example.com/guide.xml"
            #EXTINF:-1 tvg-id="NDTVIndia.in@SD" tvg-logo="https://img/ndtv.png" tvg-country="IN" group-title="News",NDTV India (720p)
            https://live.example.com/ndtv/index.m3u8
            """.trimIndent()
        )
        assertTrue(r.hadHeader)
        assertEquals("https://example.com/guide.xml", r.epgUrl)
        assertEquals(1, r.entries.size)
        val e = r.entries[0]
        assertEquals("NDTV India (720p)", e.name)
        assertEquals("NDTVIndia.in@SD", e.tvgId)
        assertEquals("https://img/ndtv.png", e.tvgLogo)
        assertEquals("IN", e.tvgCountry)
        assertEquals("News", e.groupTitle)
        assertEquals("https://live.example.com/ndtv/index.m3u8", e.url)
    }

    @Test fun handlesUnquotedAttributesAndMissingLogo() {
        val r = parser.parse("#EXTM3U\n#EXTINF:-1 tvg-id=DDNews.in group-title=News,DD News\nhttp://a.b/c.m3u8\n")
        val e = r.entries.single()
        assertEquals("DDNews.in", e.tvgId)
        assertNull(e.tvgLogo)
        assertEquals("DD News", e.name)
    }

    @Test fun nameWithCommaInsideQuotedAttribute() {
        val r = parser.parse("#EXTM3U\n#EXTINF:-1 tvg-name=\"A, B\" group-title=\"Kids\",Real Name\nhttps://x/y.m3u8")
        assertEquals("Real Name", r.entries.single().name)
        assertEquals("A, B", r.entries.single().tvgName)
    }

    @Test fun skipsMalformedEntriesWithoutCrashing() {
        val r = parser.parse(
            """
            #EXTM3U
            #EXTINF:-1,No URL follows
            #EXTINF:-1,Good One
            https://ok.example/1.m3u8
            #EXTINF:-1,Bad scheme
            rtmp://nope/stream
            just garbage line
            """.trimIndent()
        )
        assertEquals(listOf("Good One"), r.entries.map { it.name })
        assertTrue(r.malformed >= 2)
    }

    @Test fun emptyPlaylistGivesNoEntries() {
        val r = parser.parse("")
        assertEquals(0, r.entries.size)
        val r2 = parser.parse("#EXTM3U\n")
        assertEquals(0, r2.entries.size)
    }

    @Test fun stripsBomAndReadsVlcOptions() {
        val r = parser.parse(
            "﻿#EXTM3U\n#EXTINF:-1,Channel\n#EXTVLCOPT:http-referrer=https://ref.example/\n#EXTVLCOPT:http-user-agent=Mozilla/5.0\nhttps://s.example/live.m3u8\n"
        )
        assertTrue(r.hadHeader)
        val e = r.entries.single()
        assertEquals("https://ref.example/", e.referrer)
        assertEquals("Mozilla/5.0", e.userAgent)
    }

    @Test fun extgrpUsedWhenNoGroupTitle() {
        val r = parser.parse("#EXTM3U\n#EXTINF:-1,Music One\n#EXTGRP:Music\nhttps://m.example/1.m3u8")
        assertEquals("Music", r.entries.single().groupTitle)
    }
}

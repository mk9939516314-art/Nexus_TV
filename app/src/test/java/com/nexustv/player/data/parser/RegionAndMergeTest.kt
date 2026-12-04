package com.nexustv.player.data.parser

import com.nexustv.player.data.source.SourceScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionAndMergeTest {

    private fun entry(name: String, url: String, attrs: Map<String, String> = emptyMap(), group: String? = null) =
        M3uEntry(name = name, url = url, attributes = attrs, groupTitle = group)

    @Test fun indiaDetectedFromCountryIdOrGroup() {
        assertTrue(RegionFilter.accept(entry("A", "https://a/1", mapOf("tvg-country" to "IN")), SourceScope.MIXED, true))
        assertTrue(RegionFilter.accept(entry("B", "https://a/2", mapOf("tvg-id" to "StarSports1.in@HD")), SourceScope.MIXED, true))
        assertTrue(RegionFilter.accept(entry("C", "https://a/3", group = "India"), SourceScope.MIXED, true))
        assertTrue(RegionFilter.accept(entry("D", "https://a/4"), SourceScope.INDIA, true))
    }

    @Test fun nonIndianChannelsRejectedWhenIndiaOnly() {
        assertFalse(RegionFilter.accept(entry("BBC", "https://a/5", mapOf("tvg-id" to "BBCOne.uk", "tvg-country" to "UK")), SourceScope.MIXED, true))
        assertFalse(RegionFilter.accept(entry("X", "https://a/6", group = "News"), SourceScope.MIXED, true))
        assertTrue(RegionFilter.accept(entry("X", "https://a/6", group = "News"), SourceScope.MIXED, false))
    }

    @Test fun youtubeLinksAlwaysSkipped() {
        assertFalse(RegionFilter.accept(entry("Y", "https://www.youtube.com/watch?v=abc"), SourceScope.INDIA, true))
        assertFalse(RegionFilter.accept(entry("Y", "https://youtu.be/abc"), SourceScope.INDIA, false))
    }

    @Test fun cleanNameRemovesQualityAndMarkers() {
        val c = MetadataExtractor.cleanName("Aaj Tak (720p) [Not 24/7]")
        assertEquals("Aaj Tak", c.name)
        assertEquals("720p", c.quality)
        assertTrue(c.notAlwaysOn)
        assertTrue(MetadataExtractor.cleanName("Zee News [Geo-blocked]").geoBlocked)
    }

    @Test fun idKeyDropsFeedSuffixAndRejectsJunk() {
        assertEquals("ndtvindia.in", MetadataExtractor.idKey("NDTVIndia.in@SD"))
        assertEquals(null, MetadataExtractor.idKey(""))
    }

    private fun input(id: String, src: String, order: Int, url: String, name: String, tvgId: String? = null) =
        MergeInput(id, src, order, url, name, tvgId, null, null, emptySet(), setOf("IN"))

    @Test fun duplicatesAcrossSourcesBecomeOneChannel() {
        val merged = ChannelMerger.merge(
            listOf(
                input("1", "iptv-org", 0, "https://a/ndtv.m3u8", "NDTV India (720p)", "NDTVIndia.in@SD"),
                input("2", "free-tv", 1, "https://b/ndtv.m3u8", "NDTV India", null),
                input("3", "nexus", 2, "https://a/ndtv.m3u8/", "NDTV India HD", "NDTVIndia.in"),
                input("4", "free-tv", 1, "https://c/aajtak.m3u8", "Aaj Tak", null),
            )
        )
        assertEquals(2, merged.size)
        val ndtv = merged.first { it.name.startsWith("NDTV") }
        assertEquals("id:ndtvindia.in", ndtv.key)
        assertEquals(listOf("iptv-org", "free-tv", "nexus"), ndtv.sourceIds)
        assertEquals(3, ndtv.streamIds.size)
        // the trailing-slash URL is the same stream after normalisation for linking, but raw URLs are kept distinct
        assertTrue(ndtv.distinctUrls.size >= 2)
        assertEquals("n:aajtak", merged.first { it.name == "Aaj Tak" }.key)
    }

    @Test fun mergeIsStableForSameInput() {
        val list = listOf(
            input("1", "s1", 0, "https://a/1", "Colors TV", "ColorsTV.in"),
            input("2", "s2", 1, "https://a/2", "Colors TV HD", null),
        )
        assertEquals(ChannelMerger.merge(list).map { it.key }, ChannelMerger.merge(list.reversed()).map { it.key })
    }

    @Test fun emptyInputGivesEmptyOutput() {
        assertTrue(ChannelMerger.merge(emptyList()).isEmpty())
    }
}

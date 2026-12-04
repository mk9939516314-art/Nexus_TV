package com.nexustv.player.lineup

import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.StreamStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LineupTest {
    private val rows = LineupCatalog.parseCsv(asset("lineup.csv"))
    private val catalog = LineupCatalog(rows, LineupCatalog.parseAliases(asset("lineup_aliases.json")))

    private fun asset(name: String): String {
        val candidates = listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name"))
        return candidates.first { it.exists() }.readText()
    }

    @Test fun allRowsParsed() {
        assertEquals(670, rows.size)
        assertEquals(670, rows.map { it.number }.toSet().size)
    }

    @Test fun hdAndSdBecomeOneChannel() {
        val ref = catalog.byNumber(115)!!
        assertEquals(ref.channelId, catalog.byNumber(117)!!.channelId)
        val ch = catalog.channel(ref.channelId)!!
        assertEquals("Star Plus", ch.name)
        assertEquals(115, ch.number)
        assertEquals(1, ch.feeds.size)
        assertEquals(listOf(115, 117), ch.allNumbers)
    }

    @Test fun sportsLanguagesAreOneChannelDefaultHindi() {
        val ids = listOf(454, 455, 459, 460, 1547, 1445, 1645).map { catalog.byNumber(it)!!.channelId }.toSet()
        assertEquals(1, ids.size)
        val ch = catalog.channel(ids.first())!!
        assertEquals("Star Sports 1", ch.name)
        assertEquals("Hindi", ch.defaultFeed.language)
        assertEquals(459, ch.number)
        assertEquals("Tamil", catalog.byNumber(1547)!!.language)
        assertEquals("English", catalog.byNumber(455)!!.language)
        assertEquals(setOf("English", "Hindi", "Tamil", "Telugu", "Kannada"), ch.feeds.map { it.language }.toSet())
    }

    @Test fun singleFeedPrefersHindiLabel() {
        val ch = catalog.channel(catalog.byNumber(708)!!.channelId)!!
        assertEquals(1, ch.feeds.size)
        assertEquals("Hindi", ch.feeds[0].language)
    }

    @Test fun matchesPlaylistNames() {
        fun id(n: Int) = catalog.byNumber(n)!!.channelId
        assertEquals(id(115), catalog.match("Star Plus HD (1080p)", null)?.channelId)
        assertEquals(id(509), catalog.match("Aaj Tak", "AajTak.in@SD")?.channelId)
        assertEquals(FeedRef(id(459), "Hindi"), catalog.match("Star Sports 1 Hindi (1080p)", null))
        assertEquals(FeedRef(id(459), "English"), catalog.match("Star Sports 1", null))
        assertEquals(id(128), catalog.match("Sony TV", null)?.channelId)
        assertEquals(id(1150), catalog.match("Zee Madhya Pradesh Chhattisgarh", null)?.channelId)
        assertEquals(id(509), catalog.match("Unknown name", "AajTak.in")?.channelId)
        assertEquals(id(662), catalog.match("Nick HD+", null)?.channelId)
        assertNull(catalog.match("Some Random Foreign Channel", null))
    }

    @Test fun builderListsOnlyWorkingFeeds() {
        fun ch(key: String, name: String, status: StreamStatus) =
            Channel(key, name, null, null, emptyList(), listOf("IN"), listOf("s"), 1, 1, status, null, false, false, 0, name)
        val tv = TvLineupBuilder.build(
            catalog,
            listOf(
                ch("a", "Star Plus", StreamStatus.WORKING),
                ch("b", "Star Sports 1 Hindi", StreamStatus.WORKING),
                ch("c", "Star Sports 1", StreamStatus.WORKING),
                ch("d", "Colors", StreamStatus.BROKEN),
                ch("e", "Zee TV", StreamStatus.UNKNOWN),
            ),
        )
        assertEquals(listOf("Star Plus", "Star Sports 1"), tv.map { it.name })
        val sports = tv[1]
        assertEquals(459, sports.number)
        assertEquals(listOf("English", "Hindi"), sports.languages.sorted())
        assertEquals("Hindi", sports.defaultFeed.language)
        assertEquals(TvGenre.SPORTS, sports.genre)
        assertEquals(TvGenre.HINDI_ENTERTAINMENT, tv[0].genre)
    }

    @Test fun genresLookRight() {
        val tvGenre = { n: Int -> val c = catalog.channel(catalog.byNumber(n)!!.channelId)!!; TvGenre.of(c.genre, c.defaultFeed.language, c.number, c.name) }
        assertEquals(TvGenre.HINDI_NEWS, tvGenre(509))
        assertEquals(TvGenre.ENGLISH_NEWS, tvGenre(604))
        assertEquals(TvGenre.BUSINESS, tvGenre(590))
        assertEquals(TvGenre.INTERNATIONAL, tvGenre(633))
        assertEquals(TvGenre.TAMIL, tvGenre(1504))
        assertEquals(TvGenre.REGIONAL_NEWS, tvGenre(1130))
        assertEquals(TvGenre.KIDS, tvGenre(663))
        assertNotNull(tvGenre(1055))
        assertTrue(catalog.channels.size in 500..600)
    }
}

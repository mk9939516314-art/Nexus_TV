package com.nexustv.player.domain

import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.SortMode
import com.nexustv.player.domain.model.StreamStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelFilterTest {
    private fun ch(name: String, cats: List<String> = emptyList(), countries: List<String> = listOf("IN"), fav: Boolean = false, hidden: Boolean = false, status: StreamStatus = StreamStatus.UNKNOWN) =
        Channel(name.lowercase(), name, null, null, cats, countries, listOf("s"), 1, 1, status, null, fav, hidden, 0, name)

    private val all = listOf(
        ch("Aaj Tak", listOf("News"), status = StreamStatus.WORKING),
        ch("Star Sports 1", listOf("Sports"), fav = true),
        ch("Zee Cinema", listOf("Movies")),
        ch("Sun TV", listOf("Entertainment")),
        ch("Hidden One", hidden = true),
        ch("BBC One", countries = listOf("GB")),
    )

    @Test fun searchMatchesNameAndCategory() {
        assertEquals(listOf("Aaj Tak"), ChannelFilter.apply(all, ChannelQuery(text = "aaj")).map { it.name })
        assertEquals(listOf("Star Sports 1"), ChannelFilter.apply(all, ChannelQuery(text = "sports")).map { it.name })
        assertEquals(listOf("Star Sports 1"), ChannelFilter.apply(all, ChannelQuery(text = "starsports")).map { it.name })
    }

    @Test fun hiddenChannelsNeverShown() {
        assertEquals(0, ChannelFilter.apply(all, ChannelQuery(text = "hidden")).size)
    }

    @Test fun filtersCombine() {
        assertEquals(listOf("Star Sports 1"), ChannelFilter.apply(all, ChannelQuery(favoritesOnly = true)).map { it.name })
        assertEquals(listOf("Aaj Tak"), ChannelFilter.apply(all, ChannelQuery(onlyWorking = true)).map { it.name })
        assertEquals(listOf("BBC One"), ChannelFilter.apply(all, ChannelQuery(country = "GB")).map { it.name })
        assertEquals(listOf("Zee Cinema"), ChannelFilter.apply(all, ChannelQuery(category = "movies")).map { it.name })
    }

    @Test fun sortsByName() {
        val names = ChannelFilter.apply(all, ChannelQuery(sort = SortMode.NAME)).map { it.name }
        assertEquals(names.sortedBy { it.lowercase() }, names)
    }
}

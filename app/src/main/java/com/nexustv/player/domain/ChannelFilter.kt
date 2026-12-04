package com.nexustv.player.domain

import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.Countries
import com.nexustv.player.domain.model.GroupCount
import com.nexustv.player.domain.model.SortMode
import com.nexustv.player.domain.model.StreamStatus
import java.util.Locale

data class ChannelQuery(
    val text: String = "",
    val category: String? = null,
    val country: String? = null,
    val favoritesOnly: Boolean = false,
    val onlyWorking: Boolean = false,
    val sort: SortMode = SortMode.NAME,
)

/** In-memory filtering: instant, and never touches the network or re-parses a playlist. */
object ChannelFilter {

    private val NON_ALNUM = Regex("[^\\p{L}\\p{N}]")

    fun apply(
        channels: List<Channel>,
        query: ChannelQuery,
        countryName: (String) -> String = Countries::name,
    ): List<Channel> {
        val tokens = query.text.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        val compactQuery = query.text.lowercase(Locale.ROOT).replace(NON_ALNUM, "")

        val filtered = channels.asSequence()
            .filter { !it.isHidden }
            .filter { query.category == null || it.categories.any { c -> c.equals(query.category, ignoreCase = true) } }
            .filter { query.country == null || it.countries.any { c -> c.equals(query.country, ignoreCase = true) } }
            .filter { !query.favoritesOnly || it.isFavorite }
            .filter { !query.onlyWorking || it.status == StreamStatus.WORKING }
            .filter { ch ->
                if (tokens.isEmpty()) return@filter true
                val haystack = buildString {
                    append(ch.searchText.lowercase(Locale.ROOT)); append(' ')
                    append(ch.name.lowercase(Locale.ROOT)); append(' ')
                    ch.categories.forEach { append(it.lowercase(Locale.ROOT)).append(' ') }
                    ch.countries.forEach { append(countryName(it).lowercase(Locale.ROOT)).append(' ').append(it.lowercase(Locale.ROOT)).append(' ') }
                }
                val compactName = ch.name.lowercase(Locale.ROOT).replace(NON_ALNUM, "")
                tokens.all { it in haystack } || (compactQuery.length >= 3 && compactQuery in compactName)
            }
            .toList()

        val byName = compareBy<Channel> { it.name.lowercase(Locale.ROOT) }
        return when (query.sort) {
            SortMode.NAME -> filtered.sortedWith(byName)
            SortMode.COUNTRY -> filtered.sortedWith(
                compareBy<Channel> { it.countries.firstOrNull()?.let(countryName) ?: "￿" }.then(byName)
            )
            SortMode.CATEGORY -> filtered.sortedWith(
                compareBy<Channel> { it.categories.firstOrNull() ?: "￿" }.then(byName)
            )
        }
    }

    fun categoryCounts(channels: List<Channel>): List<GroupCount> {
        val counts = HashMap<String, Int>()
        channels.forEach { ch -> ch.categories.forEach { counts[it] = (counts[it] ?: 0) + 1 } }
        val featured = listOf("Entertainment", "Movies", "News", "Sports", "Music", "Kids", "Education", "Documentary", "Religious", "General")
        val first = featured.mapNotNull { name -> counts[name]?.let { GroupCount(name, it) } }
        val rest = counts.filterKeys { it !in featured }.map { GroupCount(it.key, it.value) }.sortedByDescending { it.count }
        return first + rest
    }

    fun countryCounts(channels: List<Channel>): List<GroupCount> {
        val counts = HashMap<String, Int>()
        channels.forEach { ch -> ch.countries.forEach { counts[it] = (counts[it] ?: 0) + 1 } }
        return counts.map { GroupCount(it.key, it.value) }.sortedByDescending { it.count }
    }
}

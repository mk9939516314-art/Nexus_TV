package com.nexustv.player.lineup

import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.StreamStatus

/** A playable language feed: the merged playlist channels that carry it. */
data class TvFeed(
    val language: String,
    val numbers: List<Int>,
    val channelKeys: List<String>,
    val hd: Boolean,
)

/** A channel as the TV shows it: operator number, one entry per channel, languages inside. */
data class TvChannel(
    val id: String,
    val number: Int,
    val name: String,
    val logo: String?,
    val genre: TvGenre,
    val catalogGenre: String,
    val feeds: List<TvFeed>,
    val fta: Boolean,
) {
    val languages: List<String> get() = feeds.map { it.language }
    val hd: Boolean get() = feeds.any { it.hd }
    val defaultFeed: TvFeed get() = feeds.firstOrNull { it.language.equals("Hindi", true) } ?: feeds.first()
    fun feed(language: String?): TvFeed = feeds.firstOrNull { it.language.equals(language, true) } ?: defaultFeed
    val allKeys: List<String> get() = feeds.flatMap { it.channelKeys }
}

/** Genre sections like an Indian DTH guide. Order here is the order on screen. */
enum class TvGenre(val label: String, val short: String) {
    HINDI_ENTERTAINMENT("Hindi Entertainment", "Hindi GEC"),
    HINDI_MOVIES("Hindi Movies", "Movies"),
    SPORTS("Sports", "Sports"),
    HINDI_NEWS("Hindi News", "News"),
    ENGLISH_NEWS("English News", "Eng News"),
    BUSINESS("Business News", "Business"),
    ENGLISH("English Entertainment", "English"),
    ENGLISH_MOVIES("English Movies", "Eng Movies"),
    KIDS("Kids", "Kids"),
    INFOTAINMENT("Infotainment", "Infotainment"),
    MUSIC("Music", "Music"),
    DEVOTIONAL("Devotional", "Devotional"),
    REGIONAL_NEWS("Regional News", "Reg. News"),
    MARATHI("Marathi", "Marathi"),
    BENGALI("Bengali", "Bangla"),
    TELUGU("Telugu", "Telugu"),
    TAMIL("Tamil", "Tamil"),
    KANNADA("Kannada", "Kannada"),
    MALAYALAM("Malayalam", "Malayalam"),
    GUJARATI("Gujarati", "Gujarati"),
    ODIA("Odia", "Odia"),
    PUNJABI("Punjabi", "Punjabi"),
    NORTH_EAST("North East & Others", "Others"),
    INTERNATIONAL("International News", "World");

    companion object {
        private val REGIONAL = mapOf(
            "Marathi" to MARATHI, "Bengali" to BENGALI, "Telugu" to TELUGU, "Tamil" to TAMIL,
            "Kannada" to KANNADA, "Malayalam" to MALAYALAM, "Gujarati" to GUJARATI, "Odia" to ODIA,
            "Punjabi" to PUNJABI, "Assamese" to NORTH_EAST,
        )
        private val BUSINESS_WORDS = listOf("business", "cnbc", "et now", "profit", "bloomberg", "awaaz", "bajaar")
        private val WORLD = listOf("cnn intl", "bbc news", "al jazeera", "channel news asia", "france 24", "tv5 monde",
            "dw", "abc australia", "russia today", "nhk world")

        fun of(catalogGenre: String, language: String, number: Int, name: String): TvGenre {
            val lname = name.lowercase()
            REGIONAL[language]?.let { return it }
            return when (catalogGenre) {
                "Sports" -> SPORTS
                "Kids" -> KIDS
                "Knowledge & Lifestyle" -> INFOTAINMENT
                "Music" -> MUSIC
                "Spiritual" -> DEVOTIONAL
                "News" -> when {
                    BUSINESS_WORDS.any { it in lname } -> BUSINESS
                    WORLD.any { lname == it || lname.startsWith("$it ") } -> INTERNATIONAL
                    number >= 1100 -> if (language == "Hindi") REGIONAL_NEWS else NORTH_EAST
                    language == "English" -> ENGLISH_NEWS
                    else -> HINDI_NEWS
                }
                "Movies" -> when {
                    language == "English" -> ENGLISH_MOVIES
                    else -> HINDI_MOVIES
                }
                else -> when {
                    language == "English" -> ENGLISH
                    number >= 1100 && language != "Hindi" -> NORTH_EAST
                    else -> HINDI_ENTERTAINMENT
                }
            }
        }
    }
}

object TvLineupBuilder {

    /**
     * Builds the channel line-up from merged playlist channels. Only feeds that are confirmed to
     * play (status WORKING) are listed, so the viewer never sees a channel that can't be tuned.
     */
    fun build(catalog: LineupCatalog, channels: List<Channel>, includeUnchecked: Boolean = false): List<TvChannel> {
        val keysByFeed = HashMap<FeedRef, MutableList<Channel>>()
        for (ch in channels) {
            val ok = ch.status == StreamStatus.WORKING || (includeUnchecked && ch.status == StreamStatus.UNKNOWN)
            if (!ok) continue
            val ref = catalog.match(ch.name, ch.tvgId) ?: continue
            keysByFeed.getOrPut(ref) { ArrayList() } += ch
        }
        val byChannel = keysByFeed.entries.groupBy { it.key.channelId }
        return byChannel.mapNotNull { (id, entries) ->
            val logical = catalog.channel(id) ?: return@mapNotNull null
            val feeds = logical.feeds.mapNotNull { lf ->
                val matched = entries.firstOrNull { it.key.language.equals(lf.language, true) }?.value ?: return@mapNotNull null
                TvFeed(
                    language = lf.language,
                    numbers = lf.numbers,
                    channelKeys = matched.sortedWith(compareByDescending<Channel> { it.status == StreamStatus.WORKING }.thenByDescending { it.sourceCount }).map { it.key },
                    hd = lf.hasHd,
                )
            }
            if (feeds.isEmpty()) return@mapNotNull null
            val default = feeds.firstOrNull { it.language.equals("Hindi", true) } ?: feeds.first()
            val number = default.numbers.min()
            val primaryLanguage = default.language
            TvChannel(
                id = id,
                number = number,
                name = logical.name,
                logo = entries.flatMap { it.value }.firstNotNullOfOrNull { it.logo?.takeIf { l -> l.startsWith("http") } },
                genre = TvGenre.of(logical.genre, primaryLanguage, number, logical.name),
                catalogGenre = logical.genre,
                feeds = feeds,
                fta = logical.fta,
            )
        }.sortedBy { it.number }
    }

    /** Channel keys of merged playlist channels that belong to the line-up (used for scanning). */
    fun lineupKeys(catalog: LineupCatalog, channels: List<Channel>): List<String> =
        channels.filter { catalog.match(it.name, it.tvgId) != null }.map { it.key }
}

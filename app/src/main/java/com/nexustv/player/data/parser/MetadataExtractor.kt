package com.nexustv.player.data.parser

import com.nexustv.player.data.source.SourceScope
import java.util.Locale

data class CleanName(
    val name: String,
    val quality: String?,
    val geoBlocked: Boolean,
    val notAlwaysOn: Boolean,
)

/**
 * Derives country, category and display information strictly from playlist metadata.
 * Nothing is guessed: a channel only gets a category or country when the playlist says so.
 */
object MetadataExtractor {

    private val QUALITY = Regex("""\(\s*(\d{3,4}p|4K|UHD|FHD|HD|SD)\s*\)""", RegexOption.IGNORE_CASE)
    private val BRACKET = Regex("""\[([^\]]*)]""")
    private val MARKERS = Regex("[ⓈⒼⓎⒸ]") // Ⓢ Ⓖ Ⓨ Ⓒ used by Free-TV
    private val SPACES = Regex("\\s+")
    private val QUALITY_WORDS = Regex("\\b(hd|sd|fhd|uhd|4k)\\b")
    private val NON_ALNUM = Regex("[^\\p{L}\\p{N}]")
    private val ID_PATTERN = Regex("^[a-z0-9][a-z0-9_.+\\-]*\\.[a-z]{2}$")
    private val COUNTRY_CODE = Regex("^[A-Za-z]{2}$")

    /** Canonical category names; playlist group titles are only trusted when they map here. */
    private val CATEGORY_MAP = mapOf(
        "news" to "News",
        "entertainment" to "Entertainment",
        "movies" to "Movies", "movie" to "Movies", "film" to "Movies", "films" to "Movies",
        "sports" to "Sports", "sport" to "Sports",
        "music" to "Music",
        "kids" to "Kids", "children" to "Kids",
        "animation" to "Animation",
        "education" to "Education", "educational" to "Education",
        "documentary" to "Documentary", "documentaries" to "Documentary",
        "religious" to "Religious", "religion" to "Religious", "devotional" to "Religious", "spiritual" to "Religious",
        "general" to "General",
        "business" to "Business",
        "comedy" to "Comedy",
        "cooking" to "Cooking", "food" to "Cooking",
        "culture" to "Culture",
        "lifestyle" to "Lifestyle",
        "family" to "Family",
        "classic" to "Classic",
        "legislative" to "Legislative",
        "science" to "Science",
        "series" to "Series",
        "shop" to "Shopping", "shopping" to "Shopping",
        "travel" to "Travel",
        "weather" to "Weather",
        "outdoor" to "Outdoor",
        "relax" to "Relax",
        "auto" to "Auto",
    )

    /** Group titles that name India (e.g. Free-TV uses group-title="India"). */
    private val INDIA_WORDS = setOf("india", "indian", "bharat")

    private val ID_SUFFIX_TO_COUNTRY = mapOf("uk" to "GB")

    fun cleanName(raw: String): CleanName {
        var name = raw
        var quality: String? = null
        QUALITY.find(name)?.let { quality = it.groupValues[1].let { q -> if (q.endsWith("p", true)) q.lowercase(Locale.ROOT) else q.uppercase(Locale.ROOT) } }
        name = name.replace(QUALITY, " ")
        var geo = false
        var notAlways = false
        BRACKET.findAll(name).forEach { m ->
            val tag = m.groupValues[1].lowercase(Locale.ROOT)
            if ("geo" in tag) geo = true
            if ("24/7" in tag) notAlways = true
        }
        name = name.replace(BRACKET, " ")
        if (raw.contains('Ⓖ')) geo = true
        if (raw.contains('Ⓢ') && quality == null) quality = "SD"
        name = name.replace(MARKERS, " ").replace(SPACES, " ").trim()
        if (name.isEmpty()) name = raw.trim()
        return CleanName(name, quality, geo, notAlways)
    }

    /** Normalised name used for duplicate detection and EPG matching. */
    fun nameKey(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val base = cleanName(name).name.lowercase(Locale.ROOT)
            .replace(QUALITY_WORDS, " ")
            .replace(NON_ALNUM, "")
        return base.takeIf { it.length >= 2 }
    }

    /** Normalised tvg-id (feed suffix like "@SD" removed), or null if it doesn't look like a real id. */
    fun idKey(tvgId: String?): String? {
        val id = tvgId?.trim()?.substringBefore('@')?.lowercase(Locale.ROOT) ?: return null
        return id.takeIf { ID_PATTERN.matches(it) }
    }

    fun groupTokens(group: String?): List<String> =
        group?.split(';', ',', '/', '|')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

    fun categories(entry: M3uEntry): Set<String> {
        val out = LinkedHashSet<String>()
        for (token in groupTokens(entry.groupTitle) + groupTokens(entry.attributes["tvg-group"])) {
            CATEGORY_MAP[token.lowercase(Locale.ROOT)]?.let { out += it }
        }
        return out
    }

    fun countries(entry: M3uEntry, scope: SourceScope): Set<String> {
        val out = LinkedHashSet<String>()
        if (scope == SourceScope.INDIA) out += "IN"
        entry.tvgCountry?.split(';', ',', '|', ' ')?.map { it.trim() }?.forEach { code ->
            if (COUNTRY_CODE.matches(code)) out += code.uppercase(Locale.ROOT).let { if (it == "UK") "GB" else it }
        }
        idKey(entry.tvgId)?.let { id ->
            val suffix = id.substringAfterLast('.')
            out += (ID_SUFFIX_TO_COUNTRY[suffix] ?: suffix.uppercase(Locale.ROOT))
        }
        for (token in groupTokens(entry.groupTitle)) {
            if (token.lowercase(Locale.ROOT) in INDIA_WORDS) out += "IN"
        }
        return out
    }

    fun isYouTube(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return "youtube.com/" in lower || "youtu.be/" in lower
    }
}

/** Decides which playlist entries get stored. */
object RegionFilter {
    fun accept(entry: M3uEntry, scope: SourceScope, indiaOnly: Boolean): Boolean {
        // YouTube pages are not media streams; ExoPlayer can't play them.
        if (MetadataExtractor.isYouTube(entry.url)) return false
        if (!indiaOnly) return true
        return "IN" in MetadataExtractor.countries(entry, scope)
    }
}

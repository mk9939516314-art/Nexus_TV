package com.nexustv.player.lineup

import java.util.Locale

/** One row of the operator channel list (one LCN). */
data class LineupRow(
    val number: Int,
    val name: String,
    val hd: Boolean,
    val genre: String,
    val language: String,
    val fta: Boolean,
)

/** A language feed of a logical channel. Most channels have exactly one. */
data class LineupFeed(
    val language: String,
    /** All operator numbers that tune this feed, lowest first. */
    val numbers: List<Int>,
    val names: List<String>,
    val hasHd: Boolean,
)

/**
 * One channel as a viewer thinks of it: "Star Plus" is a single channel even though the
 * operator lists an HD (115) and an SD (117) variant, and "Star Sports 1" is a single channel
 * with Hindi / English / Tamil / Telugu / Kannada commentary feeds.
 */
data class LogicalChannel(
    val id: String,
    val name: String,
    val genre: String,
    val feeds: List<LineupFeed>,
    val fta: Boolean,
) {
    val allNumbers: List<Int> get() = feeds.flatMap { it.numbers }.sorted()
    val defaultFeed: LineupFeed get() = feeds.firstOrNull { it.language.equals("Hindi", true) } ?: feeds.first()
    /** The number shown in lists: the lowest number of the default (Hindi when available) feed. */
    val number: Int get() = defaultFeed.numbers.min()
    fun feed(language: String): LineupFeed? = feeds.firstOrNull { it.language.equals(language, true) }
}

data class FeedRef(val channelId: String, val language: String)

/** Normalisation shared by the catalog and the playlist matcher. */
object LineupKeys {
    private val HD_PLUS = Regex("\\bhd\\s*\\+")
    private val BRACKETS = Regex("[(\\[][^)\\]]*[)\\]]")
    private val QUALITY = Regex("\\b(hd|sd|fhd|uhd|4k|\\d{3,4}[pi]|hevc|h\\.?265)\\b")
    private val FILLER = Regex("\\b(tv|television|channel)\\b")
    private val NON_ALNUM = Regex("[^a-z0-9]")
    private val MARKERS = Regex("[ⓈⒼⓎⓉ]")

    fun norm(raw: String, dropFiller: Boolean = false): String {
        var s = raw.lowercase(Locale.ROOT)
        s = MARKERS.replace(s, " ")
        s = HD_PLUS.replace(s, " ")
        s = s.replace("&", " and ").replace("+", " plus ")
        s = BRACKETS.replace(s, " ")
        s = QUALITY.replace(s, " ")
        if (dropFiller) s = FILLER.replace(s, " ")
        return NON_ALNUM.replace(s, "")
    }

    fun keys(name: String): Set<String> =
        setOf(norm(name), norm(name, dropFiller = true)).filterTo(LinkedHashSet()) { it.length >= 2 }

    /** "StarSports1Hindi.in@HD" → "StarSports1Hindi". */
    fun tvgIdBase(tvgId: String?): String? {
        val id = tvgId?.trim()?.substringBefore('@')?.takeIf { it.isNotEmpty() } ?: return null
        return id.replace(Regex("\\.[A-Za-z]{2}$"), "").takeIf { it.length >= 2 }
    }
}

class LineupCatalog(rows: List<LineupRow>, aliases: Map<String, String> = emptyMap()) {

    val channels: List<LogicalChannel>
    private val byId: Map<String, LogicalChannel>
    private val byNumber: Map<Int, FeedRef>
    private val keyIndex = HashMap<String, FeedRef>()

    init {
        data class Acc(val id: String, var name: String, val genre: String, var fta: Boolean, val family: Boolean,
                       val feeds: LinkedHashMap<String, MutableList<LineupRow>> = LinkedHashMap())

        val acc = LinkedHashMap<String, Acc>()
        val numberRefs = HashMap<Int, FeedRef>()
        for (row in rows) {
            val fam = FAMILY.matchEntire(row.name.trim())
            val base: String
            val language: String
            if (fam != null) {
                base = fam.groupValues[1]
                language = fam.groupValues[2].ifEmpty { row.language }
            } else {
                base = LOGICAL_MERGE[row.name] ?: HD_SUFFIX.replace(row.name.trim(), "").trim()
                language = row.language
            }
            val id = LineupKeys.norm(base, true).ifEmpty { LineupKeys.norm(base) }
            val a = acc.getOrPut(id) { Acc(id, base, row.genre, row.fta, fam != null) }
            if (!row.hd && a.name != base && fam == null) a.name = base
            a.fta = a.fta && row.fta
            // Non-family channels have a single feed; extra languages arrive as audio tracks in the stream.
            val feedLang = if (fam != null) language else a.feeds.keys.firstOrNull() ?: language
            a.feeds.getOrPut(feedLang) { ArrayList() } += row
            numberRefs[row.number] = FeedRef(id, feedLang)
        }

        channels = acc.values.map { a ->
            val feeds = a.feeds.map { (lang, list) ->
                val primaryLang = if (a.family) lang else preferredLanguage(list)
                LineupFeed(
                    language = primaryLang,
                    numbers = list.map { it.number }.sorted(),
                    names = list.map { it.name },
                    hasHd = list.any { it.hd },
                )
            }
            LogicalChannel(a.id, displayName(a.name), a.genre, feeds, a.fta)
        }.sortedBy { it.number }
        byId = channels.associateBy { it.id }

        // Re-key numbers with the final (possibly renamed) feed language.
        byNumber = numberRefs.mapValues { (_, ref) ->
            val ch = byId.getValue(ref.channelId)
            val lang = if (ch.feeds.size == 1) ch.feeds[0].language else ref.language
            FeedRef(ref.channelId, lang)
        }

        for (ch in channels) {
            for (feed in ch.feeds) {
                val ref = FeedRef(ch.id, feed.language)
                for (n in feed.names) {
                    LineupKeys.keys(n).forEach { keyIndex.putIfAbsent(it, ref) }
                    if (ch.feeds.size == 1) LineupKeys.keys(HD_SUFFIX.replace(n, "")).forEach { keyIndex.putIfAbsent(it, ref) }
                }
                if (ch.feeds.size > 1) LineupKeys.keys("${ch.name} ${feed.language}").forEach { keyIndex.putIfAbsent(it, ref) }
            }
        }
        for ((alias, target) in aliases) {
            val ref = LineupKeys.keys(target).firstNotNullOfOrNull { keyIndex[it] } ?: continue
            LineupKeys.keys(alias).forEach { keyIndex.putIfAbsent(it, ref) }
        }
    }

    fun channel(id: String): LogicalChannel? = byId[id]

    fun byNumber(number: Int): FeedRef? = byNumber[number]

    /** Finds the lineup feed a playlist entry belongs to, by name first and then by tvg-id. */
    fun match(name: String?, tvgId: String?): FeedRef? {
        for (candidate in listOfNotNull(name, LineupKeys.tvgIdBase(tvgId))) {
            for (k in LineupKeys.keys(candidate)) keyIndex[k]?.let { return it }
        }
        return null
    }

    companion object {
        private val HD_SUFFIX = Regex("\\s+HD\\+?$", RegexOption.IGNORE_CASE)

        /** Channels whose language versions are separate operator channels but one channel to a viewer. */
        private val FAMILY = Regex(
            "^(Star Sports [12]|Sony Sports Ten [345]|TravelXP)(?: (Hindi|Tamil|Telugu|Kannada|English))?(?: HD\\+?)?$",
            RegexOption.IGNORE_CASE,
        )

        /** Operator rows that are the HD version of another row under a different name. */
        private val LOGICAL_MERGE = mapOf(
            "Discovery HD World" to "Discovery Channel",
            "CNBC TV18 Prime HD" to "CNBC TV18",
        )

        private fun preferredLanguage(rows: List<LineupRow>): String {
            val langs = rows.map { it.language }
            return langs.firstOrNull { it.equals("Hindi", true) }
                ?: langs.firstOrNull { it != "Others" && it != "Multilingual" }
                ?: langs.first()
        }

        private fun displayName(name: String): String = when (name.lowercase(Locale.ROOT)) {
            "travelxp" -> "TravelXP"
            else -> name
        }

        fun parseCsv(text: String): List<LineupRow> = text.lineSequence()
            .drop(1)
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val cols = splitCsv(line)
                if (cols.size < 6) return@mapNotNull null
                LineupRow(
                    number = cols[0].trim().toIntOrNull() ?: return@mapNotNull null,
                    name = cols[1].trim(),
                    hd = cols[2].trim().equals("HD", true),
                    genre = cols[3].trim(),
                    language = cols[4].trim(),
                    fta = cols[5].trim().equals("FTA", true),
                )
            }.toList()

        private fun splitCsv(line: String): List<String> {
            val out = ArrayList<String>()
            val sb = StringBuilder()
            var quoted = false
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                when {
                    ch == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                    ch == '"' -> quoted = !quoted
                    ch == ',' && !quoted -> { out += sb.toString(); sb.clear() }
                    else -> sb.append(ch)
                }
                i++
            }
            out += sb.toString()
            return out
        }

        /** Parses a flat JSON object of string → string (no nesting, no escapes beyond \" and \\). */
        fun parseAliases(json: String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            val re = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
            re.findAll(json).forEach { m ->
                out[unescape(m.groupValues[1])] = unescape(m.groupValues[2])
            }
            return out
        }

        private fun unescape(s: String) = s.replace("\\\"", "\"").replace("\\\\", "\\")
    }
}

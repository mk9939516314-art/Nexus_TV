package com.nexustv.player.data.parser

import java.io.BufferedReader
import java.io.StringReader
import java.util.Locale

/** One `#EXTINF` + URL pair from an M3U/M3U8 playlist. Attribute keys are lower-case. */
data class M3uEntry(
    val name: String,
    val url: String,
    val attributes: Map<String, String> = emptyMap(),
    val groupTitle: String? = null,
    val referrer: String? = null,
    val userAgent: String? = null,
) {
    val tvgId: String? get() = attributes["tvg-id"]?.trim()?.takeIf { it.isNotEmpty() }
    val tvgName: String? get() = attributes["tvg-name"]?.trim()?.takeIf { it.isNotEmpty() }
    val tvgLogo: String? get() = (attributes["tvg-logo"] ?: attributes["logo"])?.trim()?.takeIf { it.isNotEmpty() }
    val tvgCountry: String? get() = attributes["tvg-country"]?.trim()?.takeIf { it.isNotEmpty() }
    val tvgLanguage: String? get() = attributes["tvg-language"]?.trim()?.takeIf { it.isNotEmpty() }
}

class ParseStats {
    var entries: Int = 0
    var malformed: Int = 0
    var epgUrl: String? = null
    var hadHeader: Boolean = false
}

data class ParseResult(
    val entries: List<M3uEntry>,
    val malformed: Int,
    val epgUrl: String?,
    val hadHeader: Boolean,
)

/**
 * Streaming M3U parser. It never throws on bad input: anything it can't make sense of is
 * counted as malformed and skipped, so one broken entry never takes down a whole playlist.
 */
class M3uParser {

    fun parse(text: String): ParseResult {
        val out = ArrayList<M3uEntry>()
        val stats = parse(BufferedReader(StringReader(text))) { out += it }
        return ParseResult(out, stats.malformed, stats.epgUrl, stats.hadHeader)
    }

    fun parse(
        reader: BufferedReader,
        isCancelled: () -> Boolean = { false },
        onEntry: (M3uEntry) -> Unit,
    ): ParseStats {
        val stats = ParseStats()
        var pending: Pending? = null
        var first = true

        while (true) {
            val raw = reader.readLine() ?: break
            if (isCancelled()) break
            var line = raw.trim()
            if (first) {
                line = line.removePrefix("﻿").trim()
                first = false
            }
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    stats.hadHeader = true
                    val attrs = parseAttributes(line.substring(7))
                    stats.epgUrl = (attrs["x-tvg-url"] ?: attrs["url-tvg"])
                        ?.split(',')?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }
                }

                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    if (pending != null) stats.malformed++ // previous EXTINF had no URL
                    pending = parseExtInf(line)
                }

                line.startsWith("#EXTVLCOPT", ignoreCase = true) -> {
                    val p = pending ?: continue
                    val opt = line.substringAfter(':', "")
                    val key = opt.substringBefore('=').trim().lowercase(Locale.ROOT)
                    val value = opt.substringAfter('=', "").trim().trim('"')
                    if (value.isNotEmpty()) when (key) {
                        "http-referrer", "http-referer" -> p.referrer = value
                        "http-user-agent" -> p.userAgent = value
                    }
                }

                line.startsWith("#EXTGRP", ignoreCase = true) -> {
                    val p = pending ?: continue
                    if (p.group.isNullOrBlank()) p.group = line.substringAfter(':', "").trim().ifEmpty { null }
                }

                line.startsWith("#") -> Unit // other directives / comments

                else -> {
                    val p = pending
                    pending = null
                    if (p == null || !isSupportedUrl(line)) {
                        stats.malformed++
                        continue
                    }
                    val name = p.name.ifBlank { p.attributes["tvg-name"].orEmpty() }.trim()
                    if (name.isEmpty()) {
                        stats.malformed++
                        continue
                    }
                    stats.entries++
                    onEntry(
                        M3uEntry(
                            name = name,
                            url = line,
                            attributes = p.attributes,
                            groupTitle = p.group?.trim()?.takeIf { it.isNotEmpty() },
                            referrer = p.referrer,
                            userAgent = p.userAgent,
                        )
                    )
                }
            }
        }
        if (pending != null) stats.malformed++
        return stats
    }

    private class Pending(
        val name: String,
        val attributes: Map<String, String>,
        var group: String?,
        var referrer: String?,
        var userAgent: String?,
    )

    private fun parseExtInf(line: String): Pending {
        val body = line.substringAfter(':', "")
        val commaIndex = firstUnquotedComma(body)
        val meta = if (commaIndex >= 0) body.substring(0, commaIndex) else body
        val name = if (commaIndex >= 0) body.substring(commaIndex + 1).trim() else ""
        // Skip the duration token (e.g. "-1" or "0") before the attributes.
        val attrPart = meta.trim().let { m ->
            val space = m.indexOfFirst { it.isWhitespace() }
            if (space < 0) "" else m.substring(space)
        }
        val attrs = parseAttributes(attrPart)
        return Pending(
            name = name,
            attributes = attrs,
            group = attrs["group-title"],
            referrer = attrs["http-referrer"] ?: attrs["http-referer"],
            userAgent = attrs["http-user-agent"],
        )
    }

    private fun firstUnquotedComma(s: String): Int {
        var quote: Char? = null
        for (i in s.indices) {
            val c = s[i]
            when {
                quote != null && c == quote -> quote = null
                quote == null && (c == '"' || c == '\'') -> quote = c
                quote == null && c == ',' -> return i
            }
        }
        return -1
    }

    companion object {
        private val ATTRIBUTE = Regex("""([A-Za-z0-9_:\-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"']+))""")

        fun parseAttributes(text: String): Map<String, String> {
            if (text.isBlank()) return emptyMap()
            val map = LinkedHashMap<String, String>()
            for (m in ATTRIBUTE.findAll(text)) {
                val key = m.groupValues[1].lowercase(Locale.ROOT)
                val value = m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } }
                if (!map.containsKey(key)) map[key] = value.trim()
            }
            return map
        }

        fun isSupportedUrl(url: String): Boolean {
            val lower = url.lowercase(Locale.ROOT)
            return (lower.startsWith("http://") || lower.startsWith("https://")) && url.length > 10 && !url.contains(' ')
        }
    }
}

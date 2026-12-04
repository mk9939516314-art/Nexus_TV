package com.nexustv.player.data.epg

import android.util.Xml
import com.nexustv.player.data.db.ChannelEntity
import com.nexustv.player.data.db.ProgrammeEntity
import com.nexustv.player.data.db.StreamEntity
import com.nexustv.player.data.parser.MetadataExtractor
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

object XmltvTime {
    private val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss", Locale.US)

    /** Parses XMLTV times such as "20261203080000 +0530". Missing offset = UTC. */
    fun parse(raw: String?): Long? {
        val s = raw?.trim() ?: return null
        if (s.length < 14) return null
        val local = runCatching { LocalDateTime.parse(s.substring(0, 14), FORMAT) }.getOrNull() ?: return null
        val offsetText = s.substring(14).trim()
        val offset = if (offsetText.isEmpty()) ZoneOffset.UTC else runCatching { ZoneOffset.of(offsetText) }.getOrDefault(ZoneOffset.UTC)
        return local.toInstant(offset).toEpochMilli()
    }
}

/** Maps XMLTV channel ids / display names onto our channel keys. */
class EpgChannelMatcher(channels: List<ChannelEntity>, streams: List<StreamEntity>) {
    private val byId = HashMap<String, String>()
    private val byName = HashMap<String, String>()

    init {
        streams.forEach { s ->
            if (s.channelKey.isEmpty()) return@forEach
            s.tvgId?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }?.let { id ->
                byId.putIfAbsent(id, s.channelKey)
                byId.putIfAbsent(id.substringBefore('@'), s.channelKey)
            }
            MetadataExtractor.nameKey(s.rawName)?.let { byName.putIfAbsent(it, s.channelKey) }
        }
        channels.forEach { c -> MetadataExtractor.nameKey(c.name)?.let { byName.putIfAbsent(it, c.channelKey) } }
    }

    fun match(xmltvId: String, displayNames: List<String>): String? {
        val id = xmltvId.trim().lowercase(Locale.ROOT)
        if (id.isNotEmpty()) {
            byId[id]?.let { return it }
            byId[id.substringBefore('@')]?.let { return it }
            val withoutCountry = id.replace(Regex("\\.[a-z]{2}$"), "")
            MetadataExtractor.nameKey(withoutCountry.replace('.', ' '))?.let { k -> byName[k]?.let { return it } }
        }
        for (n in displayNames) {
            MetadataExtractor.nameKey(n)?.let { k -> byName[k]?.let { return it } }
        }
        return null
    }
}

class XmltvParser(
    private val matcher: EpgChannelMatcher,
    private val windowStart: Long,
    private val windowEnd: Long,
) {
    data class Output(val programmes: List<ProgrammeEntity>, val totalChannels: Int, val matchedChannels: Int)

    fun parse(input: InputStream, isCancelled: () -> Boolean): Output {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)
        val idMap = HashMap<String, String?>()
        val out = ArrayList<ProgrammeEntity>()
        var total = 0
        var event = parser.eventType
        var counter = 0
        while (event != XmlPullParser.END_DOCUMENT) {
            if (++counter % 2000 == 0 && isCancelled()) break
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "channel" -> {
                        total++
                        val id = parser.getAttributeValue(null, "id").orEmpty()
                        val names = readChannelNames(parser)
                        idMap[id] = matcher.match(id, names)
                    }
                    "programme" -> {
                        val chId = parser.getAttributeValue(null, "channel").orEmpty()
                        val key = if (idMap.containsKey(chId)) idMap[chId] else matcher.match(chId, emptyList()).also { idMap[chId] = it }
                        val start = XmltvTime.parse(parser.getAttributeValue(null, "start"))
                        val stop = XmltvTime.parse(parser.getAttributeValue(null, "stop"))
                        if (key == null || start == null || stop == null || stop <= windowStart || start >= windowEnd || stop <= start) {
                            skip(parser)
                        } else {
                            val p = readProgramme(parser)
                            if (p.first.isNotBlank()) {
                                out += ProgrammeEntity(channelKey = key, start = start, stop = stop, title = p.first, description = p.second, category = p.third)
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return Output(out, total, idMap.values.filterNotNull().distinct().size)
    }

    private fun readChannelNames(p: XmlPullParser): List<String> {
        val names = ArrayList<String>()
        val depth = p.depth
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.END_DOCUMENT) break
            if (e == XmlPullParser.END_TAG && p.depth == depth) break
            if (e == XmlPullParser.START_TAG && p.name == "display-name") names += readText(p)
        }
        return names
    }

    private fun readProgramme(p: XmlPullParser): Triple<String, String?, String?> {
        var title = ""
        var desc: String? = null
        var category: String? = null
        val depth = p.depth
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.END_DOCUMENT) break
            if (e == XmlPullParser.END_TAG && p.depth == depth) break
            if (e == XmlPullParser.START_TAG) {
                when (p.name) {
                    "title" -> { val t = readText(p); if (title.isEmpty()) title = t }
                    "desc" -> { val d = readText(p); if (desc == null && d.isNotBlank()) desc = d }
                    "category" -> { val c = readText(p); if (category == null && c.isNotBlank()) category = c }
                }
            }
        }
        return Triple(title, desc, category)
    }

    private fun readText(p: XmlPullParser): String {
        val sb = StringBuilder()
        val depth = p.depth
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.TEXT) sb.append(p.text)
            if (e == XmlPullParser.END_DOCUMENT) break
            if (e == XmlPullParser.END_TAG && p.depth == depth) break
        }
        return sb.toString().trim()
    }

    private fun skip(p: XmlPullParser) {
        val depth = p.depth
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.END_DOCUMENT) break
            if (e == XmlPullParser.END_TAG && p.depth == depth) break
        }
    }
}

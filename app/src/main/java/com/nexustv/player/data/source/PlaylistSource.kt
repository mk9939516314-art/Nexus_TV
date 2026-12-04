package com.nexustv.player.data.source

import com.nexustv.player.data.db.SourceEntity

/** INDIA = the playlist only contains Indian channels; MIXED = worldwide list, filtered on device. */
enum class SourceScope(val label: String) {
    INDIA("India-only playlist"),
    MIXED("Worldwide playlist (filtered for India)");

    companion object {
        fun from(value: String?): SourceScope = entries.firstOrNull { it.name == value } ?: MIXED
    }
}

object DefaultSources {

    const val IPTV_ORG_INDEX = "https://iptv-org.github.io/iptv/index.m3u"

    private data class Def(
        val id: String,
        val name: String,
        val url: String,
        val description: String,
        val scope: SourceScope,
        val enabled: Boolean,
    )

    private val defs = listOf(
        Def(
            id = "iptv-org-in",
            name = "IPTV-org · India",
            url = "https://iptv-org.github.io/iptv/countries/in.m3u",
            description = "Community-maintained directory of publicly available streams — India country playlist.",
            scope = SourceScope.INDIA,
            enabled = true,
        ),
        Def(
            id = "free-tv",
            name = "Free-TV",
            url = "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8",
            description = "Curated free-to-air channels, quality over quantity. Only its India section is used.",
            scope = SourceScope.MIXED,
            enabled = true,
        ),
        Def(
            id = "iptv-nexus",
            name = "IPTV Nexus",
            url = "https://dearbulut.github.io/iptv/playlists/online.m3u",
            description = "Health-scored index built on iptv-org; this list only has streams that passed its last check.",
            scope = SourceScope.MIXED,
            enabled = true,
        ),
        Def(
            id = "nexonic",
            name = "Nexonic IPTV",
            url = "https://nexonic-technologies.github.io/nexonic-iptv/playlists/verified.m3u",
            description = "Verified playlist with automatic stream verification.",
            scope = SourceScope.MIXED,
            enabled = true,
        ),
        Def(
            id = "iptv-org-all",
            name = "IPTV-org · Worldwide index",
            url = IPTV_ORG_INDEX,
            description = "The full iptv-org index. Large download — turn on if you switch off the India-only filter.",
            scope = SourceScope.MIXED,
            enabled = false,
        ),
    )

    fun entities(): List<SourceEntity> = defs.mapIndexed { i, d ->
        SourceEntity(
            id = d.id,
            name = d.name,
            url = d.url,
            description = d.description,
            scope = d.scope.name,
            enabled = d.enabled,
            isDefault = true,
            sortIndex = i,
        )
    }
}

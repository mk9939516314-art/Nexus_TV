package com.nexustv.player.data.parser

data class MergeInput(
    val id: String,
    val sourceId: String,
    val sourceOrder: Int,
    val url: String,
    val name: String,
    val tvgId: String?,
    val tvgName: String?,
    val logo: String?,
    val categories: Set<String>,
    val countries: Set<String>,
)

data class MergedChannel(
    val key: String,
    val name: String,
    val logo: String?,
    val tvgId: String?,
    val categories: List<String>,
    val countries: List<String>,
    val sourceIds: List<String>,
    val streamIds: List<String>,
    val distinctUrls: List<String>,
    val names: List<String>,
)

/**
 * Removes duplicate channels across sources. Entries are linked when they share a normalised
 * tvg-id (feed suffix ignored) or a normalised name, so "NDTVIndia.in@SD" in one playlist and
 * "NDTV India" in another become one channel with several backup streams.
 */
object ChannelMerger {

    fun merge(inputs: List<MergeInput>): List<MergedChannel> {
        if (inputs.isEmpty()) return emptyList()
        val parent = IntArray(inputs.size) { it }

        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var c = x
            while (parent[c] != r) { val n = parent[c]; parent[c] = r; c = n }
            return r
        }
        fun union(a: Int, b: Int) {
            val ra = find(a); val rb = find(b)
            if (ra != rb) { if (ra < rb) parent[rb] = ra else parent[ra] = rb }
        }

        val owner = HashMap<String, Int>()
        val idKeys = arrayOfNulls<String>(inputs.size)
        val nameKeys = arrayOfNulls<String>(inputs.size)
        inputs.forEachIndexed { i, input ->
            val keys = ArrayList<String>(4)
            MetadataExtractor.idKey(input.tvgId)?.let { idKeys[i] = it; keys += "id:$it"; keys += "n:${it.substringBeforeLast('.').replace(".", "")}" }
            MetadataExtractor.nameKey(input.name)?.let { nameKeys[i] = it; keys += "n:$it" }
            MetadataExtractor.nameKey(input.tvgName)?.let { keys += "n:$it" }
            keys += "u:${normalizeUrl(input.url)}"
            for (k in keys) {
                val existing = owner[k]
                if (existing == null) owner[k] = i else union(existing, i)
            }
        }

        val groups = LinkedHashMap<Int, MutableList<Int>>()
        for (i in inputs.indices) groups.getOrPut(find(i)) { ArrayList() } += i

        return groups.values.map { members ->
            val sorted = members.sortedWith(compareBy({ inputs[it].sourceOrder }, { it }))
            val ids = sorted.mapNotNull { idKeys[it] }
            val key = if (ids.isNotEmpty()) {
                "id:" + ids.groupingBy { it }.eachCount().entries
                    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).first().key
            } else {
                val names = sorted.mapNotNull { nameKeys[it] }
                if (names.isNotEmpty()) {
                    "n:" + names.groupingBy { it }.eachCount().entries
                        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).first().key
                } else "u:" + normalizeUrl(inputs[sorted.first()].url)
            }
            val cleanNames = sorted.map { MetadataExtractor.cleanName(inputs[it].name).name }
            val counts = cleanNames.groupingBy { it }.eachCount()
            val displayName = cleanNames.distinct().maxByOrNull { counts[it] ?: 0 } ?: cleanNames.first()
            val urls = LinkedHashSet<String>()
            sorted.forEach { urls += inputs[it].url.trim() }
            MergedChannel(
                key = key,
                name = displayName,
                logo = sorted.firstNotNullOfOrNull { inputs[it].logo?.takeIf { l -> l.startsWith("http") } },
                tvgId = sorted.firstNotNullOfOrNull { inputs[it].tvgId?.takeIf { t -> MetadataExtractor.idKey(t) != null } },
                categories = sorted.flatMap { inputs[it].categories }.distinct().sorted(),
                countries = sorted.flatMap { inputs[it].countries }.distinct().sorted(),
                sourceIds = sorted.map { inputs[it].sourceId }.distinct(),
                streamIds = sorted.map { inputs[it].id },
                distinctUrls = urls.toList(),
                names = sorted.map { inputs[it].name }.distinct(),
            )
        }
    }

    fun normalizeUrl(url: String): String = url.trim().trimEnd('/').lowercase()
}

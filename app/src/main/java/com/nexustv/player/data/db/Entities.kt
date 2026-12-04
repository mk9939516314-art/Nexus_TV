package com.nexustv.player.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "sources")
data class SourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val description: String,
    val scope: String,
    val enabled: Boolean,
    val isDefault: Boolean,
    val sortIndex: Int,
    val etag: String? = null,
    val lastModified: String? = null,
    val lastFetchAt: Long? = null,
    val lastSuccessAt: Long? = null,
    val lastStatus: String? = null,
    val lastMessage: String? = null,
    val totalEntries: Int = 0,
    val acceptedEntries: Int = 0,
    val malformedEntries: Int = 0,
    val epgUrl: String? = null,
)

/** One playlist entry as delivered by one source. Duplicates across sources are kept here and merged into [ChannelEntity]. */
@Entity(
    tableName = "streams",
    indices = [Index("channelKey"), Index("sourceId"), Index("url")],
)
data class StreamEntity(
    @PrimaryKey val id: String,
    val sourceId: String,
    val url: String,
    val channelKey: String,
    val rawName: String,
    val name: String,
    val tvgId: String?,
    val tvgName: String?,
    val logo: String?,
    val groupTitle: String?,
    val countries: String,
    val categories: String,
    val quality: String?,
    val referrer: String?,
    val userAgent: String?,
    val geoBlocked: Boolean,
    val notAlwaysOn: Boolean,
    val position: Int,
)

@Entity(tableName = "stream_health")
data class StreamHealthEntity(
    @PrimaryKey val url: String,
    val status: String,
    val checkedAt: Long,
    val latencyMs: Long?,
    val message: String?,
    val via: String,
)

@Entity(tableName = "channels", indices = [Index("name")])
data class ChannelEntity(
    @PrimaryKey val channelKey: String,
    val name: String,
    val logo: String?,
    val tvgId: String?,
    val categories: String,
    val countries: String,
    val sourceIds: String,
    val sourceCount: Int,
    val streamCount: Int,
    val status: String,
    val lastCheckedAt: Long?,
    val searchText: String,
)

@Entity(tableName = "user_state")
data class UserStateEntity(
    @PrimaryKey val channelKey: String,
    val favorite: Boolean = false,
    val favoriteOrder: Int = 0,
    val hidden: Boolean = false,
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey val channelKey: String,
    val lastWatchedAt: Long,
    val totalWatchMs: Long,
    val watchCount: Int,
)

@Entity(tableName = "programmes", indices = [Index(value = ["channelKey", "start"])])
data class ProgrammeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val channelKey: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val description: String?,
    val category: String?,
)

data class ChannelRow(
    @Embedded val channel: ChannelEntity,
    val favorite: Boolean,
    val hidden: Boolean,
    val favoriteOrder: Int,
)

/** Pipe-delimited list helpers ("|News|Movies|") so LIKE queries stay exact. */
object Csv {
    fun join(values: Collection<String>): String =
        if (values.isEmpty()) "" else values.joinToString(separator = "|", prefix = "|", postfix = "|")

    fun split(value: String?): List<String> =
        value?.split('|')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
}

package com.nexustv.player.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceDao {
    @Query("SELECT * FROM sources ORDER BY sortIndex, name")
    fun observeAll(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources ORDER BY sortIndex, name")
    suspend fun getAll(): List<SourceEntity>

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun get(id: String): SourceEntity?

    @Upsert
    suspend fun upsert(source: SourceEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(sources: List<SourceEntity>)

    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM sources")
    suspend fun deleteAll()

    @Query("UPDATE sources SET etag = NULL, lastModified = NULL")
    suspend fun clearValidators()

    @Query("SELECT COALESCE(MAX(sortIndex), 0) FROM sources")
    suspend fun maxSortIndex(): Int
}

@Dao
interface StreamDao {
    @Query(
        "SELECT s.* FROM streams s INNER JOIN sources src ON src.id = s.sourceId " +
            "WHERE src.enabled = 1 ORDER BY src.sortIndex, s.position"
    )
    suspend fun getActive(): List<StreamEntity>

    @Query(
        "SELECT s.* FROM streams s INNER JOIN sources src ON src.id = s.sourceId " +
            "WHERE src.enabled = 1 AND s.channelKey = :key ORDER BY src.sortIndex, s.position"
    )
    suspend fun getForChannel(key: String): List<StreamEntity>

    @Query(
        "SELECT s.* FROM streams s INNER JOIN sources src ON src.id = s.sourceId " +
            "WHERE src.enabled = 1 AND s.channelKey = :key ORDER BY src.sortIndex, s.position"
    )
    fun observeForChannel(key: String): Flow<List<StreamEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(streams: List<StreamEntity>)

    @Update
    suspend fun updateAll(streams: List<StreamEntity>)

    @Query("DELETE FROM streams WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: String)

    @Query("DELETE FROM streams")
    suspend fun deleteAll()

    @Query("SELECT DISTINCT channelKey FROM streams WHERE url IN (:urls)")
    suspend fun channelKeysForUrls(urls: List<String>): List<String>

    @Query("SELECT COUNT(*) FROM streams WHERE sourceId = :sourceId")
    suspend fun countForSource(sourceId: String): Int
}

@Dao
interface HealthDao {
    @Query("SELECT * FROM stream_health")
    suspend fun getAll(): List<StreamHealthEntity>

    @Query("SELECT * FROM stream_health WHERE url IN (:urls)")
    suspend fun getFor(urls: List<String>): List<StreamHealthEntity>

    @Query("SELECT * FROM stream_health WHERE url IN (SELECT url FROM streams WHERE channelKey = :key)")
    fun observeForChannel(key: String): Flow<List<StreamHealthEntity>>

    @Upsert
    suspend fun upsertAll(items: List<StreamHealthEntity>)

    @Query("DELETE FROM stream_health")
    suspend fun deleteAll()
}

@Dao
interface ChannelDao {
    @Query(
        "SELECT c.*, COALESCE(u.favorite, 0) AS favorite, COALESCE(u.hidden, 0) AS hidden, " +
            "COALESCE(u.favoriteOrder, 0) AS favoriteOrder FROM channels c " +
            "LEFT JOIN user_state u ON u.channelKey = c.channelKey ORDER BY c.name COLLATE NOCASE"
    )
    fun observeRows(): Flow<List<ChannelRow>>

    @Query(
        "SELECT c.*, COALESCE(u.favorite, 0) AS favorite, COALESCE(u.hidden, 0) AS hidden, " +
            "COALESCE(u.favoriteOrder, 0) AS favoriteOrder FROM channels c " +
            "LEFT JOIN user_state u ON u.channelKey = c.channelKey WHERE c.channelKey = :key"
    )
    fun observeRow(key: String): Flow<ChannelRow?>

    @Query("SELECT * FROM channels")
    suspend fun getAll(): List<ChannelEntity>

    @Query("SELECT channelKey FROM channels")
    suspend fun allKeys(): List<String>

    @Upsert
    suspend fun upsertAll(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels WHERE channelKey IN (:keys)")
    suspend fun deleteKeys(keys: List<String>)

    @Query("DELETE FROM channels")
    suspend fun deleteAll()

    @Query("UPDATE channels SET status = :status, lastCheckedAt = :checkedAt WHERE channelKey = :key")
    suspend fun updateStatus(key: String, status: String, checkedAt: Long?)

    @Query("SELECT COUNT(*) FROM channels")
    suspend fun count(): Int
}

@Dao
interface UserStateDao {
    @Query("SELECT * FROM user_state WHERE channelKey = :key")
    suspend fun get(key: String): UserStateEntity?

    @Upsert
    suspend fun upsert(state: UserStateEntity)

    @Upsert
    suspend fun upsertAll(states: List<UserStateEntity>)

    @Query("SELECT COALESCE(MAX(favoriteOrder), 0) FROM user_state WHERE favorite = 1")
    suspend fun maxFavoriteOrder(): Int

    @Query("SELECT * FROM user_state WHERE favorite = 1 ORDER BY favoriteOrder")
    suspend fun favorites(): List<UserStateEntity>

    @Query("UPDATE user_state SET hidden = 0")
    suspend fun unhideAll()

    @Query("DELETE FROM user_state")
    suspend fun deleteAll()
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY lastWatchedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE channelKey = :key")
    suspend fun get(key: String): HistoryEntity?

    @Upsert
    suspend fun upsert(entry: HistoryEntity)

    @Query("DELETE FROM history")
    suspend fun deleteAll()
}

@Dao
interface ProgrammeDao {
    @Insert
    suspend fun insertAll(items: List<ProgrammeEntity>)

    @Query("DELETE FROM programmes")
    suspend fun deleteAll()

    @Query("SELECT * FROM programmes WHERE stop > :fromTime AND start < :toTime ORDER BY channelKey, start")
    fun observeWindow(fromTime: Long, toTime: Long): Flow<List<ProgrammeEntity>>

    @Query("SELECT * FROM programmes WHERE channelKey = :key AND stop > :now ORDER BY start LIMIT 2")
    fun observeNowNext(key: String, now: Long): Flow<List<ProgrammeEntity>>

    @Query("SELECT COUNT(DISTINCT channelKey) FROM programmes")
    suspend fun channelCount(): Int
}

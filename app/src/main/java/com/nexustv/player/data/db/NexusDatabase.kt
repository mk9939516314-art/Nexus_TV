package com.nexustv.player.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SourceEntity::class,
        StreamEntity::class,
        StreamHealthEntity::class,
        ChannelEntity::class,
        UserStateEntity::class,
        HistoryEntity::class,
        ProgrammeEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class NexusDatabase : RoomDatabase() {
    abstract fun sourceDao(): SourceDao
    abstract fun streamDao(): StreamDao
    abstract fun healthDao(): HealthDao
    abstract fun channelDao(): ChannelDao
    abstract fun userStateDao(): UserStateDao
    abstract fun historyDao(): HistoryDao
    abstract fun programmeDao(): ProgrammeDao
}

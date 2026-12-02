package com.nexustv.player.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ChannelDao {
    @Query("SELECT * FROM channels WHERE isHidden = 0 ORDER BY name COLLATE NOCASE")
    abstract fun observeVisible(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE isHidden = 1 ORDER BY name COLLATE NOCASE")
    abstract fun observeHidden(): Flow<List<ChannelEntity>>

    @Query("SELECT COUNT(*) FROM channels")
    abstract suspend fun count(): Int

    @Query("SELECT * FROM channels")
    abstract suspend fun getAll(): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE id = :id")
    abstract suspend fun getById(id: String): ChannelEntity?

    @Query("SELECT DISTINCT tvgId FROM channels WHERE tvgId IS NOT NULL")
    abstract suspend fun allTvgIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(list: List<ChannelEntity>)

    @Query("DELETE FROM channels")
    abstract suspend fun deleteAll()

    @Transaction
    open suspend fun replaceAll(list: List<ChannelEntity>) {
        deleteAll()
        insertAll(list)
    }

    @Query("UPDATE channels SET isFavourite = :fav, favOrder = :order WHERE id = :id")
    abstract suspend fun setFavourite(id: String, fav: Boolean, order: Int)

    @Query("SELECT COALESCE(MAX(favOrder), 0) FROM channels WHERE isFavourite = 1")
    abstract suspend fun maxFavOrder(): Int

    @Query("UPDATE channels SET favOrder = :order WHERE id = :id")
    abstract suspend fun setFavOrder(id: String, order: Int)

    @Query("UPDATE channels SET isHidden = :hidden WHERE id = :id")
    abstract suspend fun setHidden(id: String, hidden: Boolean)

    @Query("UPDATE channels SET isBroken = :broken, brokenAt = :at WHERE id = :id")
    abstract suspend fun setBroken(id: String, broken: Boolean, at: Long)

    @Query("UPDATE channels SET lastWatchedAt = :at, watchCount = watchCount + 1, isBroken = 0, brokenAt = 0 WHERE id = :id")
    abstract suspend fun markWatched(id: String, at: Long)

    @Query("UPDATE channels SET lastWatchedAt = 0, watchCount = 0")
    abstract suspend fun clearHistory()

    @Query("UPDATE channels SET isBroken = 0, brokenAt = 0")
    abstract suspend fun clearBroken()
}

@Dao
abstract class EpgDao {
    @Query("SELECT * FROM programmes WHERE channelTvgId = :tvgId AND stop > :from AND start < :to ORDER BY start")
    abstract suspend fun forChannel(tvgId: String, from: Long, to: Long): List<ProgrammeEntity>

    @Query("SELECT DISTINCT channelTvgId FROM programmes WHERE stop > :from AND start < :to")
    abstract suspend fun idsWithData(from: Long, to: Long): List<String>

    @Query("SELECT COUNT(*) FROM programmes")
    abstract fun observeCount(): Flow<Int>

    @Insert
    abstract suspend fun insertAll(list: List<ProgrammeEntity>)

    @Query("DELETE FROM programmes")
    abstract suspend fun deleteAll()

    @Transaction
    open suspend fun replaceAll(list: List<ProgrammeEntity>) {
        deleteAll()
        insertAll(list)
    }
}

@Database(entities = [ChannelEntity::class, ProgrammeEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun channelDao(): ChannelDao
    abstract fun epgDao(): EpgDao
}

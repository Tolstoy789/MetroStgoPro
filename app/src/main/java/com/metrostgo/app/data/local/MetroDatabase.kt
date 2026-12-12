package com.metrostgo.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "favorite_stations", primaryKeys = ["station_id"])
data class FavoriteStationEntity(
    @ColumnInfo(name = "station_id") val stationId: String,
    @ColumnInfo(name = "added_at") val addedAtMillis: Long,
)

@Entity(tableName = "recent_routes", primaryKeys = ["origin_id", "destination_id"])
data class RecentRouteEntity(
    @ColumnInfo(name = "origin_id") val originId: String,
    @ColumnInfo(name = "destination_id") val destinationId: String,
    @ColumnInfo(name = "searched_at") val searchedAtMillis: Long,
)

@Entity(tableName = "best_car_tips", primaryKeys = ["station_id", "line_code", "direction_terminal_id"])
data class BestCarTipEntity(
    @ColumnInfo(name = "station_id") val stationId: String,
    @ColumnInfo(name = "line_code") val lineCode: String,
    @ColumnInfo(name = "direction_terminal_id") val directionTerminalId: String,
    @ColumnInfo(name = "position") val position: String,
)

@Dao
interface FavoritesDao {
    @Query("SELECT station_id FROM favorite_stations ORDER BY added_at DESC")
    fun observeFavoriteIds(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: FavoriteStationEntity)

    @Query("DELETE FROM favorite_stations WHERE station_id = :stationId")
    suspend fun delete(stationId: String)
}

@Dao
interface RecentRoutesDao {
    @Query("SELECT * FROM recent_routes ORDER BY searched_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<RecentRouteEntity>>

    @Upsert
    suspend fun upsert(entity: RecentRouteEntity)

    @Query("DELETE FROM recent_routes WHERE searched_at NOT IN (SELECT searched_at FROM recent_routes ORDER BY searched_at DESC LIMIT :keep)")
    suspend fun trim(keep: Int)

    @Query("DELETE FROM recent_routes")
    suspend fun clear()
}

@Dao
interface BestCarTipsDao {
    @Query(
        "SELECT * FROM best_car_tips WHERE station_id = :stationId AND line_code = :lineCode " +
            "AND direction_terminal_id = :directionTerminalId LIMIT 1",
    )
    suspend fun find(stationId: String, lineCode: String, directionTerminalId: String): BestCarTipEntity?

    @Upsert
    suspend fun upsert(entity: BestCarTipEntity)

    @Query(
        "DELETE FROM best_car_tips WHERE station_id = :stationId AND line_code = :lineCode " +
            "AND direction_terminal_id = :directionTerminalId",
    )
    suspend fun delete(stationId: String, lineCode: String, directionTerminalId: String)
}

/** Base de datos local: favoritos, búsquedas recientes y mejores vagones del usuario. */
@Database(
    entities = [FavoriteStationEntity::class, RecentRouteEntity::class, BestCarTipEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class MetroDatabase : RoomDatabase() {
    abstract fun favoritesDao(): FavoritesDao
    abstract fun recentRoutesDao(): RecentRoutesDao
    abstract fun bestCarTipsDao(): BestCarTipsDao

    companion object {
        const val NAME = "metrostgo.db"
    }
}

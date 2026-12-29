package com.phonefuturist.labs.bench

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** Local run history. Scores are columns for sorting and charts; the full result is kept as JSON. */
@Entity(tableName = "bench_runs")
data class BenchRun(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val version: String,
    val overall: Int,
    val singleCore: Int,
    val multiCore: Int,
    val gpu: Int?,
    val memory: Int,
    val storage: Int?,
    val json: String,
) {
    val result: BenchResult get() = BenchResult.fromJson(json)

    companion object {
        fun of(r: BenchResult) = BenchRun(
            timestamp = r.timestamp, version = r.version, overall = r.overall, singleCore = r.singleCore,
            multiCore = r.multiCore, gpu = r.gpu, memory = r.memory, storage = r.storage, json = r.toJson(),
        )
    }
}

@Dao
interface BenchDao {
    @Insert suspend fun insert(run: BenchRun): Long
    @Query("UPDATE bench_runs SET json = :json WHERE timestamp = :timestamp") suspend fun update(timestamp: Long, json: String)
    @Query("DELETE FROM bench_runs WHERE timestamp = :timestamp") suspend fun delete(timestamp: Long)
    @Query("SELECT * FROM bench_runs ORDER BY timestamp DESC") fun all(): Flow<List<BenchRun>>
}

@Database(entities = [BenchRun::class], version = 1, exportSchema = false)
abstract class BenchDb : RoomDatabase() {
    abstract fun runs(): BenchDao

    companion object {
        @Volatile private var instance: BenchDb? = null
        fun get(context: Context): BenchDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, BenchDb::class.java, "pf-labs.db").build().also { instance = it }
        }
    }
}

package dev.trophy.app.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

@Dao
interface SyncCounterDao {
    @Query("SELECT value FROM sync_counter WHERE id = 1")
    suspend fun current(): Long
}

@Database(
    entities = [
        ProfileEntity::class,
        ExerciseEntity::class,
        TemplateEntity::class,
        TemplateExerciseEntity::class,
        SessionEntity::class,
        SetEntity::class,
        SyncCounterEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class TrophyDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun exerciseDao(): ExerciseDao
    abstract fun templateDao(): TemplateDao
    abstract fun sessionDao(): SessionDao
    abstract fun setDao(): SetDao
    abstract fun syncCounterDao(): SyncCounterDao

    companion object {
        fun create(context: Context): TrophyDatabase =
            Room.databaseBuilder(context, TrophyDatabase::class.java, "trophy.db").withSyncTracking().build()

        /** Every builder must install the change-tracking triggers, tests included. */
        fun Builder<TrophyDatabase>.withSyncTracking(): Builder<TrophyDatabase> = addCallback(SyncTracking.callback)
    }
}

package dev.trophy.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProfileEntity::class,
        ExerciseEntity::class,
        TemplateEntity::class,
        TemplateExerciseEntity::class,
        SessionEntity::class,
        SetEntity::class,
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

    companion object {
        fun create(context: Context): TrophyDatabase =
            Room.databaseBuilder(context, TrophyDatabase::class.java, "trophy.db").build()
    }
}

package dev.trophy.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.trophy.app.data.Clock
import dev.trophy.app.data.IdGenerator
import dev.trophy.app.data.db.ExerciseEntity
import dev.trophy.app.data.db.TrophyDatabase
import dev.trophy.app.data.db.TrophyDatabase.Companion.withSyncTracking

/** A clock the test moves forward by hand; each read advances it by 1 ms so writes are ordered. */
class FakeClock(var time: Long = 1_000_000L) : Clock {
    override fun now(): Long = time++
}

class SequentialIds : IdGenerator {
    private var next = 0
    override fun newId(): String = "id-${next++}"
}

fun inMemoryDatabase(): TrophyDatabase =
    Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TrophyDatabase::class.java)
        .allowMainThreadQueries()
        .withSyncTracking()
        .build()

suspend fun TrophyDatabase.addExercise(id: String, name: String = id) {
    exerciseDao().upsert(
        ExerciseEntity(id = id, name = name, muscleGroup = "Chest", equipment = "Barbell", isCustom = false, updatedAt = 0),
    )
}

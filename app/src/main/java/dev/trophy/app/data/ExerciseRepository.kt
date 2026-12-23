package dev.trophy.app.data

import dev.trophy.app.data.db.ExerciseDao
import dev.trophy.app.data.db.ExerciseEntity
import kotlinx.coroutines.flow.Flow

class ExerciseRepository(
    private val dao: ExerciseDao,
    private val clock: Clock,
    private val ids: IdGenerator,
) {
    /** Inserts library exercises that are not on the device yet. Safe to call on every start. */
    suspend fun seedLibrary(libraryJson: String) {
        dao.insertIfMissing(ExerciseLibrary.parse(libraryJson, clock.now()))
    }

    fun observeAll(includeHidden: Boolean = false): Flow<List<ExerciseEntity>> = dao.observeAll(includeHidden)

    fun observe(id: String): Flow<ExerciseEntity?> = dao.observe(id)

    suspend fun createCustom(name: String, muscleGroup: String, equipment: String): String {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Exercise name must not be blank" }
        val id = ids.newId()
        dao.upsert(
            ExerciseEntity(
                id = id,
                name = clean,
                muscleGroup = muscleGroup,
                equipment = equipment,
                isCustom = true,
                updatedAt = clock.now(),
            ),
        )
        return id
    }

    /** Hidden exercises disappear from pickers but keep their history. */
    suspend fun setHidden(id: String, hidden: Boolean) {
        val exercise = dao.get(id) ?: return
        dao.upsert(exercise.copy(archived = hidden, updatedAt = clock.now()))
    }
}

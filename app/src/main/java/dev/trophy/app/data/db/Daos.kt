package dev.trophy.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/*
 * "Changed" queries select rows with since < updatedAt <= until; see SyncRepository.
 * A "performed" set is one with reps > 0 in a finished, non-deleted session.
 */

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profile WHERE id = 1")
    fun observe(): Flow<ProfileEntity?>

    @Query("SELECT * FROM profile WHERE id = 1")
    suspend fun get(): ProfileEntity?

    @Upsert
    suspend fun upsert(profile: ProfileEntity)
}

@Dao
interface ExerciseDao {
    @Query(
        """SELECT * FROM exercises WHERE deleted = 0 AND (archived = 0 OR :includeHidden)
           ORDER BY name COLLATE NOCASE""",
    )
    fun observeAll(includeHidden: Boolean): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises WHERE id = :id")
    fun observe(id: String): Flow<ExerciseEntity?>

    @Query("SELECT * FROM exercises WHERE id = :id")
    suspend fun get(id: String): ExerciseEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(exercises: List<ExerciseEntity>)

    @Upsert
    suspend fun upsert(exercise: ExerciseEntity)

    @Query("SELECT * FROM exercises WHERE updatedAt > :since AND updatedAt <= :until")
    suspend fun changed(since: Long, until: Long): List<ExerciseEntity>
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM templates WHERE deleted = 0 ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM templates WHERE id = :id")
    fun observe(id: String): Flow<TemplateEntity?>

    @Query("SELECT * FROM templates WHERE id = :id")
    suspend fun get(id: String): TemplateEntity?

    @Upsert
    suspend fun upsert(template: TemplateEntity)

    @Query(
        """SELECT te.id, te.exerciseId, e.name AS exerciseName, te.position, te.targetSets, te.targetReps
           FROM template_exercises te JOIN exercises e ON e.id = te.exerciseId
           WHERE te.templateId = :templateId AND te.deleted = 0
           ORDER BY te.position""",
    )
    fun observeItems(templateId: String): Flow<List<TemplateItem>>

    @Query("SELECT * FROM template_exercises WHERE templateId = :templateId AND deleted = 0 ORDER BY position")
    suspend fun getItems(templateId: String): List<TemplateExerciseEntity>

    @Query("SELECT * FROM template_exercises WHERE id = :id")
    suspend fun getItem(id: String): TemplateExerciseEntity?

    @Upsert
    suspend fun upsertItems(items: List<TemplateExerciseEntity>)

    @Query("SELECT * FROM templates WHERE updatedAt > :since AND updatedAt <= :until")
    suspend fun changed(since: Long, until: Long): List<TemplateEntity>

    @Query("SELECT * FROM template_exercises WHERE updatedAt > :since AND updatedAt <= :until")
    suspend fun changedItems(since: Long, until: Long): List<TemplateExerciseEntity>
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions WHERE finishedAt IS NULL AND deleted = 0 ORDER BY startedAt DESC LIMIT 1")
    fun observeActive(): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE id = :id")
    fun observe(id: String): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun get(id: String): SessionEntity?

    @Upsert
    suspend fun upsert(session: SessionEntity)

    @Query(
        """SELECT s.id, s.name, s.startedAt, s.finishedAt,
                  COUNT(st.id) AS setCount,
                  COUNT(DISTINCT st.exerciseId) AS exerciseCount,
                  COALESCE(SUM(st.weightKg * st.reps), 0) AS volumeKg
           FROM sessions s
           LEFT JOIN sets st ON st.sessionId = s.id AND st.deleted = 0 AND st.reps > 0
           WHERE s.deleted = 0 AND s.finishedAt IS NOT NULL
           GROUP BY s.id
           ORDER BY s.startedAt DESC
           LIMIT :limit""",
    )
    fun observeHistory(limit: Int): Flow<List<SessionSummary>>

    @Query("SELECT * FROM sessions WHERE updatedAt > :since AND updatedAt <= :until")
    suspend fun changed(since: Long, until: Long): List<SessionEntity>
}

@Dao
interface SetDao {
    @Query(
        """SELECT st.id, st.exerciseId, e.name AS exerciseName, st.exerciseOrder, st.setIndex, st.weightKg, st.reps
           FROM sets st JOIN exercises e ON e.id = st.exerciseId
           WHERE st.sessionId = :sessionId AND st.deleted = 0
           ORDER BY st.exerciseOrder, st.setIndex""",
    )
    fun observeSessionSets(sessionId: String): Flow<List<SessionSetRow>>

    @Query("SELECT * FROM sets WHERE sessionId = :sessionId AND deleted = 0 ORDER BY exerciseOrder, setIndex")
    suspend fun getForSession(sessionId: String): List<SetEntity>

    @Query("SELECT * FROM sets WHERE id = :id")
    suspend fun get(id: String): SetEntity?

    @Upsert
    suspend fun upsert(set: SetEntity)

    @Upsert
    suspend fun upsertAll(sets: List<SetEntity>)

    /** Performed sets of [exerciseId] from the most recent finished session other than [excludeSessionId]. */
    @Query(
        """SELECT st.* FROM sets st
           WHERE st.exerciseId = :exerciseId AND st.deleted = 0 AND st.reps > 0
             AND st.sessionId = (
               SELECT s.id FROM sessions s JOIN sets x ON x.sessionId = s.id
               WHERE x.exerciseId = :exerciseId AND x.deleted = 0 AND x.reps > 0
                 AND s.deleted = 0 AND s.finishedAt IS NOT NULL AND s.id != :excludeSessionId
               ORDER BY s.startedAt DESC LIMIT 1)
           ORDER BY st.setIndex""",
    )
    suspend fun lastSessionSets(exerciseId: String, excludeSessionId: String): List<SetEntity>

    /** Every performed set of [exerciseId] in finished sessions other than [excludeSessionId]. */
    @Query(
        """SELECT st.weightKg, st.reps FROM sets st JOIN sessions s ON s.id = st.sessionId
           WHERE st.exerciseId = :exerciseId AND st.deleted = 0 AND st.reps > 0
             AND s.deleted = 0 AND s.finishedAt IS NOT NULL AND s.id != :excludeSessionId""",
    )
    suspend fun performedSets(exerciseId: String, excludeSessionId: String): List<WeightReps>

    @Query(
        """SELECT st.sessionId, s.startedAt, st.weightKg, st.reps FROM sets st JOIN sessions s ON s.id = st.sessionId
           WHERE st.exerciseId = :exerciseId AND st.deleted = 0 AND st.reps > 0
             AND s.deleted = 0 AND s.finishedAt IS NOT NULL
           ORDER BY s.startedAt""",
    )
    fun observeHistory(exerciseId: String): Flow<List<HistorySet>>

    @Query("SELECT * FROM sets WHERE updatedAt > :since AND updatedAt <= :until")
    suspend fun changed(since: Long, until: Long): List<SetEntity>
}

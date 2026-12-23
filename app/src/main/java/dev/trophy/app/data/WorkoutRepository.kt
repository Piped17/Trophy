package dev.trophy.app.data

import androidx.room.withTransaction
import dev.trophy.app.data.db.HistorySet
import dev.trophy.app.data.db.SessionEntity
import dev.trophy.app.data.db.SessionSetRow
import dev.trophy.app.data.db.SessionSummary
import dev.trophy.app.data.db.SetEntity
import dev.trophy.app.data.db.TrophyDatabase
import dev.trophy.shared.LiftSet
import dev.trophy.shared.PersonalRecords
import dev.trophy.shared.Records
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** What the user did last time and their best ever, for one exercise. */
data class ExerciseContext(val lastSets: List<SetEntity>, val records: PersonalRecords)

data class ProgressPoint(val startedAt: Long, val topWeightKg: Double, val bestE1rmKg: Double, val volumeKg: Double)

/** Sessions and sets: starting, logging and finishing workouts, plus history queries. */
class WorkoutRepository(
    private val db: TrophyDatabase,
    private val clock: Clock,
    private val ids: IdGenerator,
) {
    private val sessions = db.sessionDao()
    private val sets = db.setDao()
    private val templates = db.templateDao()

    fun observeActive(): Flow<SessionEntity?> = sessions.observeActive()

    fun observeSession(id: String): Flow<SessionEntity?> = sessions.observe(id)

    fun observeSessionSets(sessionId: String): Flow<List<SessionSetRow>> = sets.observeSessionSets(sessionId)

    fun observeHistory(limit: Int = 200): Flow<List<SessionSummary>> = sessions.observeHistory(limit)

    /**
     * Starts a workout. From a template, each exercise gets its target number of empty sets,
     * ready to fill in. Returns the new session id.
     */
    suspend fun startWorkout(templateId: String?): String = db.withTransaction {
        val now = clock.now()
        val template = templateId?.let { templates.get(it) }?.takeUnless { it.deleted }
        val sessionId = ids.newId()
        sessions.upsert(
            SessionEntity(
                id = sessionId,
                templateId = template?.id,
                name = template?.name ?: "Workout",
                startedAt = now,
                updatedAt = now,
            ),
        )
        if (template != null) {
            val placeholders = templates.getItems(template.id).flatMapIndexed { order, item ->
                (0 until item.targetSets).map { index ->
                    SetEntity(
                        id = ids.newId(),
                        sessionId = sessionId,
                        exerciseId = item.exerciseId,
                        exerciseOrder = order,
                        setIndex = index,
                        updatedAt = now,
                    )
                }
            }
            sets.upsertAll(placeholders)
        }
        sessionId
    }

    /** Adds an exercise to the end of the workout; if it is already there, adds a set to it instead. */
    suspend fun addExercise(sessionId: String, exerciseId: String) = db.withTransaction {
        val existing = sets.getForSession(sessionId)
        if (existing.any { it.exerciseId == exerciseId }) {
            addSet(sessionId, exerciseId)
            return@withTransaction
        }
        val nextOrder = (existing.maxOfOrNull { it.exerciseOrder } ?: -1) + 1
        sets.upsert(
            SetEntity(
                id = ids.newId(),
                sessionId = sessionId,
                exerciseId = exerciseId,
                exerciseOrder = nextOrder,
                setIndex = 0,
                updatedAt = clock.now(),
            ),
        )
    }

    /** Adds a set after the exercise's last one, carrying over its weight as a starting point. */
    suspend fun addSet(sessionId: String, exerciseId: String) = db.withTransaction {
        val existing = sets.getForSession(sessionId).filter { it.exerciseId == exerciseId }
        val last = existing.maxByOrNull { it.setIndex } ?: return@withTransaction
        sets.upsert(
            SetEntity(
                id = ids.newId(),
                sessionId = sessionId,
                exerciseId = exerciseId,
                exerciseOrder = last.exerciseOrder,
                setIndex = last.setIndex + 1,
                weightKg = last.weightKg,
                updatedAt = clock.now(),
            ),
        )
    }

    suspend fun updateSet(setId: String, weightKg: Double, reps: Int) {
        val set = sets.get(setId) ?: return
        val cleanWeight = weightKg.coerceIn(0.0, MAX_WEIGHT_KG)
        val cleanReps = reps.coerceIn(0, MAX_REPS)
        if (set.weightKg == cleanWeight && set.reps == cleanReps) return
        sets.upsert(set.copy(weightKg = cleanWeight, reps = cleanReps, updatedAt = clock.now()))
    }

    suspend fun removeSet(setId: String) {
        val set = sets.get(setId) ?: return
        sets.upsert(set.copy(deleted = true, updatedAt = clock.now()))
    }

    suspend fun removeExercise(sessionId: String, exerciseId: String) = db.withTransaction {
        val now = clock.now()
        sets.upsertAll(
            sets.getForSession(sessionId)
                .filter { it.exerciseId == exerciseId }
                .map { it.copy(deleted = true, updatedAt = now) },
        )
    }

    /**
     * Finishes a workout: unfilled sets are dropped. A workout with nothing logged is discarded.
     * Returns true if the workout was saved.
     */
    suspend fun finishWorkout(sessionId: String): Boolean = db.withTransaction {
        val session = sessions.get(sessionId) ?: return@withTransaction false
        val now = clock.now()
        val all = sets.getForSession(sessionId)
        sets.upsertAll(all.filter { it.reps == 0 }.map { it.copy(deleted = true, updatedAt = now) })
        val saved = all.any { it.reps > 0 }
        sessions.upsert(
            if (saved) session.copy(finishedAt = now, updatedAt = now)
            else session.copy(deleted = true, updatedAt = now),
        )
        saved
    }

    suspend fun discardWorkout(sessionId: String) = db.withTransaction {
        val session = sessions.get(sessionId) ?: return@withTransaction
        val now = clock.now()
        sets.upsertAll(sets.getForSession(sessionId).map { it.copy(deleted = true, updatedAt = now) })
        sessions.upsert(session.copy(deleted = true, updatedAt = now))
    }

    /** Last session and records for [exerciseId], ignoring [currentSessionId]. */
    suspend fun exerciseContext(exerciseId: String, currentSessionId: String): ExerciseContext =
        ExerciseContext(
            lastSets = sets.lastSessionSets(exerciseId, currentSessionId),
            records = Records.compute(
                sets.performedSets(exerciseId, currentSessionId).map { LiftSet(it.weightKg, it.reps) },
            ),
        )

    fun observeProgress(exerciseId: String): Flow<List<ProgressPoint>> =
        sets.observeHistory(exerciseId).map(::progressBySession)

    fun observeRecords(exerciseId: String): Flow<PersonalRecords> =
        sets.observeHistory(exerciseId).map { history -> Records.compute(history.map { LiftSet(it.weightKg, it.reps) }) }

    companion object {
        const val MAX_WEIGHT_KG = 1000.0
        const val MAX_REPS = 999

        /** One point per session, in session order. */
        fun progressBySession(history: List<HistorySet>): List<ProgressPoint> =
            history.groupBy { it.sessionId }.values.map { sessionSets ->
                val lifts = sessionSets.map { LiftSet(it.weightKg, it.reps) }
                val records = Records.compute(lifts)
                ProgressPoint(
                    startedAt = sessionSets.first().startedAt,
                    topWeightKg = records.heaviestKg,
                    bestE1rmKg = records.bestE1rmKg,
                    volumeKg = lifts.sumOf { Records.setVolume(it) },
                )
            }.sortedBy { it.startedAt }
    }
}

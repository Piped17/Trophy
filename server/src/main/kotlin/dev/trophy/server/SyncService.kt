package dev.trophy.server

import dev.trophy.server.db.Exercises
import dev.trophy.server.db.Sessions
import dev.trophy.server.db.TemplateExercises
import dev.trophy.server.db.Templates
import dev.trophy.server.db.TrophyDatabase
import dev.trophy.server.db.Users
import dev.trophy.server.db.WorkoutSets
import dev.trophy.shared.SyncBatch
import io.ktor.http.HttpStatusCode
import org.jetbrains.exposed.sql.batchUpsert
import org.jetbrains.exposed.sql.update

/**
 * Applies a batch pushed by the phone. Rows are upserted by (user, id), so the caller can only
 * ever write its own rows, and replaying a batch leaves the same state.
 */
class SyncService(private val db: TrophyDatabase) {

    suspend fun apply(userId: Long, batch: SyncBatch): Int {
        validate(batch)
        db.query {
            batch.nickname?.trim()?.take(60)?.takeIf { it.isNotEmpty() }?.let { nickname ->
                Users.update({ Users.id eq userId }) { it[Users.nickname] = nickname }
            }
            Exercises.batchUpsert(batch.exercises, shouldReturnGeneratedValues = false) { e ->
                this[Exercises.userId] = userId
                this[Exercises.id] = e.id
                this[Exercises.name] = e.name
                this[Exercises.muscleGroup] = e.muscleGroup
                this[Exercises.equipment] = e.equipment
                this[Exercises.isCustom] = e.isCustom
                this[Exercises.archived] = e.archived
                this[Exercises.updatedAt] = e.updatedAt
                this[Exercises.deleted] = e.deleted
            }
            Templates.batchUpsert(batch.templates, shouldReturnGeneratedValues = false) { t ->
                this[Templates.userId] = userId
                this[Templates.id] = t.id
                this[Templates.name] = t.name
                this[Templates.scheduledDays] = t.scheduledDays
                this[Templates.updatedAt] = t.updatedAt
                this[Templates.deleted] = t.deleted
            }
            TemplateExercises.batchUpsert(batch.templateExercises, shouldReturnGeneratedValues = false) { t ->
                this[TemplateExercises.userId] = userId
                this[TemplateExercises.id] = t.id
                this[TemplateExercises.templateId] = t.templateId
                this[TemplateExercises.exerciseId] = t.exerciseId
                this[TemplateExercises.position] = t.position
                this[TemplateExercises.targetSets] = t.targetSets
                this[TemplateExercises.targetReps] = t.targetReps
                this[TemplateExercises.updatedAt] = t.updatedAt
                this[TemplateExercises.deleted] = t.deleted
            }
            Sessions.batchUpsert(batch.sessions, shouldReturnGeneratedValues = false) { s ->
                this[Sessions.userId] = userId
                this[Sessions.id] = s.id
                this[Sessions.templateId] = s.templateId
                this[Sessions.name] = s.name
                this[Sessions.startedAt] = s.startedAt
                this[Sessions.finishedAt] = s.finishedAt
                this[Sessions.notes] = s.notes
                this[Sessions.updatedAt] = s.updatedAt
                this[Sessions.deleted] = s.deleted
            }
            WorkoutSets.batchUpsert(batch.sets, shouldReturnGeneratedValues = false) { s ->
                this[WorkoutSets.userId] = userId
                this[WorkoutSets.id] = s.id
                this[WorkoutSets.sessionId] = s.sessionId
                this[WorkoutSets.exerciseId] = s.exerciseId
                this[WorkoutSets.exerciseOrder] = s.exerciseOrder
                this[WorkoutSets.setIndex] = s.setIndex
                this[WorkoutSets.weightKg] = s.weightKg
                this[WorkoutSets.reps] = s.reps
                this[WorkoutSets.updatedAt] = s.updatedAt
                this[WorkoutSets.deleted] = s.deleted
            }
        }
        return batch.rowCount
    }

    private fun validate(batch: SyncBatch) {
        fun check(ok: Boolean, what: String) {
            if (!ok) throw ApiError(HttpStatusCode.BadRequest, "Invalid sync data: $what")
        }
        check(batch.rowCount <= MAX_ROWS, "too many rows in one batch (max $MAX_ROWS)")
        val ids = batch.exercises.map { it.id } + batch.templates.map { it.id } +
            batch.templateExercises.flatMap { listOf(it.id, it.templateId, it.exerciseId) } +
            batch.sessions.flatMap { listOfNotNull(it.id, it.templateId) } +
            batch.sets.flatMap { listOf(it.id, it.sessionId, it.exerciseId) }
        check(ids.all { it.isNotEmpty() && it.length <= 64 }, "ids must be 1-64 characters")
        check(batch.exercises.all { it.name.length <= 120 && it.muscleGroup.length <= 40 && it.equipment.length <= 40 }, "exercise text too long")
        check(batch.templates.all { it.name.length <= 120 }, "workout name too long")
        check(batch.sessions.all { it.name.length <= 120 && it.notes.length <= 2000 }, "session text too long")
        check(batch.sets.all { it.weightKg in 0.0..1000.0 && it.reps in 0..999 }, "weight or reps out of range")
    }

    private companion object {
        const val MAX_ROWS = 50_000
    }
}

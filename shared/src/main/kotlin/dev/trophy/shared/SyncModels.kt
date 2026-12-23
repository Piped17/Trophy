package dev.trophy.shared

import kotlinx.serialization.Serializable

/**
 * Wire format for pushing changes from the phone to the server.
 * Every row carries its own id, last-change time (epoch millis) and soft-delete flag,
 * so the server can upsert by id and replaying a batch is harmless.
 */
@Serializable
data class SyncBatch(
    val nickname: String? = null,
    val exercises: List<ExerciseDto> = emptyList(),
    val templates: List<TemplateDto> = emptyList(),
    val templateExercises: List<TemplateExerciseDto> = emptyList(),
    val sessions: List<SessionDto> = emptyList(),
    val sets: List<SetDto> = emptyList(),
) {
    val rowCount: Int
        get() = exercises.size + templates.size + templateExercises.size + sessions.size + sets.size

    /**
     * Splits into batches of at most [maxRows] rows, keeping parents (exercises, templates,
     * sessions) ahead of the rows that point to them. Always returns at least one batch.
     */
    fun chunked(maxRows: Int): List<SyncBatch> {
        require(maxRows > 0) { "maxRows must be positive" }
        if (rowCount <= maxRows) return listOf(this)
        val rows: List<Any> = exercises + templates + sessions + templateExercises + sets
        return rows.chunked(maxRows).map { chunk ->
            SyncBatch(
                nickname = nickname,
                exercises = chunk.filterIsInstance<ExerciseDto>(),
                templates = chunk.filterIsInstance<TemplateDto>(),
                templateExercises = chunk.filterIsInstance<TemplateExerciseDto>(),
                sessions = chunk.filterIsInstance<SessionDto>(),
                sets = chunk.filterIsInstance<SetDto>(),
            )
        }
    }
}

@Serializable
data class ExerciseDto(
    val id: String,
    val name: String,
    val muscleGroup: String,
    val equipment: String,
    val isCustom: Boolean,
    val archived: Boolean,
    val updatedAt: Long,
    val deleted: Boolean,
)

/** [scheduledDays] is a bitmask: bit 0 = Monday ... bit 6 = Sunday. */
@Serializable
data class TemplateDto(
    val id: String,
    val name: String,
    val scheduledDays: Int,
    val updatedAt: Long,
    val deleted: Boolean,
)

@Serializable
data class TemplateExerciseDto(
    val id: String,
    val templateId: String,
    val exerciseId: String,
    val position: Int,
    val targetSets: Int,
    val targetReps: Int,
    val updatedAt: Long,
    val deleted: Boolean,
)

@Serializable
data class SessionDto(
    val id: String,
    val templateId: String?,
    val name: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val notes: String,
    val updatedAt: Long,
    val deleted: Boolean,
)

@Serializable
data class SetDto(
    val id: String,
    val sessionId: String,
    val exerciseId: String,
    /** Position of the exercise within its session. */
    val exerciseOrder: Int,
    val setIndex: Int,
    val weightKg: Double,
    val reps: Int,
    val updatedAt: Long,
    val deleted: Boolean,
)

@Serializable
data class SyncResult(val accepted: Int)

@Serializable
data class RegisterRequest(val email: String, val password: String, val nickname: String)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class AuthResponse(val token: String, val nickname: String)

@Serializable
data class ErrorResponse(val error: String)

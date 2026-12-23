package dev.trophy.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** The single local user. Only nickname and (when signed in) email are kept. */
@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey val id: Int = SINGLE_ROW_ID,
    val nickname: String,
    val email: String? = null,
    val updatedAt: Long,
) {
    companion object {
        const val SINGLE_ROW_ID = 1
    }
}

@Entity(tableName = "exercises", indices = [Index("name")])
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val name: String,
    val muscleGroup: String,
    val equipment: String,
    val isCustom: Boolean,
    val archived: Boolean = false,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /** Set by database triggers on every write; see SyncTracking. Never set it in code. */
    val changeSeq: Long = 0,
)

/** A workout in the schedule. [scheduledDays] is a bitmask, bit 0 = Monday. */
@Entity(tableName = "templates")
data class TemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val scheduledDays: Int = 0,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /** Set by database triggers on every write; see SyncTracking. Never set it in code. */
    val changeSeq: Long = 0,
)

@Entity(tableName = "template_exercises", indices = [Index("templateId"), Index("exerciseId")])
data class TemplateExerciseEntity(
    @PrimaryKey val id: String,
    val templateId: String,
    val exerciseId: String,
    val position: Int,
    val targetSets: Int,
    val targetReps: Int,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /** Set by database triggers on every write; see SyncTracking. Never set it in code. */
    val changeSeq: Long = 0,
)

/** A performed workout. [finishedAt] is null while it is in progress. */
@Entity(tableName = "sessions", indices = [Index("startedAt")])
data class SessionEntity(
    @PrimaryKey val id: String,
    val templateId: String?,
    val name: String,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val notes: String = "",
    val updatedAt: Long,
    val deleted: Boolean = false,
    /** Set by database triggers on every write; see SyncTracking. Never set it in code. */
    val changeSeq: Long = 0,
)

/**
 * One set. A set with `reps == 0` is a placeholder the user has not filled in yet;
 * placeholders are dropped when a workout is finished and never count in history.
 */
@Entity(tableName = "sets", indices = [Index("sessionId"), Index("exerciseId")])
data class SetEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val exerciseId: String,
    val exerciseOrder: Int,
    val setIndex: Int,
    val weightKg: Double = 0.0,
    val reps: Int = 0,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /** Set by database triggers on every write; see SyncTracking. Never set it in code. */
    val changeSeq: Long = 0,
)

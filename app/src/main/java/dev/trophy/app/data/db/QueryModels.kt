package dev.trophy.app.data.db

/** A template's exercise with its display name. */
data class TemplateItem(
    val id: String,
    val exerciseId: String,
    val exerciseName: String,
    val position: Int,
    val targetSets: Int,
    val targetReps: Int,
)

/** A set together with its exercise's name, for session screens. */
data class SessionSetRow(
    val id: String,
    val exerciseId: String,
    val exerciseName: String,
    val exerciseOrder: Int,
    val setIndex: Int,
    val weightKg: Double,
    val reps: Int,
)

data class SessionSummary(
    val id: String,
    val name: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val setCount: Int,
    val exerciseCount: Int,
    val volumeKg: Double,
)

data class WeightReps(val weightKg: Double, val reps: Int)

/** A performed set with the start time of its session, for progression charts. */
data class HistorySet(
    val sessionId: String,
    val startedAt: Long,
    val weightKg: Double,
    val reps: Int,
)

package dev.trophy.server

import dev.trophy.server.db.Exercises
import dev.trophy.server.db.Sessions
import dev.trophy.server.db.TrophyDatabase
import dev.trophy.server.db.Users
import dev.trophy.server.db.WorkoutSets
import dev.trophy.shared.LiftSet
import dev.trophy.shared.Records
import kotlinx.serialization.Serializable
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

@Serializable
data class Me(val nickname: String, val email: String, val totalSessions: Int)

@Serializable
data class WeekStat(val weekStart: String, val sessions: Int, val volumeKg: Double)

@Serializable
data class Summary(
    val totalSessions: Int,
    val totalVolumeKg: Double,
    val sessionsThisMonth: Int,
    val streakWeeks: Int,
    val weeks: List<WeekStat>,
)

@Serializable
data class RecordsDto(val heaviestKg: Double, val bestE1rmKg: Double, val bestSetVolumeKg: Double)

@Serializable
data class ExerciseStat(
    val id: String,
    val name: String,
    val muscleGroup: String,
    val sessions: Int,
    val lastPerformed: Long,
    val records: RecordsDto,
)

@Serializable
data class ProgressPointDto(val startedAt: Long, val topWeightKg: Double, val bestE1rmKg: Double, val volumeKg: Double)

@Serializable
data class ExerciseProgress(val id: String, val name: String, val records: RecordsDto, val points: List<ProgressPointDto>)

@Serializable
data class SetView(val weightKg: Double, val reps: Int)

@Serializable
data class SessionExerciseView(val exerciseId: String, val name: String, val sets: List<SetView>)

@Serializable
data class SessionView(
    val id: String,
    val name: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val volumeKg: Double,
    val exercises: List<SessionExerciseView>,
)

/** One performed set (reps > 0) in a finished, non-deleted session. */
private data class Performed(
    val sessionId: String,
    val sessionName: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val exerciseId: String,
    val exerciseOrder: Int,
    val setIndex: Int,
    val weightKg: Double,
    val reps: Int,
) {
    val lift get() = LiftSet(weightKg, reps)
}

/**
 * Read-only statistics for the web dashboard. A single lifter's history is small, so sets are
 * loaded once per request and aggregated in Kotlin with the same record rules as the app.
 */
class StatsService(private val db: TrophyDatabase) {

    suspend fun me(userId: Long): Me {
        val user = db.query { Users.selectAll().where { Users.id eq userId }.single() }
        return Me(user[Users.nickname], user[Users.email], performed(userId).map { it.sessionId }.distinct().size)
    }

    suspend fun summary(userId: Long, zone: ZoneId, today: LocalDate = LocalDate.now(zone), weekCount: Int = 12): Summary {
        val sets = performed(userId)
        val sessions = sets.groupBy { it.sessionId }
        fun dateOf(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        fun weekOf(date: LocalDate) = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

        val sessionWeeks = sessions.mapValues { (_, s) -> weekOf(dateOf(s.first().startedAt)) }
        val thisWeek = weekOf(today)
        val weeks = (weekCount - 1 downTo 0).map { back ->
            val start = thisWeek.minusWeeks(back.toLong())
            val inWeek = sessions.filterKeys { sessionWeeks[it] == start }
            WeekStat(
                weekStart = start.toString(),
                sessions = inWeek.size,
                volumeKg = inWeek.values.flatten().sumOf { Records.setVolume(it.lift) },
            )
        }
        val activeWeeks = sessionWeeks.values.toSet()
        // The current week still counts toward the streak while it is in progress.
        var cursor = if (thisWeek in activeWeeks) thisWeek else thisWeek.minusWeeks(1)
        var streak = 0
        while (cursor in activeWeeks) {
            streak++
            cursor = cursor.minusWeeks(1)
        }
        return Summary(
            totalSessions = sessions.size,
            totalVolumeKg = sets.sumOf { Records.setVolume(it.lift) },
            sessionsThisMonth = sessions.values.count {
                val date = dateOf(it.first().startedAt)
                date.year == today.year && date.month == today.month
            },
            streakWeeks = streak,
            weeks = weeks,
        )
    }

    suspend fun exercises(userId: Long): List<ExerciseStat> {
        val byExercise = performed(userId).groupBy { it.exerciseId }
        val info = exerciseInfo(userId)
        return byExercise.mapNotNull { (id, sets) ->
            val exercise = info[id] ?: return@mapNotNull null
            ExerciseStat(
                id = id,
                name = exercise.first,
                muscleGroup = exercise.second,
                sessions = sets.map { it.sessionId }.distinct().size,
                lastPerformed = sets.maxOf { it.startedAt },
                records = Records.compute(sets.map { it.lift }).toDto(),
            )
        }.sortedByDescending { it.lastPerformed }
    }

    /** Null if the user has no such exercise. */
    suspend fun exerciseProgress(userId: Long, exerciseId: String): ExerciseProgress? {
        val exercise = exerciseInfo(userId)[exerciseId] ?: return null
        val sets = performed(userId).filter { it.exerciseId == exerciseId }
        val points = sets.groupBy { it.sessionId }.values.map { sessionSets ->
            val lifts = sessionSets.map { it.lift }
            val records = Records.compute(lifts)
            ProgressPointDto(sessionSets.first().startedAt, records.heaviestKg, records.bestE1rmKg, lifts.sumOf(Records::setVolume))
        }.sortedBy { it.startedAt }
        return ExerciseProgress(exerciseId, exercise.first, Records.compute(sets.map { it.lift }).toDto(), points)
    }

    /** Newest first; [before] pages by session start time. */
    suspend fun sessions(userId: Long, limit: Int, before: Long?): List<SessionView> {
        val info = exerciseInfo(userId)
        return performed(userId)
            .filter { before == null || it.startedAt < before }
            .groupBy { it.sessionId }.values
            .sortedByDescending { it.first().startedAt }
            .take(limit)
            .map { sets ->
                val first = sets.first()
                SessionView(
                    id = first.sessionId,
                    name = first.sessionName,
                    startedAt = first.startedAt,
                    finishedAt = first.finishedAt,
                    volumeKg = sets.sumOf { Records.setVolume(it.lift) },
                    exercises = sets.groupBy { it.exerciseId }.values
                        .sortedBy { it.first().exerciseOrder }
                        .map { exerciseSets ->
                            val exerciseId = exerciseSets.first().exerciseId
                            SessionExerciseView(
                                exerciseId = exerciseId,
                                name = info[exerciseId]?.first ?: "Unknown exercise",
                                sets = exerciseSets.sortedBy { it.setIndex }.map { SetView(it.weightKg, it.reps) },
                            )
                        },
                )
            }
    }

    private suspend fun performed(userId: Long): List<Performed> = db.query {
        WorkoutSets.join(
            Sessions,
            JoinType.INNER,
            additionalConstraint = { (Sessions.userId eq WorkoutSets.userId) and (Sessions.id eq WorkoutSets.sessionId) },
        )
            .selectAll()
            .where {
                (WorkoutSets.userId eq userId) and (WorkoutSets.deleted eq false) and (WorkoutSets.reps greater 0) and
                    (Sessions.deleted eq false) and Sessions.finishedAt.isNotNull()
            }
            .map {
                Performed(
                    sessionId = it[Sessions.id],
                    sessionName = it[Sessions.name],
                    startedAt = it[Sessions.startedAt],
                    finishedAt = it[Sessions.finishedAt],
                    exerciseId = it[WorkoutSets.exerciseId],
                    exerciseOrder = it[WorkoutSets.exerciseOrder],
                    setIndex = it[WorkoutSets.setIndex],
                    weightKg = it[WorkoutSets.weightKg],
                    reps = it[WorkoutSets.reps],
                )
            }
    }

    /** id → (name, muscle group) for the user's non-deleted exercises. */
    private suspend fun exerciseInfo(userId: Long): Map<String, Pair<String, String>> = db.query {
        Exercises.selectAll()
            .where { (Exercises.userId eq userId) and (Exercises.deleted eq false) }
            .associate { it[Exercises.id] to (it[Exercises.name] to it[Exercises.muscleGroup]) }
    }

    private fun dev.trophy.shared.PersonalRecords.toDto() = RecordsDto(heaviestKg, bestE1rmKg, bestSetVolumeKg)
}

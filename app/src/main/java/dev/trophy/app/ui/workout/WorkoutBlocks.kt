package dev.trophy.app.ui.workout

import dev.trophy.app.data.ExerciseContext
import dev.trophy.app.data.db.SessionSetRow
import dev.trophy.app.data.db.SetEntity
import dev.trophy.shared.LiftSet
import dev.trophy.shared.RecordKind
import dev.trophy.shared.Records

data class SetLine(
    val row: SessionSetRow,
    /** 1-based number shown to the user. */
    val number: Int,
    /** The set with the same number last session, if there was one. */
    val lastTime: SetEntity?,
    /** Records this set beats; empty if none (or not filled in). */
    val newRecords: Set<RecordKind>,
)

data class ExerciseBlock(
    val exerciseId: String,
    val name: String,
    val sets: List<SetLine>,
    /** Null while the comparison data is still loading. */
    val context: ExerciseContext?,
    val volumeKg: Double,
    val lastVolumeKg: Double,
)

/** Groups a session's sets by exercise and compares each one with last session and the PRs. */
fun buildBlocks(rows: List<SessionSetRow>, contexts: Map<String, ExerciseContext>): List<ExerciseBlock> =
    rows.groupBy { it.exerciseId }.values
        .sortedBy { it.first().exerciseOrder }
        .map { exerciseRows ->
            val sorted = exerciseRows.sortedBy { it.setIndex }
            val first = sorted.first()
            val context = contexts[first.exerciseId]
            val lifts = sorted.map { LiftSet(it.weightKg, it.reps) }
            val badges = context?.let { Records.annotate(lifts, it.records) } ?: lifts.map { emptySet() }
            ExerciseBlock(
                exerciseId = first.exerciseId,
                name = first.exerciseName,
                sets = sorted.mapIndexed { i, row ->
                    SetLine(row, number = i + 1, lastTime = context?.lastSets?.getOrNull(i), newRecords = badges[i])
                },
                context = context,
                volumeKg = lifts.sumOf { Records.setVolume(it) },
                lastVolumeKg = context?.lastSets.orEmpty().sumOf { Records.setVolume(LiftSet(it.weightKg, it.reps)) },
            )
        }

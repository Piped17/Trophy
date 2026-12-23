package dev.trophy.shared

/** One performed set, reduced to what record calculations need. */
data class LiftSet(val weightKg: Double, val reps: Int)

/** Best values ever achieved for one exercise. All zero when there is no history. */
data class PersonalRecords(
    val heaviestKg: Double = 0.0,
    val bestE1rmKg: Double = 0.0,
    val bestSetVolumeKg: Double = 0.0,
)

enum class RecordKind { HEAVIEST, E1RM, VOLUME }

object Records {
    /**
     * Estimated one-rep max using the Epley formula. A single is its own max;
     * sets with no reps or no weight estimate nothing.
     */
    fun estimatedOneRepMax(weightKg: Double, reps: Int): Double = when {
        reps <= 0 || weightKg <= 0.0 -> 0.0
        reps == 1 -> weightKg
        else -> weightKg * (1 + reps / 30.0)
    }

    fun setVolume(set: LiftSet): Double = if (set.isValid()) set.weightKg * set.reps else 0.0

    fun compute(sets: Iterable<LiftSet>): PersonalRecords =
        sets.fold(PersonalRecords()) { acc, set -> acc.including(set) }

    /**
     * For each set in order, which records it beats given [prior] history plus the sets
     * before it in the same list. Used to badge new PRs during a workout.
     */
    fun annotate(sets: List<LiftSet>, prior: PersonalRecords): List<Set<RecordKind>> {
        var running = prior
        return sets.map { set ->
            beats(set, running).also { running = running.including(set) }
        }
    }

    /** Which records [set] would beat. Ties are not records. */
    fun beats(set: LiftSet, records: PersonalRecords): Set<RecordKind> {
        if (!set.isValid()) return emptySet()
        return buildSet {
            if (set.weightKg > records.heaviestKg) add(RecordKind.HEAVIEST)
            if (estimatedOneRepMax(set.weightKg, set.reps) > records.bestE1rmKg) add(RecordKind.E1RM)
            if (setVolume(set) > records.bestSetVolumeKg) add(RecordKind.VOLUME)
        }
    }

    private fun LiftSet.isValid() = reps > 0 && weightKg > 0.0

    private fun PersonalRecords.including(set: LiftSet): PersonalRecords {
        if (!set.isValid()) return this
        return PersonalRecords(
            heaviestKg = maxOf(heaviestKg, set.weightKg),
            bestE1rmKg = maxOf(bestE1rmKg, estimatedOneRepMax(set.weightKg, set.reps)),
            bestSetVolumeKg = maxOf(bestSetVolumeKg, setVolume(set)),
        )
    }
}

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

    /**
     * Below this many kg two weights count as the same lift. Weights typed in lb are rounded to 0.1 lb
     * (about 0.045 kg), so retyping a PR shown in lb must not count as beating it. Real increments are 0.25 kg+.
     */
    const val SAME_WEIGHT_KG = 0.05

    /** Which records [set] would beat. Ties (within [SAME_WEIGHT_KG] of weight) are not records. */
    fun beats(set: LiftSet, records: PersonalRecords): Set<RecordKind> {
        if (!set.isValid()) return emptySet()
        val e1rmSlack = estimatedOneRepMax(SAME_WEIGHT_KG, set.reps)
        return buildSet {
            if (set.weightKg > records.heaviestKg + SAME_WEIGHT_KG) add(RecordKind.HEAVIEST)
            if (estimatedOneRepMax(set.weightKg, set.reps) > records.bestE1rmKg + e1rmSlack) add(RecordKind.E1RM)
            if (setVolume(set) > records.bestSetVolumeKg + SAME_WEIGHT_KG * set.reps) add(RecordKind.VOLUME)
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

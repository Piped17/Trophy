package dev.trophy.app.ui.workout

import dev.trophy.app.data.ExerciseContext
import dev.trophy.app.data.db.SessionSetRow
import dev.trophy.app.data.db.SetEntity
import dev.trophy.shared.PersonalRecords
import dev.trophy.shared.RecordKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutBlocksTest {
    private fun row(id: String, exercise: String, order: Int, index: Int, weight: Double, reps: Int) =
        SessionSetRow(id, exercise, exercise.uppercase(), order, index, weight, reps)

    private fun last(weight: Double, reps: Int, index: Int) =
        SetEntity("old-$index", "old", "bench", 0, index, weight, reps, updatedAt = 0)

    @Test
    fun `groups by exercise in session order`() {
        val blocks = buildBlocks(
            listOf(row("1", "row", 1, 0, 60.0, 10), row("2", "bench", 0, 0, 80.0, 8), row("3", "bench", 0, 1, 80.0, 8)),
            emptyMap(),
        )
        assertEquals(listOf("bench", "row"), blocks.map { it.exerciseId })
        assertEquals(listOf(1, 2), blocks[0].sets.map { it.number })
    }

    @Test
    fun `pairs each set with the same set last time and badges records`() {
        val context = ExerciseContext(
            lastSets = listOf(last(100.0, 5, 0)),
            records = PersonalRecords(heaviestKg = 100.0, bestE1rmKg = 116.7, bestSetVolumeKg = 500.0),
        )
        val blocks = buildBlocks(
            listOf(row("1", "bench", 0, 0, 102.5, 5), row("2", "bench", 0, 1, 0.0, 0)),
            mapOf("bench" to context),
        )
        val sets = blocks.single().sets
        assertEquals(100.0, sets[0].lastTime!!.weightKg, 0.0)
        assertNull(sets[1].lastTime)
        assertEquals(RecordKind.entries.toSet(), sets[0].newRecords)
        assertTrue(sets[1].newRecords.isEmpty())
        assertEquals(512.5, blocks.single().volumeKg, 0.0)
        assertEquals(500.0, blocks.single().lastVolumeKg, 0.0)
    }

    @Test
    fun `no badges while comparison data is loading`() {
        val blocks = buildBlocks(listOf(row("1", "bench", 0, 0, 100.0, 5)), emptyMap())
        assertTrue(blocks.single().sets.single().newRecords.isEmpty())
        assertNull(blocks.single().context)
    }
}

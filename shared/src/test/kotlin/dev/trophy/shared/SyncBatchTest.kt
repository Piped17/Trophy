package dev.trophy.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class SyncBatchTest {
    private fun set(i: Int) = SetDto("set-$i", "s", "e", 0, i, 50.0, 5, 0, false)

    @Test
    fun `small batch stays whole, even when empty`() {
        assertEquals(1, SyncBatch(nickname = "Ada").chunked(10).size)
        val batch = SyncBatch(sets = List(3) { set(it) })
        assertEquals(listOf(batch), batch.chunked(3))
    }

    @Test
    fun `large batch splits without losing rows and parents come first`() {
        val batch = SyncBatch(
            nickname = "Ada",
            exercises = listOf(ExerciseDto("e", "Bench", "Chest", "Barbell", false, false, 0, false)),
            sessions = listOf(SessionDto("s", null, "Push", 0, 1, "", 0, false)),
            sets = List(7) { set(it) },
        )
        val chunks = batch.chunked(4)
        assertEquals(listOf(4, 4, 1), chunks.map { it.rowCount })
        assertEquals(1, chunks.first().exercises.size)
        assertEquals(1, chunks.first().sessions.size)
        assertEquals(batch.sets, chunks.flatMap { it.sets })
        assertEquals(setOf("Ada"), chunks.map { it.nickname }.toSet())
    }
}

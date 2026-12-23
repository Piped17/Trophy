package dev.trophy.app.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.trophy.app.FakeClock
import dev.trophy.app.SequentialIds
import dev.trophy.app.addExercise
import dev.trophy.app.data.db.TrophyDatabase
import dev.trophy.app.inMemoryDatabase
import dev.trophy.shared.PersonalRecords
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkoutRepositoryTest {
    private lateinit var db: TrophyDatabase
    private val clock = FakeClock()
    private lateinit var workouts: WorkoutRepository
    private lateinit var schedule: ScheduleRepository

    @Before
    fun setUp() {
        db = inMemoryDatabase()
        val ids = SequentialIds()
        workouts = WorkoutRepository(db, clock, ids)
        schedule = ScheduleRepository(db, clock, ids)
    }

    @After
    fun tearDown() = db.close()

    /** Logs a finished workout of [exerciseId] with the given (weight, reps) sets. */
    private suspend fun logWorkout(exerciseId: String, vararg sets: Pair<Double, Int>): String {
        val sessionId = workouts.startWorkout(templateId = null)
        workouts.addExercise(sessionId, exerciseId)
        repeat(sets.size - 1) { workouts.addSet(sessionId, exerciseId) }
        db.setDao().getForSession(sessionId).zip(sets).forEach { (row, set) ->
            workouts.updateSet(row.id, set.first, set.second)
        }
        assertTrue(workouts.finishWorkout(sessionId))
        return sessionId
    }

    @Test
    fun `starting from a template creates the target number of empty sets in order`() = runTest {
        db.addExercise("bench")
        db.addExercise("row")
        val templateId = schedule.createTemplate("Upper")
        schedule.addExercise(templateId, "bench", targetSets = 3)
        schedule.addExercise(templateId, "row", targetSets = 2)

        val sessionId = workouts.startWorkout(templateId)

        val sets = db.setDao().getForSession(sessionId)
        assertEquals(listOf("bench", "bench", "bench", "row", "row"), sets.map { it.exerciseId })
        assertTrue(sets.all { it.reps == 0 })
        assertEquals("Upper", db.sessionDao().get(sessionId)?.name)
    }

    @Test
    fun `finishing drops unfilled sets and keeps the rest`() = runTest {
        db.addExercise("bench")
        val sessionId = workouts.startWorkout(null)
        workouts.addExercise(sessionId, "bench")
        workouts.addSet(sessionId, "bench")
        val first = db.setDao().getForSession(sessionId).first()
        workouts.updateSet(first.id, 100.0, 5)

        assertTrue(workouts.finishWorkout(sessionId))

        val kept = db.setDao().getForSession(sessionId)
        assertEquals(1, kept.size)
        assertEquals(100.0, kept.single().weightKg, 0.0)
        assertNotNull(db.sessionDao().get(sessionId)?.finishedAt)
    }

    @Test
    fun `finishing an empty workout discards it`() = runTest {
        db.addExercise("bench")
        val sessionId = workouts.startWorkout(null)
        workouts.addExercise(sessionId, "bench")

        assertFalse(workouts.finishWorkout(sessionId))
        assertTrue(db.sessionDao().get(sessionId)!!.deleted)
        assertNull(workouts.observeActive().first())
    }

    @Test
    fun `context shows the most recent other session and records across all of them`() = runTest {
        db.addExercise("bench")
        logWorkout("bench", 100.0 to 5, 100.0 to 5)
        logWorkout("bench", 105.0 to 3, 95.0 to 8)
        val current = workouts.startWorkout(null)
        workouts.addExercise(current, "bench")

        val context = workouts.exerciseContext("bench", current)

        assertEquals(listOf(105.0 to 3, 95.0 to 8), context.lastSets.map { it.weightKg to it.reps })
        assertEquals(105.0, context.records.heaviestKg, 0.0)
        assertEquals(95.0 * (1 + 8 / 30.0), context.records.bestE1rmKg, 1e-9)
        assertEquals(760.0, context.records.bestSetVolumeKg, 0.0)
    }

    @Test
    fun `context ignores the current session, deleted sessions and other exercises`() = runTest {
        db.addExercise("bench")
        db.addExercise("squat")
        val deleted = logWorkout("bench", 200.0 to 1)
        workouts.discardWorkout(deleted)
        logWorkout("squat", 150.0 to 5)
        val current = workouts.startWorkout(null)
        workouts.addExercise(current, "bench")
        workouts.updateSet(db.setDao().getForSession(current).single().id, 120.0, 5)

        val context = workouts.exerciseContext("bench", current)

        assertTrue(context.lastSets.isEmpty())
        assertEquals(PersonalRecords(), context.records)
    }

    @Test
    fun `adding a set carries over the previous weight but not the reps`() = runTest {
        db.addExercise("bench")
        val sessionId = workouts.startWorkout(null)
        workouts.addExercise(sessionId, "bench")
        workouts.updateSet(db.setDao().getForSession(sessionId).single().id, 80.0, 8)

        workouts.addSet(sessionId, "bench")

        val second = db.setDao().getForSession(sessionId).last()
        assertEquals(1, second.setIndex)
        assertEquals(80.0, second.weightKg, 0.0)
        assertEquals(0, second.reps)
    }

    @Test
    fun `adding an exercise that is already in the workout adds a set to it`() = runTest {
        db.addExercise("bench")
        db.addExercise("row")
        val sessionId = workouts.startWorkout(null)
        workouts.addExercise(sessionId, "bench")
        workouts.addExercise(sessionId, "row")

        workouts.addExercise(sessionId, "bench")

        val bench = db.setDao().getForSession(sessionId).filter { it.exerciseId == "bench" }
        assertEquals(listOf(0, 1), bench.map { it.setIndex })
        assertEquals(setOf(0), bench.map { it.exerciseOrder }.toSet())
    }

    @Test
    fun `progress has one point per finished session in time order`() = runTest {
        db.addExercise("bench")
        logWorkout("bench", 100.0 to 5, 90.0 to 10)
        logWorkout("bench", 110.0 to 1)

        val points = workouts.observeProgress("bench").first()

        assertEquals(2, points.size)
        assertEquals(100.0, points[0].topWeightKg, 0.0)
        assertEquals(1400.0, points[0].volumeKg, 0.0)
        assertEquals(110.0, points[1].topWeightKg, 0.0)
        assertTrue(points[0].startedAt < points[1].startedAt)
    }

    @Test
    fun `history summarises only finished sessions`() = runTest {
        db.addExercise("bench")
        logWorkout("bench", 100.0 to 5, 100.0 to 5)
        workouts.startWorkout(null) // still in progress

        val history = workouts.observeHistory().first()

        assertEquals(1, history.size)
        assertEquals(2, history.single().setCount)
        assertEquals(1000.0, history.single().volumeKg, 0.0)
    }
}

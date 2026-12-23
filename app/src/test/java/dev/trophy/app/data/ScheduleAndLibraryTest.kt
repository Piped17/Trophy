package dev.trophy.app.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.trophy.app.FakeClock
import dev.trophy.app.SequentialIds
import dev.trophy.app.addExercise
import dev.trophy.app.data.db.TrophyDatabase
import dev.trophy.app.inMemoryDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.DayOfWeek

@RunWith(AndroidJUnit4::class)
class ScheduleAndLibraryTest {
    private lateinit var db: TrophyDatabase
    private val clock = FakeClock()
    private val ids = SequentialIds()
    private lateinit var schedule: ScheduleRepository
    private lateinit var exercises: ExerciseRepository

    @Before
    fun setUp() {
        db = inMemoryDatabase()
        schedule = ScheduleRepository(db, clock, ids)
        exercises = ExerciseRepository(db.exerciseDao(), clock, ids)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `move reorders template items`() = runTest {
        listOf("a", "b", "c").forEach { db.addExercise(it) }
        val t = schedule.createTemplate("Legs")
        listOf("a", "b", "c").forEach { schedule.addExercise(t, it) }
        val itemC = db.templateDao().getItems(t).last()

        schedule.move(t, itemC.id, -1)

        assertEquals(listOf("a", "c", "b"), schedule.observeItems(t).first().map { it.exerciseId })
    }

    @Test
    fun `deleting a template hides it and its items`() = runTest {
        db.addExercise("a")
        val t = schedule.createTemplate("Push")
        schedule.addExercise(t, "a")

        schedule.delete(t)

        assertTrue(schedule.observeTemplates().first().isEmpty())
        assertTrue(db.templateDao().getItems(t).isEmpty())
    }

    @Test
    fun `scheduled days toggle per weekday`() = runTest {
        val t = schedule.createTemplate("Pull")
        var mask = 0
        mask = Weekdays.toggle(mask, DayOfWeek.MONDAY)
        mask = Weekdays.toggle(mask, DayOfWeek.THURSDAY)
        schedule.setScheduledDays(t, mask)

        val days = Weekdays.days(schedule.observeTemplate(t).first()!!.scheduledDays)
        assertEquals(listOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), days)
    }

    @Test
    fun `bundled library parses, has unique ids and seeds idempotently`() = runTest {
        val json = File("src/main/assets/exercises.json").readText()
        val parsed = ExerciseLibrary.parse(json, now = 0)
        assertTrue("expected a decent library", parsed.size >= 50)
        assertEquals(parsed.size, parsed.map { it.id }.toSet().size)
        assertTrue(parsed.all { it.muscleGroup in ExerciseCatalog.muscleGroups })
        assertTrue(parsed.all { it.equipment in ExerciseCatalog.equipment })

        exercises.seedLibrary(json)
        exercises.setHidden(parsed.first().id, true)
        exercises.seedLibrary(json)

        assertEquals(parsed.size - 1, exercises.observeAll().first().size)
        assertEquals(parsed.size, exercises.observeAll(includeHidden = true).first().size)
    }

    @Test
    fun `custom exercises are marked custom`() = runTest {
        val id = exercises.createCustom("  Zercher Squat ", "Legs", "Barbell")

        val created = exercises.observe(id).first()!!
        assertEquals("Zercher Squat", created.name)
        assertTrue(created.isCustom)
    }
}

package dev.trophy.app.ui

import dev.trophy.app.data.db.ExerciseEntity
import dev.trophy.app.ui.common.Format
import dev.trophy.app.ui.exercises.axisRange
import dev.trophy.app.ui.exercises.filterExercises
import dev.trophy.app.ui.settings.validateServerUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmallLogicTest {
    @Test
    fun `server url must be http or https with a host`() {
        assertNull(validateServerUrl("https://trophy.example.com"))
        assertNull(validateServerUrl(" http://10.0.2.2:8080 "))
        assertNotNull(validateServerUrl("trophy.example.com"))
        assertNotNull(validateServerUrl("https://"))
    }

    @Test
    fun `weight parsing accepts comma and dot`() {
        assertEquals(82.5, Format.parseWeight("82,5")!!, 0.0)
        assertEquals(82.5, Format.parseWeight("82.5")!!, 0.0)
        assertNull(Format.parseWeight("abc"))
    }

    @Test
    fun `exercise filter matches name and group`() {
        fun e(name: String, group: String) = ExerciseEntity(name, name, group, "Barbell", false, updatedAt = 0)
        val all = listOf(e("Bench Press", "Chest"), e("Back Squat", "Legs"), e("Incline Bench", "Chest"))
        assertEquals(2, filterExercises(all, "bench", null).size)
        assertEquals(listOf("Back Squat"), filterExercises(all, "", "Legs").map { it.name })
    }

    @Test
    fun `axis range covers the data on round steps`() {
        val (low, high, step) = axisRange(listOf(82.5, 117.0))
        assertTrue(low <= 82.5 && high >= 117.0)
        assertEquals(0.0, low % step, 0.0)
        assertEquals(0.0, high % step, 0.0)
        val (singleLow, singleHigh, _) = axisRange(listOf(100.0))
        assertTrue(singleLow < 100.0 && singleHigh > 100.0)
    }
}

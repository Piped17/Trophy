package dev.trophy.app.ui

import dev.trophy.app.data.WeightUnit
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
import java.text.DecimalFormatSymbols
import java.util.Locale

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
        assertEquals(82.5, Format.parseWeight("82,5", WeightUnit.KG)!!, 0.0)
        assertEquals(82.5, Format.parseWeight("82.5", WeightUnit.KG)!!, 0.0)
        assertNull(Format.parseWeight("abc", WeightUnit.KG))
    }

    @Test
    fun `pounds are converted to kg when typed and back when shown`() {
        assertEquals(61.235, Format.parseWeight("135", WeightUnit.LB)!!, 0.001)
        assertEquals(100.0, WeightUnit.LB.toKg(WeightUnit.LB.fromKg(100.0)), 1e-9)
        assertEquals("135", Format.weightInput(Format.parseWeight("135", WeightUnit.LB)!!, WeightUnit.LB))
    }

    @Test
    fun `weights are rounded per unit`() {
        // Format follows the device locale, so build the expected separators from it.
        val symbols = DecimalFormatSymbols(Locale.getDefault())
        val dot = symbols.decimalSeparator
        val thousands = symbols.groupingSeparator
        assertEquals("82${dot}5", Format.weight(82.5, WeightUnit.KG))
        assertEquals("176${dot}4 lb", Format.weightWithUnit(80.0, WeightUnit.LB))
        assertEquals("80 kg × 5", Format.set(80.0, 5, WeightUnit.KG))
        assertEquals("", Format.weightInput(0.0, WeightUnit.LB))
        assertEquals("2${thousands}205 lb", Format.volume(1000.0, WeightUnit.LB))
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

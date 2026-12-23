package dev.trophy.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecordsTest {
    @Test
    fun `epley estimate matches formula`() {
        assertEquals(100.0 * (1 + 5 / 30.0), Records.estimatedOneRepMax(100.0, 5), 1e-9)
    }

    @Test
    fun `single rep is its own max`() {
        assertEquals(140.0, Records.estimatedOneRepMax(140.0, 1))
    }

    @Test
    fun `invalid sets estimate zero`() {
        assertEquals(0.0, Records.estimatedOneRepMax(100.0, 0))
        assertEquals(0.0, Records.estimatedOneRepMax(0.0, 10))
    }

    @Test
    fun `compute takes best of each kind across sets`() {
        val records = Records.compute(
            listOf(LiftSet(100.0, 5), LiftSet(120.0, 1), LiftSet(80.0, 12), LiftSet(0.0, 20)),
        )
        assertEquals(120.0, records.heaviestKg)
        assertEquals(120.0, records.bestE1rmKg, 1e-9)
        assertEquals(960.0, records.bestSetVolumeKg)
    }

    @Test
    fun `compute of nothing is all zero`() {
        assertEquals(PersonalRecords(), Records.compute(emptyList()))
    }

    @Test
    fun `beats reports only strictly better kinds`() {
        val records = PersonalRecords(heaviestKg = 100.0, bestE1rmKg = 117.0, bestSetVolumeKg = 500.0)
        assertEquals(setOf(RecordKind.HEAVIEST), Records.beats(LiftSet(105.0, 1), records))
        assertEquals(setOf(RecordKind.E1RM, RecordKind.VOLUME), Records.beats(LiftSet(95.0, 8), records))
        assertTrue(Records.beats(LiftSet(100.0, 5), records).isEmpty())
    }

    @Test
    fun `retyping a record shown in pounds is not a new record`() {
        val previous = LiftSet(80.0, 5)
        val records = Records.compute(listOf(previous))
        val retyped = LiftSet(176.4 / 2.2046226218, 5) // 80 kg shows as 176.4 lb; typing it back gives 80.0136 kg
        assertTrue(Records.beats(retyped, records).isEmpty())
        assertEquals(RecordKind.entries.toSet(), Records.beats(LiftSet(80.25, 5), records))
    }

    @Test
    fun `first ever set beats everything`() {
        assertEquals(RecordKind.entries.toSet(), Records.beats(LiftSet(20.0, 10), PersonalRecords()))
    }

    @Test
    fun `invalid set beats nothing`() {
        assertTrue(Records.beats(LiftSet(50.0, 0), PersonalRecords()).isEmpty())
    }

    @Test
    fun `annotate counts earlier sets in the same workout`() {
        val prior = PersonalRecords(heaviestKg = 100.0, bestE1rmKg = 120.0, bestSetVolumeKg = 800.0)
        val badges = Records.annotate(
            listOf(LiftSet(102.5, 3), LiftSet(102.5, 3), LiftSet(105.0, 1)),
            prior,
        )
        assertEquals(setOf(RecordKind.HEAVIEST), badges[0])
        assertTrue(badges[1].isEmpty(), "repeating a set just set is not a new record")
        assertEquals(setOf(RecordKind.HEAVIEST), badges[2])
    }
}

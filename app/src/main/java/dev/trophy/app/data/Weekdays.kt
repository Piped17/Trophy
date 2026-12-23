package dev.trophy.app.data

import java.time.DayOfWeek

/** Weekday bitmask helpers: bit 0 = Monday ... bit 6 = Sunday. */
object Weekdays {
    const val ALL = 0b111_1111

    fun bit(day: DayOfWeek): Int = 1 shl (day.value - 1)

    fun contains(mask: Int, day: DayOfWeek): Boolean = mask and bit(day) != 0

    fun toggle(mask: Int, day: DayOfWeek): Int = mask xor bit(day)

    fun days(mask: Int): List<DayOfWeek> = DayOfWeek.entries.filter { contains(mask, it) }
}

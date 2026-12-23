package dev.trophy.app.timer

import dev.trophy.app.data.Clock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RestTimerTest {
    private var now = 1_000_000L
    private val clock = Clock { now }
    private val alarm = RecordingAlarm()
    private val timer = RestTimer(clock, alarm)

    @Test
    fun `starting schedules the alarm at the end of the rest`() {
        timer.start(90)
        assertEquals(now + 90_000, timer.state.value?.endsAt)
        assertEquals(listOf(now + 90_000), alarm.scheduled)
        assertEquals(90_000L, timer.state.value?.remainingMillis(now))
    }

    @Test
    fun `starting again replaces the running rest`() {
        timer.start(90)
        now += 30_000
        timer.start(60)
        assertEquals(now + 60_000, timer.state.value?.endsAt)
        assertEquals(60_000L, timer.state.value?.totalMillis)
    }

    @Test
    fun `adjusting moves the end and reschedules`() {
        timer.start(90)
        timer.adjust(15)
        assertEquals(now + 105_000, timer.state.value?.endsAt)
        assertEquals(105_000L, timer.state.value?.totalMillis)
        timer.adjust(-30)
        assertEquals(now + 75_000, alarm.scheduled.last())
    }

    @Test
    fun `taking away more time than is left ends the rest without an alert`() {
        timer.start(90)
        now += 80_000
        timer.adjust(-15)
        assertNull(timer.state.value)
        assertEquals(1, alarm.cancelled)
    }

    @Test
    fun `skip cancels the alarm and finished only clears the state`() {
        timer.start(90)
        timer.skip()
        assertNull(timer.state.value)
        assertEquals(1, alarm.cancelled)

        timer.start(90)
        timer.finished(now + 90_000)
        assertNull(timer.state.value)
        assertEquals(1, alarm.cancelled)
    }

    @Test
    fun `an old alarm does not end a newer rest`() {
        timer.start(90)
        val oldEnd = now + 90_000
        now += 90_000
        timer.start(60)
        timer.finished(oldEnd)
        assertEquals(now + 60_000, timer.state.value?.endsAt)
    }

    @Test
    fun `adjusting with no rest running does nothing`() {
        timer.adjust(15)
        assertNull(timer.state.value)
        assertEquals(emptyList<Long>(), alarm.scheduled)
    }

    @Test
    fun `remaining time never goes negative`() {
        assertEquals(0L, RestState(endsAt = 10, totalMillis = 10).remainingMillis(now = 50))
    }

    @Test
    fun `labels round partial seconds up`() {
        assertEquals("1:30", restLabel(90_000))
        assertEquals("0:01", restLabel(1))
        assertEquals("0:00", restLabel(0))
        assertEquals("10:00", restLabel(600_000))
        assertEquals("0:00", restLabel(-5))
    }

    private class RecordingAlarm : RestAlarm {
        val scheduled = mutableListOf<Long>()
        var cancelled = 0

        override fun schedule(endsAt: Long) {
            scheduled += endsAt
        }

        override fun cancel() {
            cancelled++
        }
    }
}

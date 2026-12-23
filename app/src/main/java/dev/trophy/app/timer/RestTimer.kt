package dev.trophy.app.timer

import dev.trophy.app.data.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A running rest period. [totalMillis] is the full length, for drawing progress. */
data class RestState(val endsAt: Long, val totalMillis: Long) {
    fun remainingMillis(now: Long): Long = (endsAt - now).coerceAtLeast(0)
}

/** What happens when rest ends, even with the app in the background (alarm + notification on Android). */
interface RestAlarm {
    fun schedule(endsAt: Long)
    fun cancel()
}

/**
 * The rest countdown between sets. One per app, so it keeps running while you move between screens;
 * the [RestAlarm] makes sure you're told when it ends even if the app is closed.
 */
class RestTimer(private val clock: Clock, private val alarm: RestAlarm) {
    private val _state = MutableStateFlow<RestState?>(null)
    val state: StateFlow<RestState?> = _state.asStateFlow()

    /** Starts a new rest of [seconds], replacing any rest already running. */
    fun start(seconds: Int) {
        val total = seconds * 1000L
        begin(RestState(endsAt = clock.now() + total, totalMillis = total))
    }

    /** Adds or removes time. Taking away more than is left ends the rest. */
    fun adjust(deltaSeconds: Int) {
        val current = _state.value ?: return
        val delta = deltaSeconds * 1000L
        val endsAt = current.endsAt + delta
        if (endsAt <= clock.now()) {
            skip()
        } else {
            begin(RestState(endsAt, (current.totalMillis + delta).coerceAtLeast(1)))
        }
    }

    /** Ends the rest early; no alert is given. */
    fun skip() {
        _state.value = null
        alarm.cancel()
    }

    /**
     * The rest ending at [endsAt] ran out (its alarm fired, or the screen saw it reach zero).
     * A newer rest started in the meantime is left running.
     */
    fun finished(endsAt: Long) {
        _state.compareAndSet(_state.value?.takeIf { it.endsAt == endsAt } ?: return, null)
    }

    private fun begin(state: RestState) {
        _state.value = state
        alarm.schedule(state.endsAt)
    }
}

/** 90 000 ms → "1:30". Partial seconds round up, so the label reads 0:00 only when time is up. */
fun restLabel(millis: Long): String {
    val seconds = (millis.coerceAtLeast(0) + 999) / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

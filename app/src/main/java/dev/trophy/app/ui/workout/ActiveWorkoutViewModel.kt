package dev.trophy.app.ui.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.trophy.app.data.AppPreferences
import dev.trophy.app.data.ExerciseContext
import dev.trophy.app.data.ExerciseRepository
import dev.trophy.app.data.WorkoutRepository
import dev.trophy.app.data.db.SessionEntity
import dev.trophy.app.sync.SyncScheduler
import dev.trophy.app.timer.RestTimer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ActiveWorkoutState(
    val loaded: Boolean = false,
    val session: SessionEntity? = null,
    val blocks: List<ExerciseBlock> = emptyList(),
)

class ActiveWorkoutViewModel(
    private val sessionId: String,
    private val workouts: WorkoutRepository,
    private val exercises: ExerciseRepository,
    private val syncScheduler: SyncScheduler,
    private val restTimer: RestTimer,
    private val preferences: AppPreferences,
) : ViewModel() {
    private val contexts = MutableStateFlow<Map<String, ExerciseContext>>(emptyMap())
    private val requested = mutableSetOf<String>()

    private val rows = workouts.observeSessionSets(sessionId).onEach { rows ->
        rows.map { it.exerciseId }.distinct().filter(requested::add).forEach(::loadContext)
    }

    val state = combine(workouts.observeSession(sessionId), rows, contexts) { session, rows, contexts ->
        ActiveWorkoutState(loaded = true, session = session, blocks = buildBlocks(rows, contexts))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveWorkoutState())

    val library = exercises.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Last session and PRs don't change during a workout, so each is loaded once. */
    private fun loadContext(exerciseId: String) {
        viewModelScope.launch {
            val context = workouts.exerciseContext(exerciseId, sessionId)
            contexts.update { it + (exerciseId to context) }
        }
    }

    /** Sets ticked as done in this visit to the screen; ticking one starts the rest timer. */
    private val _done = MutableStateFlow<Set<String>>(emptySet())
    val done = _done.asStateFlow()
    val rest = restTimer.state

    fun toggleDone(setId: String) {
        val nowDone = setId !in _done.value
        _done.update { if (nowDone) it + setId else it - setId }
        if (nowDone) viewModelScope.launch { restTimer.start(preferences.current().restSeconds) }
    }

    fun adjustRest(deltaSeconds: Int) = restTimer.adjust(deltaSeconds)
    fun skipRest() = restTimer.skip()
    fun restElapsed(endsAt: Long) = restTimer.finished(endsAt)

    fun updateSet(setId: String, weightKg: Double, reps: Int) = launch { workouts.updateSet(setId, weightKg, reps) }
    fun addSet(exerciseId: String) = launch { workouts.addSet(sessionId, exerciseId) }
    fun removeSet(setId: String) = launch { workouts.removeSet(setId) }
    fun addExercise(exerciseId: String) = launch { workouts.addExercise(sessionId, exerciseId) }
    fun removeExercise(exerciseId: String) = launch { workouts.removeExercise(sessionId, exerciseId) }
    fun createAndAdd(name: String, group: String, equipment: String, picked: (String) -> Unit) = launch {
        picked(exercises.createCustom(name, group, equipment))
    }

    /** [onDone] gets true if the workout was saved, false if it was empty and discarded. */
    fun finish(onDone: (Boolean) -> Unit) = launch {
        restTimer.skip()
        val saved = workouts.finishWorkout(sessionId)
        if (saved) syncScheduler.syncSoon()
        onDone(saved)
    }

    fun discard(onDone: () -> Unit) = launch {
        restTimer.skip()
        workouts.discardWorkout(sessionId)
        onDone()
    }

    /** Writes run one at a time in the order issued, so fast typing can't store an older value last. */
    private val writes = Mutex()

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { writes.withLock { block() } }
    }
}

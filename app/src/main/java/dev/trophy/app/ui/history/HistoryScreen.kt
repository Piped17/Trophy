package dev.trophy.app.ui.history

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.trophy.app.data.WorkoutRepository
import dev.trophy.app.ui.common.EmptyState
import dev.trophy.app.ui.common.Format
import dev.trophy.app.ui.common.LocalWeightUnit
import dev.trophy.app.ui.common.ListCard
import dev.trophy.app.ui.common.trophyViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

class HistoryViewModel(workouts: WorkoutRepository) : ViewModel() {
    val sessions = workouts.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(onOpenSession: (String) -> Unit) {
    val viewModel = trophyViewModel { HistoryViewModel(it.workoutRepository) }
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()

    val unit = LocalWeightUnit.current
    Scaffold(topBar = { TopAppBar(title = { Text("History") }) }) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            if (sessions.isEmpty()) {
                item { EmptyState("No workouts yet", "Finish a workout and it will appear here.") }
            }
            items(sessions, key = { it.id }) { session ->
                ListCard(
                    headlineContent = { Text(session.name) },
                    overlineContent = { Text(Format.dateTime(session.startedAt)) },
                    supportingContent = {
                        Text(
                            "${session.exerciseCount} exercises · ${session.setCount} sets · ${Format.volume(session.volumeKg, unit)}",
                        )
                    },
                    onClick = { onOpenSession(session.id) },
                )
            }
        }
    }
}

package dev.trophy.app.ui.exercises

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.trophy.app.data.ExerciseRepository
import dev.trophy.app.data.WorkoutRepository
import dev.trophy.app.ui.common.EmptyState
import dev.trophy.app.ui.common.Format
import dev.trophy.app.ui.common.LocalWeightUnit
import dev.trophy.app.ui.common.SectionHeader
import dev.trophy.app.ui.common.trophyViewModel
import dev.trophy.shared.PersonalRecords
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ExerciseDetailViewModel(
    private val exerciseId: String,
    private val exercises: ExerciseRepository,
    workouts: WorkoutRepository,
) : ViewModel() {
    val exercise = exercises.observe(exerciseId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val progress = workouts.observeProgress(exerciseId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val records = workouts.observeRecords(exerciseId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PersonalRecords())

    fun setHidden(hidden: Boolean) {
        viewModelScope.launch { exercises.setHidden(exerciseId, hidden) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseDetailScreen(exerciseId: String, onBack: () -> Unit) {
    val viewModel = trophyViewModel(key = "exercise-$exerciseId") {
        ExerciseDetailViewModel(exerciseId, it.exerciseRepository, it.workoutRepository)
    }
    val exercise by viewModel.exercise.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val records by viewModel.records.collectAsStateWithLifecycle()

    val unit = LocalWeightUnit.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(exercise?.name ?: "") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    val e = exercise
                    if (e != null) {
                        IconButton(onClick = { viewModel.setHidden(!e.archived) }) {
                            if (e.archived) {
                                Icon(Icons.Filled.Visibility, contentDescription = "Show in exercise lists")
                            } else {
                                Icon(Icons.Filled.VisibilityOff, contentDescription = "Hide from exercise lists")
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            exercise?.let { e ->
                item {
                    Text(
                        exerciseSubtitle(e) + if (e.archived) " · Hidden" else "",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            if (progress.isEmpty()) {
                item { EmptyState("No history yet", "Log this exercise in a workout to see your records and progress.") }
                return@LazyColumn
            }
            item { SectionHeader("Personal records") }
            item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecordTile("Heaviest", Format.weightWithUnit(records.heaviestKg, unit), Modifier.weight(1f))
                    RecordTile("Est. 1RM", Format.weightWithUnit(records.bestE1rmKg, unit), Modifier.weight(1f))
                    RecordTile("Best set", Format.volume(records.bestSetVolumeKg, unit), Modifier.weight(1f))
                }
            }
            item { SectionHeader("Progress") }
            item { ProgressChart(progress, Modifier.padding(horizontal = 16.dp)) }
            item { SectionHeader("Sessions") }
            item { SessionTableHeader() }
            items(progress.asReversed(), key = { it.startedAt }) { point ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    TableCell(Format.date(point.startedAt), Modifier.weight(1.4f), TextAlign.Start)
                    TableCell(Format.weight(point.topWeightKg, unit), Modifier.weight(1f))
                    TableCell(Format.weight(point.bestE1rmKg, unit), Modifier.weight(1f))
                    TableCell(Format.volumeNumber(point.volumeKg, unit), Modifier.weight(1f))
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
private fun RecordTile(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun SessionTableHeader() {
    val unit = LocalWeightUnit.current.label
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        TableCell("Date", Modifier.weight(1.4f), TextAlign.Start, header = true)
        TableCell("Top $unit", Modifier.weight(1f), header = true)
        TableCell("e1RM $unit", Modifier.weight(1f), header = true)
        TableCell("Volume $unit", Modifier.weight(1f), header = true)
    }
}

@Composable
private fun TableCell(text: String, modifier: Modifier, align: TextAlign = TextAlign.End, header: Boolean = false) {
    Text(
        text,
        modifier = modifier,
        textAlign = align,
        style = if (header) {
            MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
        },
    )
}

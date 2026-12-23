package dev.trophy.app.ui.schedule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.trophy.app.data.ExerciseRepository
import dev.trophy.app.data.ScheduleRepository
import dev.trophy.app.data.Weekdays
import dev.trophy.app.data.db.TemplateItem
import dev.trophy.app.ui.exercises.ExercisePickerDialog
import dev.trophy.app.ui.common.trophyViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

class TemplateEditorViewModel(
    private val templateId: String,
    private val schedule: ScheduleRepository,
    private val exercises: ExerciseRepository,
) : ViewModel() {
    val template = schedule.observeTemplate(templateId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val items = schedule.observeItems(templateId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val library = exercises.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun rename(name: String) = launch { schedule.rename(templateId, name) }
    fun toggleDay(day: DayOfWeek) = launch {
        val current = template.value ?: return@launch
        schedule.setScheduledDays(templateId, Weekdays.toggle(current.scheduledDays, day))
    }
    fun addExercise(exerciseId: String) = launch { schedule.addExercise(templateId, exerciseId) }
    fun createAndAdd(name: String, group: String, equipment: String, picked: (String) -> Unit) = launch {
        picked(exercises.createCustom(name, group, equipment))
    }
    fun updateTargets(item: TemplateItem, sets: Int, reps: Int) = launch { schedule.updateTargets(item.id, sets, reps) }
    fun move(item: TemplateItem, delta: Int) = launch { schedule.move(templateId, item.id, delta) }
    fun remove(item: TemplateItem) = launch { schedule.removeItem(item.id) }
    fun delete(onDeleted: () -> Unit) = launch {
        schedule.delete(templateId)
        onDeleted()
    }

    /** Writes run one at a time in the order issued, so fast typing can't store an older value last. */
    private val writes = Mutex()

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { writes.withLock { block() } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplateEditorScreen(templateId: String, onBack: () -> Unit) {
    val viewModel = trophyViewModel(key = "template-$templateId") {
        TemplateEditorViewModel(templateId, it.scheduleRepository, it.exerciseRepository)
    }
    val template by viewModel.template.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val library by viewModel.library.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    // Initialise the editable name once the template has loaded.
    LaunchedEffect(template?.id) {
        if (name == null) template?.let { name = it.name }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Edit workout") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete workout")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    value = name.orEmpty(),
                    onValueChange = {
                        name = it.take(60)
                        viewModel.rename(it.take(60))
                    },
                    label = { Text("Name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Train on", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DayOfWeek.entries.forEach { day ->
                            FilterChip(
                                selected = Weekdays.contains(template?.scheduledDays ?: 0, day),
                                onClick = { viewModel.toggleDay(day) },
                                label = { Text(day.getDisplayName(TextStyle.SHORT, Locale.getDefault())) },
                            )
                        }
                    }
                }
            }
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                TemplateItemCard(
                    item = item,
                    canMoveUp = index > 0,
                    canMoveDown = index < items.lastIndex,
                    onTargets = { sets, reps -> viewModel.updateTargets(item, sets, reps) },
                    onMove = { viewModel.move(item, it) },
                    onRemove = { viewModel.remove(item) },
                )
            }
            item {
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text("Add exercise")
                }
            }
        }
    }

    if (picking) {
        ExercisePickerDialog(
            exercises = library,
            onPick = {
                picking = false
                viewModel.addExercise(it)
            },
            onCreateCustom = viewModel::createAndAdd,
            onDismiss = { picking = false },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this workout?") },
            text = { Text("It is removed from your schedule. Past sessions are kept.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete(onBack)
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun TemplateItemCard(
    item: TemplateItem,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onTargets: (Int, Int) -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.exerciseName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { onMove(-1) }, enabled = canMoveUp) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up")
                }
                IconButton(onClick = { onMove(1) }, enabled = canMoveDown) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down")
                }
                IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, contentDescription = "Remove") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Stepper("Sets", item.targetSets) { onTargets(it, item.targetReps) }
                Stepper("Reps", item.targetReps) { onTargets(item.targetSets, it) }
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        IconButton(onClick = { onChange(value - 1) }, enabled = value > 1) {
            Icon(Icons.Filled.Remove, contentDescription = "Fewer $label")
        }
        Text(value.toString(), style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { onChange(value + 1) }) { Icon(Icons.Filled.Add, contentDescription = "More $label") }
    }
}

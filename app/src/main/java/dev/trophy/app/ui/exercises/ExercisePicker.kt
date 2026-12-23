package dev.trophy.app.ui.exercises

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.trophy.app.data.ExerciseCatalog
import dev.trophy.app.data.db.ExerciseEntity

/** Filters exercises by a search text and an optional muscle group. */
fun filterExercises(all: List<ExerciseEntity>, query: String, muscleGroup: String?): List<ExerciseEntity> {
    val q = query.trim()
    return all.filter {
        (muscleGroup == null || it.muscleGroup == muscleGroup) &&
            (q.isEmpty() || it.name.contains(q, ignoreCase = true))
    }
}

/**
 * Full-screen exercise chooser: search, filter by muscle group, or create a custom exercise.
 * [onCreateCustom] returns the new exercise's id, which is then picked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisePickerDialog(
    exercises: List<ExerciseEntity>,
    onPick: (String) -> Unit,
    onCreateCustom: (name: String, muscleGroup: String, equipment: String, picked: (String) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val shown = remember(exercises, query, group) { filterExercises(exercises, query, group) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Choose exercise") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Close") }
                    },
                    actions = {
                        TextButton(onClick = { creating = true }) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Text("Custom")
                        }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    placeholder = { Text("Search") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 8.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                ) {
                    items(ExerciseCatalog.muscleGroups) { g ->
                        FilterChip(
                            selected = group == g,
                            onClick = { group = if (group == g) null else g },
                            label = { Text(g) },
                        )
                    }
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    if (shown.isEmpty()) {
                        item {
                            ListItem(
                                headlineContent = { Text("No matches") },
                                supportingContent = { Text("Tap Custom to create “${query.trim()}”.") },
                            )
                        }
                    }
                    items(shown, key = { it.id }) { exercise ->
                        ListItem(
                            headlineContent = { Text(exercise.name) },
                            supportingContent = { Text(exerciseSubtitle(exercise)) },
                            modifier = Modifier.clickable { onPick(exercise.id) },
                        )
                    }
                }
            }
        }
    }

    if (creating) {
        CustomExerciseDialog(
            initialName = query.trim(),
            onCreate = { name, g, equipment ->
                creating = false
                onCreateCustom(name, g, equipment, onPick)
            },
            onDismiss = { creating = false },
        )
    }
}

fun exerciseSubtitle(exercise: ExerciseEntity): String = buildString {
    append(exercise.muscleGroup).append(" · ").append(exercise.equipment)
    if (exercise.isCustom) append(" · Custom")
}

@Composable
fun CustomExerciseDialog(
    initialName: String,
    onCreate: (name: String, muscleGroup: String, equipment: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var group by rememberSaveable { mutableStateOf(ExerciseCatalog.muscleGroups.first()) }
    var equipment by rememberSaveable { mutableStateOf(ExerciseCatalog.equipment.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New custom exercise") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                Text("Muscle group", style = MaterialTheme.typography.labelLarge)
                ChipChoice(ExerciseCatalog.muscleGroups, group) { group = it }
                Text("Equipment", style = MaterialTheme.typography.labelLarge)
                ChipChoice(ExerciseCatalog.equipment, equipment) { equipment = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name, group, equipment) }, enabled = name.isNotBlank()) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ChipChoice(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(option) })
        }
    }
}

package dev.trophy.app.ui.workout

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.trophy.app.timer.RestState
import dev.trophy.app.timer.restLabel
import dev.trophy.app.ui.common.Format
import dev.trophy.app.ui.common.LocalWeightUnit
import dev.trophy.app.ui.common.trophyViewModel
import dev.trophy.app.ui.exercises.ExercisePickerDialog
import dev.trophy.app.ui.theme.Gold
import dev.trophy.shared.RecordKind
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveWorkoutScreen(
    sessionId: String,
    onBack: () -> Unit,
    onFinished: () -> Unit,
    onOpenExercise: (String) -> Unit,
) {
    val viewModel = trophyViewModel(key = "workout-$sessionId") {
        ActiveWorkoutViewModel(
            sessionId,
            it.workoutRepository,
            it.exerciseRepository,
            it.syncScheduler,
            it.restTimer,
            it.appPreferences,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val done by viewModel.done.collectAsStateWithLifecycle()
    val rest by viewModel.rest.collectAsStateWithLifecycle()
    val onTick = rememberSetTicker(viewModel::toggleDone)
    val library by viewModel.library.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    var confirmFinish by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    // Leave if the session was discarded or finished elsewhere.
    LaunchedEffect(state.loaded, state.session) {
        val session = state.session
        if (state.loaded && (session == null || session.deleted || session.finishedAt != null)) onFinished()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.session?.name ?: "Workout") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    TextButton(onClick = { confirmFinish = true }) { Text("Finish") }
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Discard workout") },
                            onClick = {
                                menuOpen = false
                                confirmDiscard = true
                            },
                        )
                    }
                },
            )
        },
        bottomBar = {
            rest?.let { RestBar(it, onAdjust = viewModel::adjustRest, onSkip = viewModel::skipRest, onElapsed = viewModel::restElapsed) }
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.blocks, key = { it.exerciseId }) { block ->
                ExerciseCard(
                    block = block,
                    onOpenExercise = { onOpenExercise(block.exerciseId) },
                    done = done,
                    onUpdate = viewModel::updateSet,
                    onTick = onTick,
                    onAddSet = { viewModel.addSet(block.exerciseId) },
                    onRemoveSet = viewModel::removeSet,
                    onRemoveExercise = { viewModel.removeExercise(block.exerciseId) },
                )
            }
            item {
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text("Add exercise")
                }
            }
            item {
                Button(onClick = { confirmFinish = true }, modifier = Modifier.fillMaxWidth()) { Text("Finish workout") }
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
    if (confirmFinish) {
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("Finish workout?") },
            text = { Text("Sets without reps are left out. A workout with nothing logged is discarded.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmFinish = false
                    viewModel.finish { onFinished() }
                }) { Text("Finish") }
            },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Keep going") } },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard workout?") },
            text = { Text("Everything logged in this workout is deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    viewModel.discard(onFinished)
                }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ExerciseCard(
    block: ExerciseBlock,
    onOpenExercise: () -> Unit,
    done: Set<String>,
    onUpdate: (String, Double, Int) -> Unit,
    onTick: (String) -> Unit,
    onAddSet: () -> Unit,
    onRemoveSet: (String) -> Unit,
    onRemoveExercise: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    block.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f).clickable(onClick = onOpenExercise),
                )
                IconButton(onClick = onRemoveExercise) { Icon(Icons.Filled.Close, contentDescription = "Remove exercise") }
            }
            ComparisonSummary(block)
            // Keyed by unit: saved field text is restored by position, not by its inputs, so without this
            // "80" typed in kg could come back under an "lb" label after switching units.
            key(LocalWeightUnit.current) {
                block.sets.forEach { line ->
                    SetRow(
                        line,
                        done = line.row.id in done,
                        onUpdate = onUpdate,
                        onTick = { onTick(line.row.id) },
                        onRemove = { onRemoveSet(line.row.id) },
                    )
                }
            }
            TextButton(onClick = onAddSet) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("Add set")
            }
        }
    }
}

@Composable
private fun ComparisonSummary(block: ExerciseBlock) {
    val context = block.context ?: return
    val unit = LocalWeightUnit.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodySmall
    if (context.lastSets.isEmpty()) {
        Text("First time doing this one. Every set is a PR!", style = style, color = muted)
        return
    }
    Text(
        "Last time: " + context.lastSets.joinToString(", ") { Format.set(it.weightKg, it.reps, unit) },
        style = style,
        color = muted,
    )
    val records = context.records
    Text(
        "PR: ${Format.weightWithUnit(records.heaviestKg, unit)} heaviest · e1RM ${Format.weightWithUnit(records.bestE1rmKg, unit)}",
        style = style,
        color = muted,
    )
    if (block.volumeKg > 0) {
        val diff = block.volumeKg - block.lastVolumeKg
        val sign = if (diff >= 0) "+" else "−"
        Text(
            "Volume ${Format.volume(block.volumeKg, unit)} ($sign${Format.volume(kotlin.math.abs(diff), unit)} vs last time)",
            style = style,
            color = if (diff >= 0) MaterialTheme.colorScheme.tertiary else muted,
        )
    }
}

@Composable
private fun SetRow(
    line: SetLine,
    done: Boolean,
    onUpdate: (String, Double, Int) -> Unit,
    onTick: () -> Unit,
    onRemove: () -> Unit,
) {
    val row = line.row
    val unit = LocalWeightUnit.current
    var weightText by rememberSaveable(row.id, unit) { mutableStateOf(Format.weightInput(row.weightKg, unit)) }
    // The exact kg behind the text, so a converted lb value that was not retyped is saved unchanged
    // (176.4 lb read back would otherwise become 80.01 kg and look like a new record).
    var weightKg by rememberSaveable(row.id, unit) { mutableStateOf(row.weightKg) }
    var repsText by rememberSaveable(row.id) { mutableStateOf(if (row.reps > 0) row.reps.toString() else "") }

    fun commit() {
        onUpdate(row.id, weightKg, repsText.toIntOrNull() ?: 0)
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${line.number}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(20.dp))
        OutlinedTextField(
            value = weightText,
            onValueChange = { text ->
                weightText = text.filter { it.isDigit() || it == '.' || it == ',' }.take(6)
                weightKg = Format.parseWeight(weightText, unit) ?: 0.0
                commit()
            },
            label = { Text(unit.label) },
            placeholder = line.lastTime?.let { { Text(Format.weightInput(it.weightKg, unit)) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = repsText,
            onValueChange = { text ->
                repsText = text.filter(Char::isDigit).take(3)
                commit()
            },
            label = { Text("reps") },
            placeholder = line.lastTime?.let { { Text(it.reps.toString()) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        val last = line.lastTime
        if (line.newRecords.isNotEmpty()) {
            Icon(
                Icons.Filled.EmojiEvents,
                contentDescription = recordDescription(line.newRecords),
                tint = Gold,
                modifier = Modifier.size(28.dp),
            )
        } else if (last != null && weightText.isEmpty() && repsText.isEmpty()) {
            TextButton(onClick = {
                weightText = Format.weightInput(last.weightKg, unit)
                weightKg = last.weightKg
                repsText = last.reps.toString()
                commit()
            }) { Text("Same") }
        } else {
            Spacer(Modifier.size(28.dp))
        }
        IconButton(
            onClick = onTick,
            colors = if (done) {
                IconButtonDefaults.filledIconButtonColors()
            } else {
                IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            },
        ) {
            Icon(
                Icons.Filled.Check,
                contentDescription = if (done) "Set ${line.number} done" else "Mark set ${line.number} done and start rest",
            )
        }
        IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, contentDescription = "Remove set ${line.number}") }
    }
}

private fun recordDescription(kinds: Set<RecordKind>): String = "New record: " + kinds.joinToString {
    when (it) {
        RecordKind.HEAVIEST -> "heaviest weight"
        RecordKind.E1RM -> "estimated one-rep max"
        RecordKind.VOLUME -> "set volume"
    }
}

/**
 * Ticks a set; the first time, also asks for notification access (Android 13+) so the
 * "rest over" alert can show when the app is in the background.
 */
@Composable
private fun rememberSetTicker(toggle: (String) -> Unit): (String) -> Unit {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var asked by rememberSaveable { mutableStateOf(false) }
    return { setId ->
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission && !asked) {
            asked = true
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        toggle(setId)
    }
}

/** Bottom bar with the rest countdown and controls; shown only while resting. */
@Composable
private fun RestBar(rest: RestState, onAdjust: (Int) -> Unit, onSkip: () -> Unit, onElapsed: (Long) -> Unit) {
    val now by produceState(System.currentTimeMillis(), rest) {
        while (true) {
            value = System.currentTimeMillis()
            delay(250)
        }
    }
    val remaining = rest.remainingMillis(now)
    LaunchedEffect(remaining == 0L) { if (remaining == 0L) onElapsed(rest.endsAt) }

    Surface(color = MaterialTheme.colorScheme.secondaryContainer, tonalElevation = 3.dp) {
        Column(Modifier.navigationBarsPadding()) {
            LinearProgressIndicator(
                progress = { (remaining.toFloat() / rest.totalMillis).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Rest", style = MaterialTheme.typography.labelMedium)
                    Text(
                        restLabel(remaining),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                TextButton(onClick = { onAdjust(-15) }) { Text("−15 s") }
                TextButton(onClick = { onAdjust(15) }) { Text("+15 s") }
                TextButton(onClick = onSkip) { Text("Skip") }
            }
        }
    }
}

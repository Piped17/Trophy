package dev.trophy.app.ui.schedule

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.trophy.app.data.ScheduleRepository
import dev.trophy.app.data.Weekdays
import dev.trophy.app.ui.common.EmptyState
import dev.trophy.app.ui.common.ListCard
import dev.trophy.app.ui.common.trophyViewModel
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ScheduleViewModel(private val schedule: ScheduleRepository) : ViewModel() {
    val templates = schedule.observeTemplates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun create(onCreated: (String) -> Unit) {
        viewModelScope.launch { onCreated(schedule.createTemplate("New workout")) }
    }
}

fun weekdayLabel(mask: Int): String {
    val days = Weekdays.days(mask)
    return if (days.isEmpty()) "Not scheduled" else days.joinToString(", ") {
        it.getDisplayName(TextStyle.SHORT, Locale.getDefault())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(onOpenTemplate: (String) -> Unit) {
    val viewModel = trophyViewModel { ScheduleViewModel(it.scheduleRepository) }
    val templates by viewModel.templates.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Schedule") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.create(onOpenTemplate) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New workout") },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            if (templates.isEmpty()) {
                item {
                    EmptyState(
                        "No workouts planned",
                        "Create a workout like “Push day”, add exercises, and pick the days you train it.",
                    )
                }
            }
            items(templates, key = { it.id }) { template ->
                ListCard(
                    headlineContent = { Text(template.name, style = MaterialTheme.typography.titleMedium) },
                    supportingContent = { Text(weekdayLabel(template.scheduledDays)) },
                    onClick = { onOpenTemplate(template.id) },
                )
            }
        }
    }
}

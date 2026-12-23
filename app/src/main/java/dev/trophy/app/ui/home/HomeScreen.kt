package dev.trophy.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.trophy.app.data.ProfileRepository
import dev.trophy.app.data.ScheduleRepository
import dev.trophy.app.data.Weekdays
import dev.trophy.app.data.WorkoutRepository
import dev.trophy.app.data.db.SessionEntity
import dev.trophy.app.data.db.SessionSummary
import dev.trophy.app.data.db.TemplateEntity
import dev.trophy.app.ui.common.EmptyState
import dev.trophy.app.ui.common.Format
import dev.trophy.app.ui.common.LocalWeightUnit
import dev.trophy.app.ui.common.ListCard
import dev.trophy.app.ui.common.SectionHeader
import dev.trophy.app.ui.common.trophyViewModel
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeState(
    val nickname: String = "",
    val active: SessionEntity? = null,
    val today: List<TemplateEntity> = emptyList(),
    val other: List<TemplateEntity> = emptyList(),
    val recent: List<SessionSummary> = emptyList(),
)

class HomeViewModel(
    profiles: ProfileRepository,
    schedule: ScheduleRepository,
    private val workouts: WorkoutRepository,
    today: () -> LocalDate = LocalDate::now,
) : ViewModel() {
    val state = combine(
        profiles.observe(),
        workouts.observeActive(),
        schedule.observeTemplates(),
        workouts.observeHistory(limit = 3),
    ) { profile, active, templates, recent ->
        val (forToday, other) = templates.partition { Weekdays.contains(it.scheduledDays, today().dayOfWeek) }
        HomeState(profile?.nickname.orEmpty(), active, forToday, other, recent)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    fun start(templateId: String?, onStarted: (String) -> Unit) {
        viewModelScope.launch { onStarted(workouts.startWorkout(templateId)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onOpenWorkout: (String) -> Unit, onOpenSession: (String) -> Unit) {
    val viewModel = trophyViewModel {
        HomeViewModel(it.profileRepository, it.scheduleRepository, it.workoutRepository)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    val unit = LocalWeightUnit.current
    Scaffold(topBar = { TopAppBar(title = { Text(if (state.nickname.isEmpty()) "Today" else "Hi, ${state.nickname}") }) }) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            val active = state.active
            if (active != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth().padding(16.dp).clickable { onOpenWorkout(active.id) },
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Workout in progress", style = MaterialTheme.typography.labelLarge)
                            Text(active.name, style = MaterialTheme.typography.titleLarge)
                            Text("Started ${Format.dateTime(active.startedAt)} · tap to resume")
                        }
                    }
                }
            } else {
                item { SectionHeader("Scheduled today") }
                if (state.today.isEmpty()) {
                    item {
                        Text(
                            "Nothing scheduled today. Pick any workout below or start an empty one.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                items(state.today, key = { "today-${it.id}" }) { template ->
                    TemplateCard(template, highlighted = true) { viewModel.start(template.id, onOpenWorkout) }
                }
                item {
                    Button(
                        onClick = { viewModel.start(null, onOpenWorkout) },
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    ) { Text("Start empty workout") }
                }
                if (state.other.isNotEmpty()) {
                    item { SectionHeader("Other workouts") }
                    items(state.other, key = { "other-${it.id}" }) { template ->
                        TemplateCard(template, highlighted = false) { viewModel.start(template.id, onOpenWorkout) }
                    }
                }
            }
            item { SectionHeader("Recent") }
            if (state.recent.isEmpty()) {
                item { EmptyState("No workouts yet", "Finished workouts show up here.") }
            }
            items(state.recent, key = { "recent-${it.id}" }) { session ->
                ListCard(
                    headlineContent = { Text(session.name) },
                    supportingContent = {
                        Text("${Format.date(session.startedAt)} · ${session.setCount} sets · ${Format.volume(session.volumeKg, unit)}")
                    },
                    onClick = { onOpenSession(session.id) },
                )
            }
        }
    }
}

@Composable
private fun TemplateCard(template: TemplateEntity, highlighted: Boolean, onStart: () -> Unit) {
    val days = Weekdays.days(template.scheduledDays)
    ListCard(
        highlighted = highlighted,
        headlineContent = { Text(template.name, style = MaterialTheme.typography.titleMedium) },
        supportingContent = if (days.isEmpty()) null else {
            { Text(days.joinToString(" ") { it.name.take(3).lowercase().replaceFirstChar(Char::uppercase) }) }
        },
        trailingContent = {
            OutlinedButton(onClick = onStart) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text("Start")
            }
        },
    )
}

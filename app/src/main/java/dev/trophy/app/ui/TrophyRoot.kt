package dev.trophy.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.trophy.app.data.AppPreferences
import dev.trophy.app.data.ProfileRepository
import dev.trophy.app.sync.SyncSettingsStore
import dev.trophy.app.ui.common.trophyViewModel
import dev.trophy.app.ui.exercises.ExerciseDetailScreen
import dev.trophy.app.ui.exercises.ExercisesScreen
import dev.trophy.app.ui.history.HistoryScreen
import dev.trophy.app.ui.history.SessionDetailScreen
import dev.trophy.app.ui.home.HomeScreen
import dev.trophy.app.ui.onboarding.AccountStep
import dev.trophy.app.ui.onboarding.NicknameStep
import dev.trophy.app.ui.schedule.ScheduleScreen
import dev.trophy.app.ui.schedule.TemplateEditorScreen
import dev.trophy.app.ui.settings.SettingsScreen
import dev.trophy.app.ui.workout.ActiveWorkoutScreen
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal enum class RootState { Loading, NeedsNickname, NeedsAccount, Ready }

/** First run: nickname, then the optional account step, unless already signed in or skipped. */
internal fun rootState(hasProfile: Boolean, onboardingDone: Boolean, signedIn: Boolean): RootState = when {
    !hasProfile -> RootState.NeedsNickname
    !onboardingDone && !signedIn -> RootState.NeedsAccount
    else -> RootState.Ready
}

class RootViewModel(
    private val profiles: ProfileRepository,
    settings: SyncSettingsStore,
    preferences: AppPreferences,
) : ViewModel() {
    internal val state = combine(profiles.observe(), preferences.settings, settings.settings) { profile, app, sync ->
        rootState(hasProfile = profile != null, onboardingDone = app.onboardingDone, signedIn = sync.signedIn)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RootState.Loading)

    fun saveNickname(nickname: String) {
        viewModelScope.launch { profiles.setNickname(nickname) }
    }
}

@Composable
fun TrophyRoot() {
    val viewModel = trophyViewModel { RootViewModel(it.profileRepository, it.syncSettings, it.appPreferences) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (state) {
        RootState.Loading -> Box(Modifier.fillMaxSize())
        RootState.NeedsNickname -> NicknameStep(onDone = viewModel::saveNickname)
        RootState.NeedsAccount -> AccountStep()
        RootState.Ready -> TrophyNavigation()
    }
}

object Routes {
    const val HOME = "home"
    const val SCHEDULE = "schedule"
    const val HISTORY = "history"
    const val EXERCISES = "exercises"
    const val SETTINGS = "settings"
    const val TEMPLATE = "template/{id}"
    const val WORKOUT = "workout/{id}"
    const val SESSION = "session/{id}"
    const val EXERCISE = "exercise/{id}"

    fun template(id: String) = "template/$id"
    fun workout(id: String) = "workout/$id"
    fun session(id: String) = "session/$id"
    fun exercise(id: String) = "exercise/$id"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "Today", Icons.Filled.Today),
    Tab(Routes.SCHEDULE, "Schedule", Icons.Filled.CalendarMonth),
    Tab(Routes.HISTORY, "History", Icons.Filled.History),
    Tab(Routes.EXERCISES, "Exercises", Icons.AutoMirrored.Filled.List),
    Tab(Routes.SETTINGS, "Settings", Icons.Filled.Settings),
)

@Composable
private fun TrophyNavigation() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showTabs = tabs.any { it.route == currentRoute }

    Scaffold(
        bottomBar = {
            if (showTabs) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = { nav.navigateToTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.padding(bottom = padding.calculateBottomPadding())) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenWorkout = { nav.navigate(Routes.workout(it)) },
                    onOpenSession = { nav.navigate(Routes.session(it)) },
                )
            }
            composable(Routes.SCHEDULE) {
                ScheduleScreen(onOpenTemplate = { nav.navigate(Routes.template(it)) })
            }
            composable(Routes.HISTORY) {
                HistoryScreen(onOpenSession = { nav.navigate(Routes.session(it)) })
            }
            composable(Routes.EXERCISES) {
                ExercisesScreen(onOpenExercise = { nav.navigate(Routes.exercise(it)) })
            }
            composable(Routes.SETTINGS) { SettingsScreen() }
            composable(Routes.TEMPLATE, arguments = idArgument) { entry ->
                TemplateEditorScreen(templateId = entry.id(), onBack = nav::popBackStack)
            }
            composable(Routes.WORKOUT, arguments = idArgument) { entry ->
                ActiveWorkoutScreen(
                    sessionId = entry.id(),
                    onBack = nav::popBackStack,
                    onFinished = { nav.popBackStack(Routes.HOME, inclusive = false) },
                    onOpenExercise = { nav.navigate(Routes.exercise(it)) },
                )
            }
            composable(Routes.SESSION, arguments = idArgument) { entry ->
                SessionDetailScreen(
                    sessionId = entry.id(),
                    onBack = nav::popBackStack,
                    onOpenExercise = { nav.navigate(Routes.exercise(it)) },
                )
            }
            composable(Routes.EXERCISE, arguments = idArgument) { entry ->
                ExerciseDetailScreen(exerciseId = entry.id(), onBack = nav::popBackStack)
            }
        }
    }
}

private val idArgument = listOf(navArgument("id") { type = NavType.StringType })

private fun androidx.navigation.NavBackStackEntry.id(): String =
    requireNotNull(arguments?.getString("id")) { "Missing id argument" }

private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

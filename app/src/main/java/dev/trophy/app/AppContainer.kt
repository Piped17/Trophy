package dev.trophy.app

import android.content.Context
import dev.trophy.app.data.Clock
import dev.trophy.app.data.DataStoreOnboardingStore
import dev.trophy.app.data.ExerciseRepository
import dev.trophy.app.data.IdGenerator
import dev.trophy.app.data.ProfileRepository
import dev.trophy.app.data.ScheduleRepository
import dev.trophy.app.data.WorkoutRepository
import dev.trophy.app.data.db.TrophyDatabase
import dev.trophy.app.sync.DataStoreSyncSettingsStore
import dev.trophy.app.sync.SyncRepository
import dev.trophy.app.sync.SyncScheduler
import dev.trophy.app.sync.TrophyApi

/** Manual dependency wiring: one instance of each service for the whole app. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val clock = Clock.System
    private val ids = IdGenerator.Uuid

    val database: TrophyDatabase = TrophyDatabase.create(appContext)
    val profileRepository = ProfileRepository(database.profileDao(), clock)
    val exerciseRepository = ExerciseRepository(database.exerciseDao(), clock, ids)
    val scheduleRepository = ScheduleRepository(database, clock, ids)
    val workoutRepository = WorkoutRepository(database, clock, ids)
    val syncSettings = DataStoreSyncSettingsStore(appContext)
    val onboardingStore = DataStoreOnboardingStore(appContext)
    val syncRepository = SyncRepository(
        db = database,
        profile = profileRepository,
        settings = syncSettings,
        api = TrophyApi(TrophyApi.createClient()),
        clock = clock,
    )
    val syncScheduler = SyncScheduler(appContext)

    fun readLibraryJson(): String =
        appContext.assets.open("exercises.json").bufferedReader().use { it.readText() }
}

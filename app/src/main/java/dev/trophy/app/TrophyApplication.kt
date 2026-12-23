package dev.trophy.app

import android.app.Application
import android.util.Log
import dev.trophy.app.timer.RestNotifications
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TrophyApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            CoroutineExceptionHandler { _, e -> Log.e(TAG, "Background task failed", e) },
    )

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        RestNotifications.createChannels(this)
        appScope.launch { container.exerciseRepository.seedLibrary(container.readLibraryJson()) }
        container.syncScheduler.schedulePeriodic()
    }

    private companion object {
        const val TAG = "Trophy"
    }
}

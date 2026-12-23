package dev.trophy.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Remembers that the first-run flow (nickname, then the optional account step) is finished. */
interface OnboardingStore {
    val done: Flow<Boolean>
    suspend fun markDone()
}

private val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(name = "app")

class DataStoreOnboardingStore(context: Context) : OnboardingStore {
    private val store = context.applicationContext.appDataStore

    override val done: Flow<Boolean> = store.data.map { it[ONBOARDING_DONE] ?: false }

    override suspend fun markDone() {
        store.edit { it[ONBOARDING_DONE] = true }
    }

    private companion object {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    }
}

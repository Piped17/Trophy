package dev.trophy.app.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class SyncSettings(
    val serverUrl: String,
    val token: String?,
    /** Rows changed after this time (epoch millis) have not been pushed yet. */
    val lastSyncedAt: Long,
) {
    val signedIn: Boolean get() = token != null

    companion object {
        const val DEFAULT_SERVER_URL = "http://10.0.2.2:8080"
        const val NEVER_SYNCED = -1L
    }
}

/** Sync configuration and the auth token, kept in app-private DataStore (not in Room). */
interface SyncSettingsStore {
    val settings: Flow<SyncSettings>
    suspend fun current(): SyncSettings = settings.first()
    suspend fun setServerUrl(url: String)
    suspend fun signIn(token: String)
    suspend fun signOut()
    suspend fun markSynced(until: Long)
}

private val Context.syncDataStore: DataStore<Preferences> by preferencesDataStore(name = "sync")

class DataStoreSyncSettingsStore(context: Context) : SyncSettingsStore {
    private val store = context.applicationContext.syncDataStore

    override val settings: Flow<SyncSettings> = store.data.map { prefs ->
        SyncSettings(
            serverUrl = prefs[SERVER_URL] ?: SyncSettings.DEFAULT_SERVER_URL,
            token = prefs[TOKEN],
            lastSyncedAt = prefs[LAST_SYNCED_AT] ?: SyncSettings.NEVER_SYNCED,
        )
    }

    override suspend fun setServerUrl(url: String) {
        store.edit {
            it[SERVER_URL] = url
            // A different server has none of our data yet; sign out and resend everything.
            it.remove(TOKEN)
            it[LAST_SYNCED_AT] = SyncSettings.NEVER_SYNCED
        }
    }

    override suspend fun signIn(token: String) {
        store.edit {
            it[TOKEN] = token
            // The account may be new or different: push the full history.
            it[LAST_SYNCED_AT] = SyncSettings.NEVER_SYNCED
        }
    }

    override suspend fun signOut() {
        store.edit { it.remove(TOKEN) }
    }

    override suspend fun markSynced(until: Long) {
        store.edit { it[LAST_SYNCED_AT] = until }
    }

    private companion object {
        val SERVER_URL = stringPreferencesKey("server_url")
        val TOKEN = stringPreferencesKey("token")
        val LAST_SYNCED_AT = longPreferencesKey("last_synced_at")
    }
}

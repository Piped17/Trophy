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
    /** Highest change number already pushed; rows with a higher `changeSeq` are pending. */
    val lastPushedSeq: Long,
    /** Wall-clock time of the last successful sync, for display only. */
    val lastSyncedAt: Long,
) {
    val signedIn: Boolean get() = token != null

    companion object {
        const val DEFAULT_SERVER_URL = "http://10.0.2.2:8080"
        const val NOTHING_PUSHED = 0L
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
    suspend fun markSynced(pushedSeq: Long, at: Long)
}

private val Context.syncDataStore: DataStore<Preferences> by preferencesDataStore(name = "sync")

class DataStoreSyncSettingsStore(context: Context) : SyncSettingsStore {
    private val store = context.applicationContext.syncDataStore

    override val settings: Flow<SyncSettings> = store.data.map { prefs ->
        SyncSettings(
            serverUrl = prefs[SERVER_URL] ?: SyncSettings.DEFAULT_SERVER_URL,
            token = prefs[TOKEN],
            lastPushedSeq = prefs[LAST_PUSHED_SEQ] ?: SyncSettings.NOTHING_PUSHED,
            lastSyncedAt = prefs[LAST_SYNCED_AT] ?: SyncSettings.NEVER_SYNCED,
        )
    }

    override suspend fun setServerUrl(url: String) {
        store.edit {
            it[SERVER_URL] = url
            // A different server has none of our data yet; sign out and resend everything.
            it.remove(TOKEN)
            resetProgress(it)
        }
    }

    override suspend fun signIn(token: String) {
        store.edit {
            it[TOKEN] = token
            // The account may be new or different: push the full history.
            resetProgress(it)
        }
    }

    override suspend fun signOut() {
        store.edit { it.remove(TOKEN) }
    }

    override suspend fun markSynced(pushedSeq: Long, at: Long) {
        store.edit {
            it[LAST_PUSHED_SEQ] = pushedSeq
            it[LAST_SYNCED_AT] = at
        }
    }

    private fun resetProgress(prefs: androidx.datastore.preferences.core.MutablePreferences) {
        prefs[LAST_PUSHED_SEQ] = SyncSettings.NOTHING_PUSHED
        prefs[LAST_SYNCED_AT] = SyncSettings.NEVER_SYNCED
    }

    private companion object {
        val SERVER_URL = stringPreferencesKey("server_url")
        val TOKEN = stringPreferencesKey("token")
        val LAST_PUSHED_SEQ = longPreferencesKey("last_pushed_seq")
        val LAST_SYNCED_AT = longPreferencesKey("last_synced_at")
    }
}

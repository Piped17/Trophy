package dev.trophy.app.sync

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DataStoreSyncSettingsStoreTest {
    private val store = DataStoreSyncSettingsStore(ApplicationProvider.getApplicationContext())

    @Test
    fun `signing in resets sync progress so the new account gets the full history`() = runTest {
        store.signIn("token-a")
        store.markSynced(pushedSeq = 42, at = 1_000)

        store.signIn("token-b")

        val settings = store.current()
        assertEquals("token-b", settings.token)
        assertEquals(SyncSettings.NOTHING_PUSHED, settings.lastPushedSeq)
        assertEquals(SyncSettings.NEVER_SYNCED, settings.lastSyncedAt)
    }

    @Test
    fun `changing server signs out and resets sync progress`() = runTest {
        store.signIn("token-a")
        store.markSynced(pushedSeq = 42, at = 1_000)

        store.setServerUrl("https://trophy.example.com")

        val settings = store.current()
        assertEquals("https://trophy.example.com", settings.serverUrl)
        assertNull(settings.token)
        assertEquals(SyncSettings.NOTHING_PUSHED, settings.lastPushedSeq)
    }
}

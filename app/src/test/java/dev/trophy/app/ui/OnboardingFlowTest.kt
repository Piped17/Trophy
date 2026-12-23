package dev.trophy.app.ui

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.trophy.app.data.DataStoreOnboardingStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingFlowTest {
    @Test
    fun `a new user picks a nickname first`() {
        assertEquals(RootState.NeedsNickname, rootState(hasProfile = false, onboardingDone = false, signedIn = false))
    }

    @Test
    fun `after the nickname comes the account step`() {
        assertEquals(RootState.NeedsAccount, rootState(hasProfile = true, onboardingDone = false, signedIn = false))
    }

    @Test
    fun `signing in or skipping finishes onboarding`() {
        assertEquals(RootState.Ready, rootState(hasProfile = true, onboardingDone = false, signedIn = true))
        assertEquals(RootState.Ready, rootState(hasProfile = true, onboardingDone = true, signedIn = false))
    }

    @Test
    fun `onboarding flag starts unset and is remembered`() = runTest {
        val store = DataStoreOnboardingStore(ApplicationProvider.getApplicationContext())
        assertFalse(store.done.first())

        store.markDone()

        assertTrue(store.done.first())
    }
}

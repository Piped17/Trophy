package dev.trophy.app.ui

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.trophy.app.data.AppSettings
import dev.trophy.app.data.DataStoreAppPreferences
import dev.trophy.app.data.ThemeMode
import dev.trophy.app.data.WeightUnit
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
    fun `preferences default to dark, kg, 90 s rest, onboarding not done`() = runTest {
        val store = DataStoreAppPreferences(ApplicationProvider.getApplicationContext())
        assertEquals(AppSettings(ThemeMode.DARK, WeightUnit.KG, 90, onboardingDone = false), store.current())
    }

    @Test
    fun `preferences are remembered and rest time is clamped`() = runTest {
        val store = DataStoreAppPreferences(ApplicationProvider.getApplicationContext())
        store.markOnboardingDone()
        store.setTheme(ThemeMode.LIGHT)
        store.setUnit(WeightUnit.LB)
        store.setRestSeconds(5)

        val settings = store.settings.first()
        assertTrue(settings.onboardingDone)
        assertEquals(ThemeMode.LIGHT, settings.theme)
        assertEquals(WeightUnit.LB, settings.unit)
        assertEquals(AppSettings.MIN_REST_SECONDS, settings.restSeconds)
        assertFalse(AppSettings().onboardingDone)
    }
}

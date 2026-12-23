package dev.trophy.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { DARK, LIGHT }

/** Weights are always stored in kg; the unit only changes what is shown and typed. */
enum class WeightUnit(val label: String) {
    KG("kg"),
    LB("lb"),
    ;

    fun fromKg(kg: Double): Double = if (this == LB) kg * LB_PER_KG else kg

    fun toKg(value: Double): Double = if (this == LB) value / LB_PER_KG else value

    companion object {
        const val LB_PER_KG = 2.2046226218
    }
}

data class AppSettings(
    val theme: ThemeMode = ThemeMode.DARK,
    val unit: WeightUnit = WeightUnit.KG,
    val restSeconds: Int = DEFAULT_REST_SECONDS,
    /** First-run flow (nickname, then the optional account step) is finished. */
    val onboardingDone: Boolean = false,
) {
    companion object {
        const val DEFAULT_REST_SECONDS = 90
        const val MIN_REST_SECONDS = 15
        const val MAX_REST_SECONDS = 600
    }
}

/** App-wide preferences kept in DataStore. */
interface AppPreferences {
    val settings: Flow<AppSettings>
    suspend fun current(): AppSettings = settings.first()
    suspend fun setTheme(theme: ThemeMode)
    suspend fun setUnit(unit: WeightUnit)
    suspend fun setRestSeconds(seconds: Int)
    suspend fun markOnboardingDone()
}

private val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(name = "app")

class DataStoreAppPreferences(context: Context) : AppPreferences {
    private val store = context.applicationContext.appDataStore

    override val settings: Flow<AppSettings> = store.data.map { prefs ->
        AppSettings(
            theme = enumOrDefault(prefs[THEME], ThemeMode.DARK),
            unit = enumOrDefault(prefs[UNIT], WeightUnit.KG),
            restSeconds = prefs[REST_SECONDS] ?: AppSettings.DEFAULT_REST_SECONDS,
            onboardingDone = prefs[ONBOARDING_DONE] ?: false,
        )
    }

    override suspend fun setTheme(theme: ThemeMode) {
        store.edit { it[THEME] = theme.name }
    }

    override suspend fun setUnit(unit: WeightUnit) {
        store.edit { it[UNIT] = unit.name }
    }

    override suspend fun setRestSeconds(seconds: Int) {
        store.edit {
            it[REST_SECONDS] = seconds.coerceIn(AppSettings.MIN_REST_SECONDS, AppSettings.MAX_REST_SECONDS)
        }
    }

    override suspend fun markOnboardingDone() {
        store.edit { it[ONBOARDING_DONE] = true }
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(name: String?, default: E): E =
        name?.let { stored -> enumValues<E>().firstOrNull { it.name == stored } } ?: default

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val UNIT = stringPreferencesKey("weight_unit")
        val REST_SECONDS = intPreferencesKey("rest_seconds")
        // Same key the earlier onboarding store used, so existing installs keep their flag.
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    }
}

package dev.trophy.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.trophy.app.data.AppPreferences
import dev.trophy.app.data.AppSettings
import dev.trophy.app.data.ProfileRepository
import dev.trophy.app.data.ThemeMode
import dev.trophy.app.data.WeightUnit
import dev.trophy.app.sync.SyncOutcome
import dev.trophy.app.sync.SyncRepository
import dev.trophy.app.sync.SyncSettings
import dev.trophy.app.sync.SyncSettingsStore
import dev.trophy.app.timer.restLabel
import dev.trophy.app.ui.account.AccountForm
import dev.trophy.app.ui.account.signInAndSync
import dev.trophy.app.ui.common.Format
import dev.trophy.app.ui.common.trophyViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Returns an error message, or null if [url] is usable as a server address. */
fun validateServerUrl(url: String): String? {
    val trimmed = url.trim()
    return when {
        !trimmed.startsWith("http://") && !trimmed.startsWith("https://") -> "Must start with http:// or https://"
        trimmed.substringAfter("://").isBlank() -> "Enter a host name"
        else -> null
    }
}

class SettingsViewModel(
    private val profiles: ProfileRepository,
    private val settingsStore: SyncSettingsStore,
    private val sync: SyncRepository,
    private val preferences: AppPreferences,
) : ViewModel() {
    val appSettings = preferences.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setTheme(theme: ThemeMode) {
        viewModelScope.launch { preferences.setTheme(theme) }
    }

    fun setUnit(unit: WeightUnit) {
        viewModelScope.launch { preferences.setUnit(unit) }
    }

    fun setRestSeconds(seconds: Int) {
        viewModelScope.launch { preferences.setRestSeconds(seconds) }
    }

    val profile = profiles.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val settings = settingsStore.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    fun saveNickname(nickname: String) = perform {
        if (nickname.isBlank()) {
            "Nickname can't be empty"
        } else {
            profiles.setNickname(nickname)
            "Nickname saved"
        }
    }

    fun saveServerUrl(url: String) = perform {
        validateServerUrl(url) ?: run {
            sync.changeServer(url.trim().trimEnd('/'))
            "Server saved. Sign in to sync."
        }
    }

    fun register(email: String, password: String) = perform { signInAndSync(sync, email, password, register = true).message }

    fun login(email: String, password: String) = perform { signInAndSync(sync, email, password, register = false).message }

    fun signOut() = perform {
        sync.signOut()
        "Signed out. Your data stays on this phone."
    }

    fun syncNow() = perform {
        when (val outcome = sync.sync()) {
            is SyncOutcome.Synced -> "Synced ${outcome.rows} changes"
            SyncOutcome.NotSignedIn -> "Sign in first"
            SyncOutcome.SessionExpired -> "Your session expired. Sign in again."
            is SyncOutcome.Failed -> outcome.message
        }
    }

    /** Runs one action at a time and shows its result message. */
    private fun perform(action: suspend () -> String) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                _message.value = action()
            } finally {
                _busy.value = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val viewModel = trophyViewModel { SettingsViewModel(it.profileRepository, it.syncSettings, it.syncRepository, it.appPreferences) }
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    var nickname by rememberSaveable { mutableStateOf<String?>(null) }
    var serverUrl by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(profile?.nickname) { if (nickname == null) profile?.let { nickname = it.nickname } }
    LaunchedEffect(settings?.serverUrl) { if (serverUrl == null) settings?.let { serverUrl = it.serverUrl } }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsSection("Profile") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nickname.orEmpty(),
                        onValueChange = { nickname = it.take(40) },
                        label = { Text("Nickname") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { viewModel.saveNickname(nickname.orEmpty()) }, enabled = !busy) { Text("Save") }
                }
            }

            appSettings?.let { app ->
                SettingsSection("Appearance") {
                    ChoiceRow(
                        options = listOf(ThemeMode.DARK to "Dark", ThemeMode.LIGHT to "Light"),
                        selected = app.theme,
                        onSelect = viewModel::setTheme,
                    )
                }
                SettingsSection("Weight unit") {
                    ChoiceRow(
                        options = WeightUnit.entries.map { it to it.label },
                        selected = app.unit,
                        onSelect = viewModel::setUnit,
                    )
                    HelpText("Weights are stored in kg, so you can switch at any time without losing precision.")
                }
                SettingsSection("Rest timer") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.setRestSeconds(app.restSeconds - 15) },
                            enabled = app.restSeconds > AppSettings.MIN_REST_SECONDS,
                        ) { Text("−15 s") }
                        Text(restLabel(app.restSeconds * 1000L), style = MaterialTheme.typography.titleLarge)
                        OutlinedButton(
                            onClick = { viewModel.setRestSeconds(app.restSeconds + 15) },
                            enabled = app.restSeconds < AppSettings.MAX_REST_SECONDS,
                        ) { Text("+15 s") }
                    }
                    HelpText("Tap ✓ on a set to start resting. Your phone vibrates and shows a notification when it's time for the next set.")
                }
            }

            SettingsSection("Sync server") {
                HelpText("Sync sends your workouts to your own Trophy server so you can see your stats on the web.")
                HelpText(
                    "On a real phone the address must start with https://. Tailscale is an easy way to get one " +
                        "for a server on your PC: see \"HTTPS with Tailscale\" in the README.",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = serverUrl.orEmpty(),
                        onValueChange = { serverUrl = it },
                        label = { Text("Server address") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { viewModel.saveServerUrl(serverUrl.orEmpty()) },
                        enabled = !busy && serverUrl != settings?.serverUrl,
                    ) { Text("Save") }
                }

                val current = settings
                if (current?.signedIn == true) {
                    SignedInSection(profile?.email, current, busy, onSync = viewModel::syncNow, onSignOut = viewModel::signOut)
                } else {
                    AccountForm(busy = busy, onSignIn = viewModel::login, onRegister = viewModel::register)
                }
            }

            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** A titled group of settings in a rounded box. */
@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun HelpText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SignedInSection(
    email: String?,
    settings: SyncSettings,
    busy: Boolean,
    onSync: () -> Unit,
    onSignOut: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Signed in as ${email ?: "unknown"}")
        HelpText(
            if (settings.lastSyncedAt == SyncSettings.NEVER_SYNCED) "Not synced yet" else "Last synced ${Format.dateTime(settings.lastSyncedAt)}",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onSync, enabled = !busy) { Text(if (busy) "Syncing…" else "Sync now") }
            OutlinedButton(onClick = onSignOut, enabled = !busy) { Text("Sign out") }
        }
        HelpText("Open ${settings.serverUrl} in a browser and sign in with the same account to see your stats.")
    }
}

/** A row of mutually exclusive choices, such as Dark / Light. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ChoiceRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(label) }
        }
    }
}

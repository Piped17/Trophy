package dev.trophy.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.trophy.app.data.ProfileRepository
import dev.trophy.app.sync.AuthOutcome
import dev.trophy.app.sync.SyncOutcome
import dev.trophy.app.sync.SyncRepository
import dev.trophy.app.sync.SyncSettings
import dev.trophy.app.sync.SyncSettingsStore
import dev.trophy.app.ui.common.Format
import dev.trophy.app.ui.common.SectionHeader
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
) : ViewModel() {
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
            settingsStore.setServerUrl(url.trim().trimEnd('/'))
            "Server saved. Sign in to sync."
        }
    }

    fun register(email: String, password: String) = perform { authMessage(sync.register(email, password)) }

    fun login(email: String, password: String) = perform { authMessage(sync.login(email, password)) }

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

    private suspend fun authMessage(outcome: AuthOutcome): String = when (outcome) {
        AuthOutcome.SignedIn -> when (val result = sync.sync()) {
            is SyncOutcome.Synced -> "Signed in and synced ${result.rows} changes"
            is SyncOutcome.Failed -> "Signed in, but sync failed: ${result.message}"
            else -> "Signed in"
        }
        is AuthOutcome.Failed -> outcome.message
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
    val viewModel = trophyViewModel { SettingsViewModel(it.profileRepository, it.syncSettings, it.syncRepository) }
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    var nickname by rememberSaveable { mutableStateOf<String?>(null) }
    var serverUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(profile?.nickname) { if (nickname == null) profile?.let { nickname = it.nickname } }
    LaunchedEffect(settings?.serverUrl) { if (serverUrl == null) settings?.let { serverUrl = it.serverUrl } }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionHeader("Profile")
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = nickname.orEmpty(),
                    onValueChange = { nickname = it.take(40) },
                    label = { Text("Nickname") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { viewModel.saveNickname(nickname.orEmpty()) }, enabled = !busy) { Text("Save") }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            SectionHeader("Sync server")
            Text(
                "Sync sends your workouts to your own Trophy server so you can see your stats on the web.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it.trim() },
                        label = { Text("Email") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password (8+ characters)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val ready = !busy && email.isNotBlank() && password.length >= 8
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.login(email, password) }, enabled = ready) { Text("Sign in") }
                        OutlinedButton(onClick = { viewModel.register(email, password) }, enabled = ready) {
                            Text("Create account")
                        }
                    }
                }
            }

            message?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
private fun SignedInSection(
    email: String?,
    settings: SyncSettings,
    busy: Boolean,
    onSync: () -> Unit,
    onSignOut: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Signed in as ${email ?: "unknown"}")
        Text(
            if (settings.lastSyncedAt == SyncSettings.NEVER_SYNCED) "Not synced yet" else "Last synced ${Format.dateTime(settings.lastSyncedAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onSync, enabled = !busy) { Text(if (busy) "Syncing…" else "Sync now") }
            OutlinedButton(onClick = onSignOut, enabled = !busy) { Text("Sign out") }
        }
        Text(
            "Open ${settings.serverUrl} in a browser and sign in with the same account to see your stats.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

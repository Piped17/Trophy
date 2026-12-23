package dev.trophy.app.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.trophy.app.data.AppPreferences
import dev.trophy.app.sync.SyncRepository
import dev.trophy.app.sync.SyncSettingsStore
import dev.trophy.app.ui.account.AccountForm
import dev.trophy.app.ui.account.signInAndSync
import dev.trophy.app.ui.common.trophyViewModel
import dev.trophy.app.ui.settings.validateServerUrl
import dev.trophy.app.ui.theme.Gold
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Step 1: the nickname. */
@Composable
fun NicknameStep(onDone: (String) -> Unit) {
    var nickname by rememberSaveable { mutableStateOf("") }
    val valid = nickname.isNotBlank()

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = Gold, modifier = Modifier.padding(8.dp))
        Text("Welcome to Trophy", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Plan your workouts, log every set, and beat your last session.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = nickname,
            onValueChange = { nickname = it.take(MAX_NICKNAME) },
            label = { Text("Your nickname") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (valid) onDone(nickname) }),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { onDone(nickname) }, enabled = valid, modifier = Modifier.fillMaxWidth()) {
            Text("Continue")
        }
    }
}

class AccountStepViewModel(
    private val sync: SyncRepository,
    settings: SyncSettingsStore,
    private val preferences: AppPreferences,
) : ViewModel() {
    val savedServerUrl = settings.settings.map { it.serverUrl }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    /** Uses [serverUrl] (saving it if it changed), then signs in or registers and syncs. */
    fun submit(serverUrl: String, email: String, password: String, register: Boolean) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                val urlError = validateServerUrl(serverUrl)
                if (urlError != null) {
                    _message.value = urlError
                    return@launch
                }
                val clean = serverUrl.trim().trimEnd('/')
                if (clean != savedServerUrl.value) sync.changeServer(clean)
                val result = signInAndSync(sync, email, password, register)
                _message.value = result.message
                // Signing in leaves onboarding by itself; marking it done means signing out later
                // doesn't bring this screen back.
                if (result.signedIn) preferences.markOnboardingDone()
            } finally {
                _busy.value = false
            }
        }
    }

    fun skip() {
        viewModelScope.launch { preferences.markOnboardingDone() }
    }
}

/** Step 2: optional sync account. Skipping keeps Trophy fully offline. */
@Composable
fun AccountStep() {
    val viewModel = trophyViewModel { AccountStepViewModel(it.syncRepository, it.syncSettings, it.appPreferences) }
    val savedUrl by viewModel.savedServerUrl.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var serverUrl by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(savedUrl) { if (serverUrl == null) savedUrl?.let { serverUrl = it } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.CloudSync, contentDescription = null, tint = Gold, modifier = Modifier.padding(8.dp))
        Text("Sync your workouts", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Create an account on your Trophy server to back up your workouts and see your stats in a browser. " +
                "You can also skip this and use Trophy offline.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = serverUrl.orEmpty(),
            onValueChange = { serverUrl = it },
            label = { Text("Server address") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        AccountForm(
            busy = busy,
            onSignIn = { email, password -> viewModel.submit(serverUrl.orEmpty(), email, password, register = false) },
            onRegister = { email, password -> viewModel.submit(serverUrl.orEmpty(), email, password, register = true) },
            modifier = Modifier.fillMaxWidth(),
        )
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        TextButton(onClick = viewModel::skip, enabled = !busy) { Text("Skip for now") }
        Text(
            "You can sign in later in Settings.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val MAX_NICKNAME = 40

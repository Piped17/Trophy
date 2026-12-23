package dev.trophy.app.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.trophy.app.sync.AuthOutcome
import dev.trophy.app.sync.SyncOutcome
import dev.trophy.app.sync.SyncRepository

const val MIN_PASSWORD_LENGTH = 8

data class AccountResult(val signedIn: Boolean, val message: String)

/** Signs in (or creates the account), then pushes the phone's history straight away. */
suspend fun signInAndSync(sync: SyncRepository, email: String, password: String, register: Boolean): AccountResult {
    val outcome = if (register) sync.register(email, password) else sync.login(email, password)
    return when (outcome) {
        is AuthOutcome.Failed -> AccountResult(signedIn = false, message = outcome.message)
        AuthOutcome.SignedIn -> AccountResult(
            signedIn = true,
            message = when (val result = sync.sync()) {
                is SyncOutcome.Synced -> "Signed in and synced ${result.rows} changes"
                is SyncOutcome.Failed -> "Signed in, but sync failed: ${result.message}"
                else -> "Signed in"
            },
        )
    }
}

/** Email + password with "Sign in" and "Create account"; used by onboarding and Settings. */
@Composable
fun AccountForm(
    busy: Boolean,
    onSignIn: (email: String, password: String) -> Unit,
    onRegister: (email: String, password: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val ready = !busy && email.isNotBlank() && password.length >= MIN_PASSWORD_LENGTH

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            label = { Text("Password ($MIN_PASSWORD_LENGTH+ characters)") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onRegister(email, password) }, enabled = ready) { Text("Create account") }
            OutlinedButton(onClick = { onSignIn(email, password) }, enabled = ready) { Text("Sign in") }
        }
    }
}

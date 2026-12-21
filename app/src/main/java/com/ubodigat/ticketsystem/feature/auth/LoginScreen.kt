package com.ubodigat.ticketsystem.feature.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.branding.CompanyLogo
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.model.ServerProfile
import com.ubodigat.ticketsystem.core.session.LoginStep
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SignOutReason
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LoginUiState(
    val busy: Boolean = false,
    val step: LoginStep? = null,
    val error: Throwable? = null,
)

@HiltViewModel
class LoginViewModel @Inject constructor(private val session: SessionManager) : ViewModel() {
    private val _state = MutableStateFlow(LoginUiState())
    val state = _state.asStateFlow()

    fun login(username: String, password: String) = run { session.login(username, password) }

    fun submitCode(code: String) {
        val step = _state.value.step as? LoginStep.NeedTotp ?: return
        run { session.submitTotp(step, code) }
    }

    fun back() = _state.update { LoginUiState() }

    fun changeServer() = session.showAddServer()

    private fun run(block: suspend () -> Result<LoginStep>) {
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            block().fold(
                onSuccess = { step -> _state.update { it.copy(busy = false, step = step) } },
                onFailure = { error -> _state.update { it.copy(busy = false, error = error) } },
            )
        }
    }
}

@Composable
fun LoginScreen(profile: ServerProfile, reason: SignOutReason?, viewModel: LoginViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(40.dp))
            // Firmenlogo des Servers (nach der ersten Anmeldung auf dem Geraet gespeichert), sonst das ubodigat-Logo.
            val logoModifier = Modifier.widthIn(max = 280.dp).height(110.dp)
            CompanyLogo(profileId = profile.id, contentDescription = profile.name, modifier = logoModifier) {
                Image(painterResource(R.drawable.ubodigat_logo), contentDescription = stringResource(R.string.app_name), modifier = logoModifier)
            }
            Spacer(Modifier.height(16.dp))
            Text(profile.name, style = MaterialTheme.typography.headlineSmall)
            Text(profile.baseUrl.removePrefix("https://").trimEnd('/'), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            if (reason == SignOutReason.EXPIRED) {
                Text(stringResource(R.string.login_session_expired), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
            }
            Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (val step = state.step) {
                    is LoginStep.NeedTotp -> TotpForm(state.busy, viewModel::submitCode, viewModel::back)
                    LoginStep.PasskeyRequired -> InfoBlock(stringResource(R.string.login_passkey_required), viewModel::back)
                    LoginStep.EnrollmentRequired -> InfoBlock(stringResource(R.string.login_enrollment_required), viewModel::back)
                    else -> {
                        if (step != LoginStep.Done) PasswordForm(state.busy, viewModel::login)
                    }
                }
                state.error?.let { Text(errorMessage(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                TextButton(onClick = viewModel::changeServer, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.login_change_server))
                }
            }
        }
    }
}

@Composable
private fun PasswordForm(busy: Boolean, onLogin: (String, String) -> Unit) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var visible by rememberSaveable { mutableStateOf(false) }
    val submit = { if (username.isNotBlank() && password.isNotEmpty() && !busy) onLogin(username, password) }
    OutlinedTextField(
        value = username,
        onValueChange = { username = it },
        label = { Text(stringResource(R.string.login_username)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
    )
    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text(stringResource(R.string.login_password)) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = stringResource(if (visible) R.string.login_hide_password else R.string.login_show_password),
                )
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
    )
    Button(onClick = submit, enabled = !busy && username.isNotBlank() && password.isNotEmpty(), modifier = Modifier.fillMaxWidth().height(48.dp)) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.login_submit))
    }
}

@Composable
private fun TotpForm(busy: Boolean, onSubmit: (String) -> Unit, onBack: () -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    Text(stringResource(R.string.login_totp_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.login_totp_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(
        value = code,
        onValueChange = { value -> code = value.filter(Char::isDigit).take(6); if (code.length == 6 && !busy) onSubmit(code) },
        label = { Text(stringResource(R.string.login_totp_code)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (code.length == 6) onSubmit(code) }),
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.SmsOtpCode },
    )
    Button(onClick = { onSubmit(code) }, enabled = !busy && code.length == 6, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.login_verify))
    }
    TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
}

@Composable
private fun InfoBlock(text: String, onBack: () -> Unit) {
    Text(text, style = MaterialTheme.typography.bodyMedium)
    TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
}

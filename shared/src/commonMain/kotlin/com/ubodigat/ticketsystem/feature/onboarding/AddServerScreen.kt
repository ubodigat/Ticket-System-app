package com.ubodigat.ticketsystem.feature.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.outlined.GppMaybe
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.shared.resources.*
import com.ubodigat.ticketsystem.platform.rememberLocalNetworkPermission
import com.ubodigat.ticketsystem.platform.rememberSystemSettings
import com.ubodigat.ticketsystem.core.network.toApiError
import kotlinx.coroutines.CancellationException
import com.ubodigat.ticketsystem.core.designsystem.LocalSemanticColors
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.network.ApiClientFactory
import com.ubodigat.ticketsystem.core.network.ProbeResult
import com.ubodigat.ticketsystem.core.session.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddServerUiState(
    val checking: Boolean = false,
    val result: ProbeResult? = null,
)

class AddServerViewModel(
    private val clients: ApiClientFactory,
    private val session: SessionManager,
) : ViewModel() {
    private val _state = MutableStateFlow(AddServerUiState())
    val state = _state.asStateFlow()

    val canCancel get() = session.currentProfile() != null

    fun check(url: String) {
        if (_state.value.checking) return
        _state.update { it.copy(checking = true, result = null) }
        viewModelScope.launch {
            // Der Ladezustand endet in jedem Fall, auch bei unerwarteten Fehlern.
            val result = try {
                clients.probe(url).also { result ->
                    if (result is ProbeResult.Ok) {
                        val name = result.settings.companyName ?: result.settings.portalName ?: hostOf(result.baseUrl)
                        session.addServer(result.baseUrl, name, null)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProbeResult.Failed(e.toApiError())
            }
            _state.update { it.copy(checking = false, result = result) }
        }
    }

    fun cancel() = viewModelScope.launch { session.cancelAddServer() }

    private fun hostOf(url: String) = url.removePrefix("https://").trimEnd('/')
}

/** Server hinzufuegen mit vollstaendiger Zertifikatspruefung; Firmen-CAs muessen dem Betriebssystem vertraut sein. */
@Composable
fun AddServerScreen(viewModel: AddServerViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var url by rememberSaveable { mutableStateOf("") }
    // Eingabe wird beim Tippen nicht umgeschrieben (das verschluckt Zeichen); bereinigt wird beim Verbinden.
    val connect = {
        url = ApiClientFactory.stripScheme(url).replace(" ", "").trimEnd('/')
        viewModel.check(url)
    }
    val systemSettings = rememberSystemSettings()
    var showPermissionRationale by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    // Android 17+: Server im lokalen Netz brauchen eine Laufzeitberechtigung; iOS fragt selbst beim ersten Zugriff.
    val localNetwork = rememberLocalNetworkPermission { granted ->
        permissionDenied = !granted
        if (granted) connect()
    }
    val requestConnect: () -> Unit = {
        if (localNetwork.isGranted()) {
            permissionDenied = false
            connect()
        } else if (localNetwork.shouldShowRationale()) {
            showPermissionRationale = true
        } else {
            localNetwork.request()
        }
    }
    val hasScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(url)

    if (showPermissionRationale) {
        AlertDialog(
            onDismissRequest = { showPermissionRationale = false },
            title = { Text(stringResource(Res.string.add_server_local_network_title)) },
            text = { Text(stringResource(Res.string.add_server_local_network_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionRationale = false
                    localNetwork.request()
                }) { Text(stringResource(Res.string.action_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionRationale = false }) { Text(stringResource(Res.string.action_cancel)) }
            },
        )
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(32.dp))
            Image(painterResource(Res.drawable.ubodigat_logo), contentDescription = stringResource(Res.string.app_name), modifier = Modifier.widthIn(max = 280.dp).height(110.dp))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(Res.string.add_server_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(Res.string.add_server_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(Res.string.add_server_url)) },
                    // "https://" steht sichtbar davor, solange die Person selbst kein Schema eintippt.
                    prefix = if (hasScheme) null else { { Text("https://", color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                    placeholder = { Text("tickets.example.com") },
                    supportingText = { Text(stringResource(Res.string.add_server_url_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onGo = { if (url.isNotBlank()) requestConnect() }),
                    modifier = Modifier.fillMaxWidth(),
                )

                when (val result = state.result) {
                    ProbeResult.InvalidUrl -> ErrorText(stringResource(Res.string.add_server_invalid_url))
                    ProbeResult.NotTicketSystem -> ErrorText(stringResource(Res.string.add_server_not_ticket_system))
                    is ProbeResult.Failed -> ErrorText(errorMessage(result.error))
                    is ProbeResult.UntrustedCertificate -> CertificateCard(result)
                    else -> Unit
                }
                if (permissionDenied) {
                    ErrorText(stringResource(Res.string.add_server_local_network_denied))
                    TextButton(onClick = systemSettings::openAppSettings) { Text(stringResource(Res.string.add_server_open_settings)) }
                }

                Button(
                    onClick = requestConnect,
                    enabled = url.isNotBlank() && !state.checking,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    if (state.checking) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(Res.string.add_server_connect))
                    }
                }
                if (viewModel.canCancel) {
                    TextButton(onClick = { viewModel.cancel() }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(stringResource(Res.string.action_cancel))
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorText(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun CertificateCard(result: ProbeResult.UntrustedCertificate) {
    Card(colors = CardDefaults.cardColors(containerColor = LocalSemanticColors.current.warning.copy(alpha = 0.12f))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.GppMaybe, contentDescription = null, tint = LocalSemanticColors.current.warning)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(Res.string.cert_untrusted_title), style = MaterialTheme.typography.titleSmall)
            }
            Text(stringResource(Res.string.cert_untrusted_body), style = MaterialTheme.typography.bodySmall)
            Text(result.subject, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(Res.string.cert_fingerprint), style = MaterialTheme.typography.labelMedium)
            Text(result.fingerprint, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
    }
}

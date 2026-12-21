package com.ubodigat.ticketsystem.feature.onboarding

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.BuildConfig
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.network.toApiError
import kotlinx.coroutines.CancellationException
import com.ubodigat.ticketsystem.core.designsystem.LocalSemanticColors
import com.ubodigat.ticketsystem.core.designsystem.errorMessage
import com.ubodigat.ticketsystem.core.network.ApiClientFactory
import com.ubodigat.ticketsystem.core.network.ProbeResult
import com.ubodigat.ticketsystem.core.session.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AddServerUiState(
    val checking: Boolean = false,
    val result: ProbeResult? = null,
)

@HiltViewModel
class AddServerViewModel @Inject constructor(
    private val clients: ApiClientFactory,
    private val session: SessionManager,
) : ViewModel() {
    private val _state = MutableStateFlow(AddServerUiState())
    val state = _state.asStateFlow()

    val canCancel get() = session.currentProfile() != null

    fun check(url: String, pin: String? = null) {
        if (_state.value.checking) return
        _state.update { it.copy(checking = true, result = null) }
        viewModelScope.launch {
            // Der Ladezustand endet in jedem Fall, auch bei unerwarteten Fehlern.
            val result = try {
                clients.probe(url, pin).also { result ->
                    if (result is ProbeResult.Ok) {
                        val name = result.settings.companyName ?: result.settings.portalName ?: hostOf(result.baseUrl)
                        session.addServer(result.baseUrl, name, pin)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) Log.w("TicketNet", "add server failed", e)
                ProbeResult.Failed(e.toApiError())
            }
            _state.update { it.copy(checking = false, result = result) }
        }
    }

    fun cancel() = viewModelScope.launch { session.cancelAddServer() }

    private fun hostOf(url: String) = url.removePrefix("https://").trimEnd('/')
}

/** Plan v2 §6: Server hinzufuegen mit Verbindungstest. Nie "Zertifikat ignorieren" – nur Abgleich und Pin. */
@Composable
fun AddServerScreen(viewModel: AddServerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var url by rememberSaveable { mutableStateOf("") }
    // Eingabe wird beim Tippen nicht umgeschrieben (das verschluckt Zeichen); bereinigt wird beim Verbinden.
    val connect = { pin: String? ->
        url = ApiClientFactory.stripScheme(url).replace(" ", "").trimEnd('/')
        viewModel.check(url, pin)
    }
    val context = LocalContext.current
    var requestedPin by remember { mutableStateOf<String?>(null) }
    var showPermissionRationale by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    val localNetworkPermission = "android.permission.ACCESS_LOCAL_NETWORK"
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) connect(requestedPin)
    }
    val requestConnect: (String?) -> Unit = { pin ->
        requestedPin = pin
        if (Build.VERSION.SDK_INT < 37 ||
            ContextCompat.checkSelfPermission(context, localNetworkPermission) == PackageManager.PERMISSION_GRANTED
        ) {
            permissionDenied = false
            connect(pin)
        } else if ((context as? Activity)?.shouldShowRequestPermissionRationale(localNetworkPermission) == true) {
            showPermissionRationale = true
        } else {
            permissionLauncher.launch(localNetworkPermission)
        }
    }
    val hasScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(url)
    var confirmed by rememberSaveable { mutableStateOf(false) }

    if (showPermissionRationale) {
        AlertDialog(
            onDismissRequest = { showPermissionRationale = false },
            title = { Text(stringResource(R.string.add_server_local_network_title)) },
            text = { Text(stringResource(R.string.add_server_local_network_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionRationale = false
                    permissionLauncher.launch(localNetworkPermission)
                }) { Text(stringResource(R.string.action_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionRationale = false }) { Text(stringResource(R.string.action_cancel)) }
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
            Image(painterResource(R.drawable.ubodigat_logo), contentDescription = stringResource(R.string.app_name), modifier = Modifier.widthIn(max = 280.dp).height(110.dp))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.add_server_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.add_server_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; confirmed = false },
                    label = { Text(stringResource(R.string.add_server_url)) },
                    // "https://" steht sichtbar davor, solange die Person selbst kein Schema eintippt.
                    prefix = if (hasScheme) null else { { Text("https://", color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                    placeholder = { Text("tickets.example.com") },
                    supportingText = { Text(stringResource(R.string.add_server_url_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onGo = { if (url.isNotBlank()) requestConnect(null) }),
                    modifier = Modifier.fillMaxWidth(),
                )

                when (val result = state.result) {
                    ProbeResult.InvalidUrl -> ErrorText(stringResource(R.string.add_server_invalid_url))
                    ProbeResult.NotTicketSystem -> ErrorText(stringResource(R.string.add_server_not_ticket_system))
                    is ProbeResult.Failed -> ErrorText(errorMessage(result.error))
                    is ProbeResult.UntrustedCertificate -> CertificateCard(result, confirmed) { confirmed = it }
                    else -> Unit
                }
                if (permissionDenied) {
                    ErrorText(stringResource(R.string.add_server_local_network_denied))
                    TextButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        })
                    }) { Text(stringResource(R.string.add_server_open_settings)) }
                }

                val untrusted = state.result as? ProbeResult.UntrustedCertificate
                Button(
                    onClick = { requestConnect(if (untrusted != null && confirmed) untrusted.fingerprint else null) },
                    enabled = url.isNotBlank() && !state.checking && (untrusted == null || confirmed),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    if (state.checking) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(if (untrusted != null) R.string.add_server_trust_and_connect else R.string.add_server_connect))
                    }
                }
                if (viewModel.canCancel) {
                    TextButton(onClick = { viewModel.cancel() }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(stringResource(R.string.action_cancel))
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
private fun CertificateCard(result: ProbeResult.UntrustedCertificate, confirmed: Boolean, onConfirm: (Boolean) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = LocalSemanticColors.current.warning.copy(alpha = 0.12f))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.GppMaybe, contentDescription = null, tint = LocalSemanticColors.current.warning)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.cert_untrusted_title), style = MaterialTheme.typography.titleSmall)
            }
            Text(stringResource(R.string.cert_untrusted_body), style = MaterialTheme.typography.bodySmall)
            Text(result.subject, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.cert_fingerprint), style = MaterialTheme.typography.labelMedium)
            Text(result.fingerprint, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = confirmed, onCheckedChange = onConfirm)
                Text(stringResource(R.string.cert_confirm), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

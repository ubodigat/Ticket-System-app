package com.ubodigat.ticketsystem.core.designsystem

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.model.TicketPriority
import com.ubodigat.ticketsystem.core.model.TicketStatus
import com.ubodigat.ticketsystem.core.network.ApiError

/** Kleines Etikett im Stil der Web-Badges (--badge-h: 22px). */
@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraSmall,
        color = color.copy(alpha = 0.14f),
        contentColor = color,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun StatusBadge(status: String, modifier: Modifier = Modifier) {
    val c = LocalSemanticColors.current
    val color = when {
        status == TicketStatus.NEW -> c.info
        status == TicketStatus.IN_PROGRESS -> MaterialTheme.colorScheme.primary
        status.startsWith("Warten") -> c.wait
        status == TicketStatus.CLOSED -> c.success
        else -> c.neutral
    }
    Badge(statusLabel(status), color, modifier)
}

@Composable
fun PriorityBadge(priority: String, modifier: Modifier = Modifier) {
    val c = LocalSemanticColors.current
    val color = when (priority) {
        TicketPriority.CRITICAL -> c.danger
        TicketPriority.HIGH -> c.warning
        TicketPriority.LOW -> c.neutral
        else -> c.info
    }
    Badge(priorityLabel(priority), color, modifier)
}

@Composable
fun DueBadge(raw: String?, modifier: Modifier = Modifier) {
    val text = formatDue(raw) ?: return
    val c = LocalSemanticColors.current
    Badge(text, if (isOverdue(raw)) c.danger else c.neutral, modifier)
}

@Composable
fun MessageState(
    icon: ImageVector,
    title: String,
    body: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(8.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

@Composable
fun EmptyState(title: String, body: String? = null, modifier: Modifier = Modifier) =
    MessageState(Icons.Outlined.Inbox, title, body, modifier)

@Composable
fun ErrorState(error: Throwable, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    MessageState(
        icon = if (error is ApiError.Offline) Icons.Outlined.CloudOff else Icons.Outlined.ErrorOutline,
        title = errorMessage(error),
        modifier = modifier,
        action = onRetry?.let { retry -> { FilledTonalButton(onClick = retry) { Text(stringResource(R.string.action_retry)) } } },
    )
}

/** Fehlercodes des Servers in lesbaren Text uebersetzen (nie Freitext des Servers ungeprueft anzeigen). */
@Composable
fun errorMessage(error: Throwable): String = when (error) {
    is ApiError.Offline -> stringResource(R.string.error_offline)
    is ApiError.Certificate -> stringResource(R.string.error_certificate)
    is ApiError.Unauthorized -> error.detail ?: stringResource(R.string.error_unauthorized)
    is ApiError.Server -> when (error.code) {
        "forbidden" -> stringResource(R.string.error_forbidden)
        "module_disabled" -> stringResource(R.string.error_module_disabled)
        "not_found", "ticket_not_found", "ticket_not_available" -> stringResource(R.string.error_not_found)
        "csrf_failed" -> stringResource(R.string.error_csrf)
        "too_many_attempts", "upload_quota_exceeded", "upload_capacity_exceeded", "upload_validation_busy" ->
            stringResource(R.string.error_rate_limited)
        "file_too_large" -> stringResource(R.string.error_file_too_large)
        "extension_not_allowed", "file_type_not_allowed" -> stringResource(R.string.error_file_type)
        "activity_required" -> stringResource(R.string.error_activity_required)
        "invalid_code" -> stringResource(R.string.error_invalid_code)
        "location_required" -> stringResource(R.string.error_location_required)
        "temporarily_unavailable" -> stringResource(R.string.error_unavailable)
        "custom_field_required", "custom_field_invalid" -> stringResource(R.string.error_custom_field)
        else -> when {
            error.status == 429 -> stringResource(R.string.error_rate_limited)
            error.status >= 500 -> stringResource(R.string.error_unavailable)
            error.detail != null -> error.detail
            else -> stringResource(R.string.error_generic_code, error.code ?: error.status.toString())
        }
    }
    else -> stringResource(R.string.error_generic)
}

/** Ladeplatzhalter fuer Listen (Plan v2 §3 Skeleton-Loading). */
@Composable
fun SkeletonList(rows: Int = 6, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(0.35f, 0.8f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha")
    val loading = stringResource(R.string.loading)
    Column(modifier.fillMaxWidth().padding(16.dp).semantics { contentDescription = loading }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(rows) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).alpha(alpha).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape))
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth(0.7f).height(14.dp).alpha(alpha).background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.extraSmall))
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(0.4f).height(12.dp).alpha(alpha).background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.extraSmall))
                }
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Generischer Ladezustand fuer ViewModels. */
sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>
    data class Success<T>(val data: T) : LoadState<T>
    data class Failure(val error: Throwable) : LoadState<Nothing>
}

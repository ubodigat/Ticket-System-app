package com.ubodigat.ticketsystem.navigation

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.designsystem.UserAvatar
import com.ubodigat.ticketsystem.core.session.SessionState

/** Angemeldete Sitzung fuer gemeinsame Kopfzeilen (Profilbild); gesetzt in [AppShell]. */
val LocalSignedInSession = staticCompositionLocalOf<SessionState.SignedIn?> { null }

/**
 * Kopfzeile der Unterseiten wie in den Vorlagen: Zurueck, Titel, Benachrichtigungen, Profilbild.
 * [actions] erscheinen vor der Glocke (z. B. Taschenlampe im Scanner).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(
    title: String,
    navigator: Navigator,
    showBack: Boolean = true,
    onBack: () -> Unit = navigator::back,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        navigationIcon = {
            if (showBack) IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
        },
        actions = {
            actions()
            IconButton(onClick = { navigator.open(NotificationsKey) }) {
                Icon(Icons.Outlined.Notifications, contentDescription = stringResource(R.string.nav_notifications))
            }
            LocalSignedInSession.current?.let { session ->
                val profileLabel = stringResource(R.string.nav_profile)
                IconButton(onClick = { navigator.open(ProfileKey) }, modifier = Modifier.semantics { contentDescription = profileLabel }) {
                    UserAvatar(session)
                }
            }
        },
    )
}

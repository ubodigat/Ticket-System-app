package com.ubodigat.ticketsystem.navigation

import androidx.compose.foundation.layout.RowScope
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.outlined.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.CenterAlignedTopAppBar
import com.ubodigat.ticketsystem.platform.centerTopBarTitle
import com.ubodigat.ticketsystem.platform.platformBackIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.ubodigat.ticketsystem.shared.resources.*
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
    val titleContent: @Composable () -> Unit = {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val navigationContent: @Composable () -> Unit = {
        if (showBack) IconButton(onClick = onBack) {
            Icon(platformBackIcon, contentDescription = stringResource(Res.string.action_back))
        }
    }
    val actionsContent: @Composable RowScope.() -> Unit = {
        actions()
        IconButton(onClick = { navigator.open(NotificationsKey) }) {
            Icon(Icons.Outlined.Notifications, contentDescription = stringResource(Res.string.nav_notifications))
        }
        LocalSignedInSession.current?.let { session ->
            val profileLabel = stringResource(Res.string.nav_profile)
            IconButton(onClick = { navigator.open(ProfileKey) }, modifier = Modifier.semantics { contentDescription = profileLabel }) {
                UserAvatar(session)
            }
        }
    }
    // iOS: zentrierter Titel wie in UINavigationBar; Android: Material-Standard.
    if (centerTopBarTitle) {
        CenterAlignedTopAppBar(title = titleContent, navigationIcon = navigationContent, actions = actionsContent)
    } else {
        TopAppBar(title = titleContent, navigationIcon = navigationContent, actions = actionsContent)
    }
}

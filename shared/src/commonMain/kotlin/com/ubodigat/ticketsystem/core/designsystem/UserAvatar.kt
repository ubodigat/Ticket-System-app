package com.ubodigat.ticketsystem.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import com.ubodigat.ticketsystem.platform.decodeImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.koin.compose.viewmodel.koinViewModel

data class UserAvatarState(val enabled: Boolean = true, val bitmap: ImageBitmap? = null)

class UserAvatarViewModel(private val session: SessionManager) : ViewModel() {
    private val _state = MutableStateFlow(UserAvatarState())
    val state = _state.asStateFlow()
    private var loadedKey: String? = null

    fun load(key: String) {
        if (loadedKey == key) return
        loadedKey = key
        viewModelScope.launch {
            val current = session.state.value as? SessionState.SignedIn ?: return@launch
            val enabled = current.settings.config.avatarConfig?.get("enabled")?.jsonPrimitive?.booleanOrNull != false
            _state.value = UserAvatarState(enabled = enabled)
            if (!enabled) return@launch
            val descriptor = session.call { ownProfile().user.avatar }.getOrNull() ?: return@launch
            val bytes = when {
                descriptor.custom != null -> session.call { customAvatar(current.user.id, MAX_AVATAR_BYTES) }.getOrNull()
                descriptor.preset in 1..6 -> session.call { presetAvatar(descriptor.preset!!, MAX_AVATAR_BYTES) }.getOrNull()
                else -> null
            } ?: return@launch
            val bitmap = withContext(Dispatchers.Default) { decodeImage(bytes, MAX_AVATAR_DIMENSION) }
            _state.value = UserAvatarState(enabled = true, bitmap = bitmap)
        }
    }
}

/** Avatare sind kleine Bilder; groessere Antworten werden gar nicht erst geladen. */
private const val MAX_AVATAR_BYTES = 512L * 1024
private const val MAX_AVATAR_DIMENSION = 256

@Composable
fun UserAvatar(session: SessionState.SignedIn, size: Dp = 32.dp, modifier: Modifier = Modifier) {
    val key = "${session.profile.id}:${session.user.id}"
    val viewModel: UserAvatarViewModel = koinViewModel(key = "avatar:$key")
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(key) { viewModel.load(key) }
    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        color = if (state.enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (state.enabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
    ) {
        Box(contentAlignment = Alignment.Center) {
            when {
                !state.enabled -> Icon(Icons.Outlined.Person, contentDescription = null, modifier = Modifier.size(size * .6f))
                state.bitmap != null -> Image(state.bitmap!!, contentDescription = null, modifier = Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
                else -> {
                    val initials = session.user.displayName.split(' ').filter { it.isNotBlank() }.take(2).map { it.first().uppercaseChar() }.joinToString("")
                    Text(initials, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

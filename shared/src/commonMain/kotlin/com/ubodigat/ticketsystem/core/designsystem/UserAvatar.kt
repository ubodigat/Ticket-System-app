package com.ubodigat.ticketsystem.core.designsystem

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.core.session.SessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import javax.inject.Inject

data class UserAvatarState(val enabled: Boolean = true, val bitmap: Bitmap? = null)

@HiltViewModel
class UserAvatarViewModel @Inject constructor(private val session: SessionManager) : ViewModel() {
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
                descriptor.custom != null -> session.call { customAvatar(current.user.id).use { it.boundedAvatarBytes() } }.getOrNull()
                descriptor.preset in 1..6 -> session.call { presetAvatar(descriptor.preset!!).use { it.boundedAvatarBytes() } }.getOrNull()
                else -> null
            } ?: return@launch
            val bitmap = withContext(Dispatchers.Default) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth !in 1..2048 || bounds.outHeight !in 1..2048) null
                else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
            _state.value = UserAvatarState(enabled = true, bitmap = bitmap)
        }
    }
}

private fun ResponseBody.boundedAvatarBytes(): ByteArray? {
    if (contentLength() > 512 * 1024) return null
    val output = ByteArrayOutputStream()
    byteStream().use { input ->
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (output.size() + read > 512 * 1024) return null
            output.write(buffer, 0, read)
        }
    }
    return output.toByteArray()
}

@Composable
fun UserAvatar(session: SessionState.SignedIn, size: Dp = 32.dp, modifier: Modifier = Modifier) {
    val key = "${session.profile.id}:${session.user.id}"
    val viewModel: UserAvatarViewModel = hiltViewModel(key = "avatar:$key")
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
                state.bitmap != null -> Image(state.bitmap!!.asImageBitmap(), contentDescription = null, modifier = Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
                else -> {
                    val initials = session.user.displayName.split(' ').filter { it.isNotBlank() }.take(2).map { it.first().uppercaseChar() }.joinToString("")
                    Text(initials, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

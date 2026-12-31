package com.ubodigat.ticketsystem.core.branding

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ubodigat.ticketsystem.core.platform.AppDirs
import com.ubodigat.ticketsystem.platform.decodeImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.Path
import org.koin.compose.viewmodel.koinViewModel

class CompanyLogoViewModel(repository: CompanyLogoRepository, private val dirs: AppDirs) : ViewModel() {
    val logo = repository.logo

    /** Dekodiert verkleinert, damit auch sehr grosse Logos keinen Speicherengpass ausloesen. */
    suspend fun decode(file: Path): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = dirs.fileSystem.read(file) { readByteArray() }
            decodeImage(bytes, CompanyLogoRepository.MAX_DIMENSION)
        }.getOrNull()
    }
}

/**
 * Zeigt das im System hinterlegte Firmenlogo des Serverprofils [profileId]; ohne Logo [fallback]
 * (z. B. Firmenname oder das mitgelieferte ubodigat-Logo).
 */
@Composable
fun CompanyLogo(
    profileId: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    fallback: @Composable () -> Unit,
) {
    val viewModel: CompanyLogoViewModel = koinViewModel(key = "company-logo")
    val logo by viewModel.logo.collectAsStateWithLifecycle()
    val current = logo?.takeIf { it.profileId == profileId }
    val bitmap by produceState<ImageBitmap?>(null, current?.file) {
        value = current?.file?.let { viewModel.decode(it) }
    }
    val image = bitmap
    if (current != null && image != null) {
        Image(image, contentDescription, modifier, alignment = alignment, contentScale = ContentScale.Fit)
    } else {
        fallback()
    }
}

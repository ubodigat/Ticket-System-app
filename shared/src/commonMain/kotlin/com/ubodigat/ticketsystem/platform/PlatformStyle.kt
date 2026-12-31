package com.ubodigat.ticketsystem.platform

import androidx.compose.ui.graphics.vector.ImageVector
import com.ubodigat.ticketsystem.shared.icons.Icons
import com.ubodigat.ticketsystem.shared.icons.automirrored.outlined.ArrowBack
import com.ubodigat.ticketsystem.shared.icons.outlined.ArrowBackIosNew

// Kleine Plattform-Konventionen in der gemeinsamen Oberflaeche. Verhalten und Inhalte bleiben gleich; nur die
// Darstellung folgt dem, was Nutzer:innen der jeweiligen Plattform erwarten.

/** Zurueck: Chevron auf iOS, Pfeil nach Material auf Android. */
val platformBackIcon: ImageVector
    get() = if (isIosPlatform) Icons.Outlined.ArrowBackIosNew else Icons.AutoMirrored.Outlined.ArrowBack

/** iOS zentriert Titel in der Navigationsleiste. */
val centerTopBarTitle: Boolean get() = isIosPlatform

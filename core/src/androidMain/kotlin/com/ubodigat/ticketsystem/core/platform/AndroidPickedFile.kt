package com.ubodigat.ticketsystem.core.platform

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.io.IOException
import okio.Source
import okio.source

/**
 * Vom Benutzer gewaehlte Datei (Fotoauswahl, Dokumente) ueber den ContentResolver. Name und Groesse werden erst beim
 * Zugriff gelesen – das Upload-Repository tut das ausserhalb des Hauptthreads.
 */
class AndroidPickedFile(private val resolver: ContentResolver, val uri: Uri) : PickedFile {
    private val meta by lazy {
        var name = "foto.jpg"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        if (size <= 0) size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
        name to size
    }

    override val name: String get() = meta.first
    override val size: Long get() = meta.second
    override val mimeType: String get() = resolver.getType(uri) ?: "application/octet-stream"
    override fun open(): Source = (resolver.openInputStream(uri) ?: throw IOException("unreadable attachment")).source()

    override fun equals(other: Any?) = other is AndroidPickedFile && other.uri == uri
    override fun hashCode() = uri.hashCode()
}

/** Wandelt Content-URIs in [PickedFile]s (fuer ViewModels ohne eigenen Context). */
class AndroidFiles(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    fun file(uri: Uri): PickedFile = AndroidPickedFile(resolver, uri)
}

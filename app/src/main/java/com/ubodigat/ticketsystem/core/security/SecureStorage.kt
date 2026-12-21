package com.ubodigat.ticketsystem.core.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Verschluesselte Ablage fuer Geheimnisse (Sitzungs-Cookies) mit einem Android-Keystore-Schluessel JE SERVERPROFIL
 * (Plan v2 §5/§6). Bei der Abmeldung oder beim Entfernen eines Profils werden Daten UND Schluessel geloescht.
 *
 * Bewusst nicht EncryptedSharedPreferences (veraltet). Bewusst kein Logging: Fehlermeldungen koennten Inhalte enthalten.
 */
@Singleton
class SecureStorage @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val keyStore: KeyStore by lazy { KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) } }

    @Synchronized
    fun put(profileId: String, key: String, value: String?) {
        val prefs = prefs(profileId)
        if (value == null) {
            prefs.edit().remove(key).commit()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey(profileId))
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val packed = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP)
        prefs.edit().putString(key, packed).commit()
    }

    @Synchronized
    fun get(profileId: String, key: String): String? {
        val packed = prefs(profileId).getString(key, null) ?: return null
        return try {
            val (iv, data) = packed.split(':', limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(profileId), GCMParameterSpec(TAG_LENGTH_BIT, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (_: Exception) {
            // Schluessel ungueltig (z. B. Sperrbildschirm entfernt) oder Daten beschaedigt: verwerfen statt abstuerzen.
            prefs(profileId).edit().remove(key).commit()
            null
        }
    }

    /** Loescht alle Geheimnisse und den Keystore-Schluessel eines Profils. */
    @Synchronized
    fun wipe(profileId: String) {
        prefs(profileId).edit().clear().commit()
        context.deleteSharedPreferences(prefsName(profileId))
        runCatching { keyStore.deleteEntry(alias(profileId)) }
    }

    private fun prefs(profileId: String): SharedPreferences =
        context.getSharedPreferences(prefsName(profileId), Context.MODE_PRIVATE)

    private fun secretKey(profileId: String): SecretKey {
        val alias = alias(profileId)
        (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun alias(profileId: String) = "ticketsystem.profile.$profileId"
    private fun prefsName(profileId: String) = "secure_profile_$profileId"

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_LENGTH_BIT = 128
    }
}

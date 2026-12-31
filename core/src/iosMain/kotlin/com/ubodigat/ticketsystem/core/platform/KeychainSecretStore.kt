package com.ubodigat.ticketsystem.core.platform

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecAttrSynchronizable
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.CoreFoundation.kCFBooleanFalse
import platform.posix.memcpy

/**
 * Geheimnisse in der iOS-Keychain: ein Keychain-"Service" je Serverprofil, damit [wipe] alles eines Profils
 * auf einmal loescht. Zugriff nur bei entsperrtem Geraet, nie in iCloud-Schluesselbund oder Backups
 * (kSecAttrAccessibleWhenUnlockedThisDeviceOnly, nicht synchronisiert).
 */
class KeychainSecretStore(private val servicePrefix: String = "com.ubodigat.ticketsystem.profile") : SecretStore {

    override fun put(profileId: String, key: String, value: String?) {
        delete(profileId, key)
        if (value == null) return
        withQuery(profileId, key) { dict, retain ->
            CFDictionaryAddValue(dict, kSecValueData, retain(value.encodeToByteArray().toNSData()))
            CFDictionaryAddValue(dict, kSecAttrAccessible, kSecAttrAccessibleWhenUnlockedThisDeviceOnly)
            SecItemAdd(dict, null)
        }
    }

    override fun get(profileId: String, key: String): String? = withQuery(profileId, key) { dict, _ ->
        CFDictionaryAddValue(dict, kSecReturnData, kCFBooleanTrue)
        CFDictionaryAddValue(dict, kSecMatchLimit, kSecMatchLimitOne)
        memScoped {
            val result = alloc<CFTypeRefVar>()
            if (SecItemCopyMatching(dict, result.ptr) != errSecSuccess) return@memScoped null
            val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
            data.toByteArray().decodeToString()
        }
    }

    override fun wipe(profileId: String) {
        withQuery(profileId, key = null) { dict, _ -> SecItemDelete(dict) }
    }

    private fun delete(profileId: String, key: String) {
        withQuery(profileId, key) { dict, _ -> SecItemDelete(dict) }
    }

    /** Baut eine Keychain-Abfrage und gibt alle dafuer gehaltenen CoreFoundation-Objekte danach wieder frei. */
    private fun <T> withQuery(profileId: String, key: String?, block: (CFMutableDictionaryRef?, (Any) -> CFTypeRef?) -> T): T {
        val retained = mutableListOf<CFTypeRef?>()
        val retain: (Any) -> CFTypeRef? = { value -> CFBridgingRetain(value).also { retained += it } }
        val dict = CFDictionaryCreateMutable(null, 8, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        try {
            CFDictionaryAddValue(dict, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(dict, kSecAttrService, retain(NSString.create(string = "$servicePrefix.$profileId")))
            CFDictionaryAddValue(dict, kSecAttrSynchronizable, kCFBooleanFalse)
            if (key != null) CFDictionaryAddValue(dict, kSecAttrAccount, retain(NSString.create(string = key)))
            return block(dict, retain)
        } finally {
            retained.forEach { it?.let(::CFRelease) }
            dict?.let(::CFRelease)
        }
    }
}

internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

internal fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
    return bytes
}

package com.shellrs.android.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.shellrs.core.Keychain
import com.shellrs.core.KeychainException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The keychain the core keeps passwords in: an entry per account the core names (the desktop's
 * accounts), encrypted with a key that never leaves the AndroidKeyStore.
 *
 * The key needs no unlock, so a sync in the background can read the secrets, as iOS's
 * AfterFirstUnlockThisDeviceOnly; the app's data is never backed up, as the key cannot follow it
 * to another device and ShellRS's own sync carries the secrets there.
 */
class AppKeychain(
    context: Context,
    private val alias: String = APP_ALIAS,
    file: String = APP_FILE,
) : Keychain {
    private val entries: SharedPreferences = context.getSharedPreferences(file, Context.MODE_PRIVATE)
    private val lock = Any()

    override fun available(): Boolean = true

    override fun get(account: String): String? = synchronized(lock) {
        val saved = entries.getString(account, null) ?: return null
        guarded {
            val bytes = Base64.decode(saved, Base64.NO_WRAP)
            if (bytes.size <= IV_SIZE) {
                throw KeychainException.Failed("the item is too short")
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_SIZE))
            cipher.updateAAD(account.toByteArray())
            String(cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE))
        }
    }

    // What commit() answers tells a failed write, which the KTX edit {} drops.
    @SuppressLint("UseKtx")
    override fun set(account: String, value: String) = synchronized(lock) {
        val saved = guarded {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.updateAAD(account.toByteArray())
            val sealed = cipher.iv + cipher.doFinal(value.toByteArray())
            Base64.encodeToString(sealed, Base64.NO_WRAP)
        }
        if (!entries.edit().putString(account, saved).commit()) {
            throw KeychainException.Failed("the item was not written")
        }
    }

    @SuppressLint("UseKtx")
    override fun delete(account: String) = synchronized(lock) {
        if (entries.contains(account) && !entries.edit().remove(account).commit()) {
            throw KeychainException.Failed("the item was not removed")
        }
    }

    /** The app's key, made the first time it is needed. */
    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEY_STORE).apply { load(null) }
        (store.getKey(alias, null) as SecretKey?)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEY_STORE)
            .apply { init(spec) }
            .generateKey()
    }

    /**
     * The keystore's own failures as the core's: one it cannot reach now is unavailable rather
     * than broken, and the core asks again later.
     */
    private fun <T> guarded(work: () -> T): T = try {
        work()
    } catch (e: KeychainException) {
        throw e
    } catch (e: android.security.keystore.UserNotAuthenticatedException) {
        throw KeychainException.Unavailable()
    } catch (e: GeneralSecurityException) {
        throw KeychainException.Failed(e.javaClass.simpleName + (e.message?.let { ": $it" } ?: ""))
    } catch (e: IllegalArgumentException) {
        throw KeychainException.Failed("the item is not readable")
    }

    companion object {
        const val APP_ALIAS = "shellrs-secrets"
        const val APP_FILE = "secrets"
        private const val KEY_STORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128
    }
}

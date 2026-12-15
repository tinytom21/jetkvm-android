package io.github.tinytom21.jetpad.data

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import io.github.tinytom21.jetpad.AppLog
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The JetKVM password, kept encrypted with a key in the phone's Android Keystore (the key
 * never leaves the phone's secure hardware). Where the phone has a fingerprint or face
 * unlock, the key only works after a biometric check each time ([biometric]).
 */
class PasswordVault(private val context: Context) {
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    val saved: Boolean get() = prefs.contains(DATA)

    /** The saved password needs a fingerprint (or face) to open. */
    val biometric: Boolean get() = prefs.getBoolean(BIOMETRIC, false)

    /** The phone can do a strong biometric check (fingerprint or secure face unlock). */
    fun biometricAvailable(): Boolean {
        // Android 9 has no way to ask; it keeps the password without a fingerprint lock.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val manager = context.getSystemService(BiometricManager::class.java) ?: return false
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
            else -> @Suppress("DEPRECATION") (manager.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS)
        }
    }

    /** A cipher to encrypt a new password with a fresh key; with [biometric] it needs a fingerprint. */
    fun encryptCipher(biometric: Boolean): Cipher {
        val key = newKey(biometric)
        return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    /** Encrypts and keeps [password] with [cipher] (from [encryptCipher], unlocked if it needed to be). */
    fun save(cipher: Cipher, password: String, biometric: Boolean) {
        val data = cipher.doFinal(password.toByteArray(Charsets.UTF_8))
        prefs.edit {
            putString(DATA, Base64.encodeToString(data, Base64.NO_WRAP))
            putString(IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            putBoolean(BIOMETRIC, biometric)
        }
    }

    /**
     * A cipher to open the saved password, or null if there's none or it can no longer be
     * opened (e.g. fingerprints were changed, which voids the key): then it's forgotten.
     */
    fun decryptCipher(): Cipher? {
        val iv = prefs.getString(IV, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        return try {
            val key = keyStore().getKey(ALIAS, null) as? SecretKey ?: run {
                forget()
                return null
            }
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        } catch (e: KeyPermanentlyInvalidatedException) {
            AppLog.w(TAG, "Saved password's key was voided (biometrics changed); forgetting it")
            forget()
            null
        } catch (e: Exception) {
            AppLog.w(TAG, "Can't open the saved password: ${e.javaClass.simpleName}")
            forget()
            null
        }
    }

    /** The saved password, with [cipher] from [decryptCipher] (unlocked if it needed to be). */
    fun open(cipher: Cipher): String? = try {
        val data = Base64.decode(prefs.getString(DATA, null) ?: return null, Base64.NO_WRAP)
        String(cipher.doFinal(data), Charsets.UTF_8)
    } catch (e: Exception) {
        AppLog.w(TAG, "Couldn't decrypt the saved password: ${e.javaClass.simpleName}")
        null
    }

    fun forget() {
        prefs.edit { clear() }
        try {
            keyStore().deleteEntry(ALIAS)
        } catch (_: Exception) {
        }
    }

    private fun newKey(biometric: Boolean): SecretKey {
        try {
            keyStore().deleteEntry(ALIAS)
        } catch (_: Exception) {
        }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .apply {
                if (biometric) {
                    setUserAuthenticationRequired(true)
                    setInvalidatedByBiometricEnrollment(true)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                    } else {
                        @Suppress("DEPRECATION") setUserAuthenticationValidityDurationSeconds(-1)
                    }
                }
            }
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    private fun keyStore() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private companion object {
        const val TAG = "PasswordVault"
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "jetpad-jetkvm-password"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val DATA = "data"
        const val IV = "iv"
        const val BIOMETRIC = "biometric"
    }
}

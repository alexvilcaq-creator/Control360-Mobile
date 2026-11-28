package com.tecsup.control360mobile.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.tecsup.control360mobile.data.remote.CookiePersistence
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class EncryptedCookies(context: Context) : CookiePersistence {
    private val preferences = context.getSharedPreferences("session", Context.MODE_PRIVATE)

    @Synchronized
    override fun load(origin: String): List<String> {
        val value = preferences.getString("cookies", null) ?: return emptyList()
        return runCatching {
            val data = Base64.decode(value, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data.copyOfRange(0, 12)))
            cipher.updateAAD(origin.toByteArray())
            cipher.doFinal(data.copyOfRange(12, data.size)).decodeToString().lines()
        }.getOrElse {
            preferences.edit().remove("cookies").apply()
            emptyList()
        }
    }

    @Synchronized
    override fun save(origin: String, cookies: List<String>) {
        val value = if (cookies.isEmpty()) null else runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.updateAAD(origin.toByteArray())
            val encrypted = cipher.doFinal(cookies.joinToString("\n").encodeToByteArray())
            Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        }.getOrNull()
        preferences.edit().putString("cookies", value).apply()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_NAME, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_NAME,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val KEY_NAME = "control360.session"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

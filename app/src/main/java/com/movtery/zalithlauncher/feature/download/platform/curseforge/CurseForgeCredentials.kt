package com.movtery.zalithlauncher.feature.download.platform.curseforge

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.movtery.zalithlauncher.context.ContextExecutor
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Local device-only, authenticated encryption; no shared preferences, backup or APK key. */
object CurseForgeCredentials {
    private const val ALIAS = "dotcraft.curseforge.api.v1"
    private const val IV_BYTES = 12

    private fun storage(context: Context) = AtomicFile(File(context.noBackupFilesDir, "cf-api-key.enc"))
    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(create: Boolean): SecretKey? {
        val ks = keyStore()
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }

    @JvmStatic fun validFormat(value: String?) = !value.isNullOrBlank() &&
            value.length <= 2048 && value.all { it.code in 33..126 }

    @Synchronized @JvmStatic
    fun get(): String? = runCatching {
        val context = ContextExecutor.getApplication()
        val data = storage(context).readFully()
        require(data.size in (IV_BYTES + 16)..(IV_BYTES + 16 + 2048))
        val secret = key(false) ?: return@runCatching null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, data.copyOfRange(0, IV_BYTES)))
        val value = cipher.doFinal(data.copyOfRange(IV_BYTES, data.size)).toString(Charsets.UTF_8)
        value.takeIf(::validFormat)
    }.getOrNull()

    @JvmStatic fun isConfigured() = get() != null

    @Synchronized @JvmStatic
    fun save(context: Context, value: String) {
        require(validFormat(value)) { "Invalid API key format" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true)!!)
        require(cipher.iv.size == IV_BYTES)
        val file = storage(context)
        val bytes = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
            com.movtery.zalithlauncher.feature.download.InfoCache.clearAll()
        } catch (_: Exception) {
            file.failWrite(stream)
            throw IllegalStateException("Could not save encrypted CurseForge API key")
        }
    }

    @Synchronized @JvmStatic
    fun clear(context: Context) {
        storage(context).delete()
        keyStore().deleteEntry(ALIAS)
        com.movtery.zalithlauncher.feature.download.InfoCache.clearAll()
    }
}

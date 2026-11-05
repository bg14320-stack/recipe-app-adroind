package com.recipebook.data.settings

import android.content.Context
import android.annotation.SuppressLint
import androidx.core.content.edit
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.recipebook.data.extraction.BackendSession
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface BackendSessionStore {
    fun read(): BackendSession
    fun write(session: BackendSession)
    fun clear()
}
class MemoryBackendSessionStore(private var session: BackendSession = BackendSession()) : BackendSessionStore {
    override fun read() = session
    override fun write(session: BackendSession) { this.session = session }
    override fun clear() { session = BackendSession() }
}

/** AES-GCM authentication rejects corrupt/wrong-key ciphertext. Key material is never serialized. */
class SessionCipher(private val key: () -> SecretKey) {
    fun encrypt(value: String, associatedData: String = ""): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(associatedData.toByteArray(Charsets.UTF_8))
        require(cipher.iv.size == 12)
        return Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)))
    }
    fun decrypt(value: String, associatedData: String = ""): String {
        val bytes = Base64.getDecoder().decode(value)
        require(bytes.size > 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        cipher.updateAAD(associatedData.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8)
    }
}

private fun androidKey(): SecretKey {
    val alias = "recipebook.import-connection.v1"
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (store.getKey(alias, null) as? SecretKey)?.let { return it }
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
        init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
    }.generateKey()
}

class SecureBackendSessionStore(
    context: Context,
    private val defaultUrl: String = "",
    private val cipher: SessionCipher = SessionCipher(::androidKey),
) : BackendSessionStore {
    private val prefs = context.applicationContext.getSharedPreferences("import_connection", Context.MODE_PRIVATE)
    override fun read(): BackendSession {
        // A published backend URL must not be silently overridden by stale developer settings.
        val url = defaultUrl.ifBlank { prefs.getString("url", "").orEmpty() }
        val token = try { prefs.getString("token", null)?.let { cipher.decrypt(it, url) }.orEmpty() }
        catch (_: Exception) {
            // Key invalidated/ciphertext corrupted: require reconnection, never crash or fall back to plaintext.
            prefs.edit { remove("token") }
            ""
        }
        return BackendSession(url, token)
    }
    // KTX edit(commit = true) discards commit's boolean; we must report persistence failures.
    @SuppressLint("UseKtx")
    override fun write(session: BackendSession) {
        require(session.isConfigured())
        check(prefs.edit().putString("url", session.baseUrl).putString("token", cipher.encrypt(session.accessToken, session.baseUrl)).commit())
    }
    @SuppressLint("UseKtx") // Keep the commit result so a failed disconnect is not reported as success.
    override fun clear() { check(prefs.edit().clear().commit()) }
}

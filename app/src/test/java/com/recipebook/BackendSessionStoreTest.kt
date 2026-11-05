package com.recipebook

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.recipebook.data.settings.*
import com.recipebook.data.extraction.BackendSession
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BackendSessionStoreTest {
    private lateinit var context: Context
    private lateinit var cipher: SessionCipher
    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("import_connection", Context.MODE_PRIVATE).edit().clear().commit()
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        cipher = SessionCipher { key }
    }
    @Test fun `service token persists encrypted across store recreation`() {
        val session = BackendSession("https://service.example", "private-service-session")
        SecureBackendSessionStore(context, cipher = cipher).write(session)
        val prefs = context.getSharedPreferences("import_connection", Context.MODE_PRIVATE)
        assertFalse(prefs.getString("token", "")!!.contains(session.accessToken))
        assertEquals(session, SecureBackendSessionStore(context, cipher = cipher).read())
    }
    @Test fun `tampered ciphertext requires reconnection without a crash`() {
        val store = SecureBackendSessionStore(context, cipher = cipher)
        store.write(BackendSession("https://service.example", "private-service-session"))
        context.getSharedPreferences("import_connection", Context.MODE_PRIVATE).edit().putString("token", "corrupt").commit()
        assertFalse(store.read().isConfigured())
        assertEquals("", store.read().accessToken)
    }
    @Test fun `changing saved endpoint cannot forward an existing token to another host`() {
        val store = SecureBackendSessionStore(context, cipher = cipher)
        store.write(BackendSession("https://service.example", "private-service-session"))
        context.getSharedPreferences("import_connection", Context.MODE_PRIVATE).edit().putString("url", "https://other.example").commit()
        assertFalse(store.read().isConfigured())
        assertEquals("", store.read().accessToken)
    }
    @Test fun `published backend replaces stale URL without forwarding its token`() {
        SecureBackendSessionStore(context, cipher = cipher).write(BackendSession("https://old.example", "private-service-session"))
        val updated = SecureBackendSessionStore(context, "https://publisher.example", cipher).read()
        assertEquals("https://publisher.example", updated.baseUrl)
        assertEquals("", updated.accessToken)
    }
    @Test fun `disconnect removes persisted token and keeps only public default URL`() {
        val store = SecureBackendSessionStore(context, "https://publisher.example", cipher)
        store.write(BackendSession("https://service.example", "private-service-session"))
        store.clear()
        assertEquals(BackendSession("https://publisher.example", ""), store.read())
    }
    @Test fun `authenticated encryption rejects wrong key`() {
        val encrypted = cipher.encrypt("private-service-session")
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        try { SessionCipher { other }.decrypt(encrypted); fail("Expected authentication failure") }
        catch (_: javax.crypto.AEADBadTagException) { }
    }
}

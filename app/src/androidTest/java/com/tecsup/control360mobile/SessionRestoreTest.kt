package com.tecsup.control360mobile

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import com.tecsup.control360mobile.data.local.EncryptedCookies
import com.tecsup.control360mobile.data.local.OperationsCache
import com.tecsup.control360mobile.data.local.OperationsDatabase
import com.tecsup.control360mobile.data.local.Preferences
import com.tecsup.control360mobile.data.repository.Access
import com.tecsup.control360mobile.data.repository.SessionManager
import java.net.InetAddress
import java.net.ServerSocket
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionRestoreTest {
    @Test
    fun stalledServerAllowsSignInWithoutDiscardingSavedSession() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = Preferences(context)
        val cookies = EncryptedCookies(context)
        val previous = preferences.settings.first()
        val previousCookies = previous.server.takeIf(String::isNotBlank)?.let(cookies::load).orEmpty()
        val database = Room.inMemoryDatabaseBuilder(context, OperationsDatabase::class.java).build()
        try {
            // The client connects over TCP and receives no reply to the TLS handshake.
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { listener ->
                val origin = "https://127.0.0.1:${listener.localPort}/"
                val sessionCookies = listOf("sessionid=restore-test; Max-Age=120; Path=/; Secure")
                try {
                    preferences.server(origin, previous.assistantPath)
                    cookies.save(origin, sessionCookies)
                    val sessions = SessionManager(preferences, OperationsCache(database), cookies, Gson())

                    assertNull(withTimeout(30_000L) { sessions.restore() })
                    val signedOut = sessions.access.value as Access.SignedOut
                    assertTrue(signedOut.retry)
                    assertTrue(signedOut.message.orEmpty().startsWith("El servidor tardó en responder."))
                    assertEquals(sessionCookies, cookies.load(origin))
                } finally {
                    cookies.save(previous.server, previousCookies)
                    preferences.server(previous.server, previous.assistantPath)
                }
            }
        } finally {
            database.close()
        }
    }
}

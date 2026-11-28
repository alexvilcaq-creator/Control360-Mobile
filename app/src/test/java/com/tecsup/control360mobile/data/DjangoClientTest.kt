package com.tecsup.control360mobile.data

import com.google.gson.Gson
import com.tecsup.control360mobile.data.remote.CookiePersistence
import com.tecsup.control360mobile.data.remote.DjangoClient
import com.tecsup.control360mobile.data.remote.DjangoCookieJar
import com.tecsup.control360mobile.data.remote.TransitionDto
import com.tecsup.control360mobile.data.remote.assistantPath
import com.tecsup.control360mobile.data.remote.serverUrl
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.Role
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

internal class MemoryCookies : CookiePersistence {
    private val storage = mutableMapOf<String, List<String>>()
    override fun load(origin: String) = storage[origin].orEmpty()
    override fun save(origin: String, cookies: List<String>) { storage[origin] = cookies }
}

class DjangoClientTest {
    @Test
    fun loginRotatesCsrfAndLogoutClearsTheSession() = runBlocking {
        MockWebServer().use { server ->
            val base = server.url("/")
            server.enqueue(json("""{"csrfToken":"before"}""").addHeader("Set-Cookie", "csrftoken=initial; Path=/"))
            server.enqueue(json("""
                {"user":{"id":3,"username":"warehouse","name":"Validación","role":"warehouse"},"csrfToken":"after"}
            """).addHeader("Set-Cookie", "sessionid=local-test-session; Path=/; Max-Age=3600")
                .addHeader("Set-Cookie", "csrftoken=changed; Path=/"))
            server.enqueue(MockResponse().setResponseCode(204))
            val client = DjangoClient(base, DjangoCookieJar(base, MemoryCookies()), Gson())

            assertEquals(Role.WAREHOUSE, client.login("warehouse", "test-only-password").role)
            assertTrue(client.hasSession())
            client.logout()
            assertFalse(client.hasSession())

            assertEquals("/api/v1/auth/csrf/", server.takeRequest().path)
            val login = server.takeRequest()
            assertEquals("/api/v1/auth/login/", login.path)
            assertEquals("before", login.getHeader("X-CSRFToken"))
            assertTrue(login.getHeader("Cookie").orEmpty().contains("csrftoken=initial"))
            assertEquals(base.toString().removeSuffix("/"), login.getHeader("Origin"))

            val logout = server.takeRequest()
            assertEquals("/api/v1/auth/logout/", logout.path)
            assertEquals("after", logout.getHeader("X-CSRFToken"))
            assertTrue(logout.getHeader("Cookie").orEmpty().contains("sessionid=local-test-session"))
        }
    }

    @Test
    fun secureCookiesRestoreOnlyForTheConfiguredOrigin() {
        val base = "https://control360.example/".toHttpUrl()
        val persistence = MemoryCookies()
        val jar = DjangoCookieJar(base, persistence)
        val secure = requireNotNull(Cookie.parse(base, "sessionid=secure-test; Path=/; Max-Age=600; Secure; HttpOnly"))
        val ignored = requireNotNull(Cookie.parse(base, "unrelated=test; Path=/; Max-Age=600; Secure"))
        jar.saveFromResponse(base, listOf(secure, ignored))
        val restored = DjangoCookieJar(base, persistence)
        assertTrue(restored.hasSession())
        assertEquals(listOf("sessionid"), restored.loadForRequest(base).map { it.name })
        assertTrue(restored.loadForRequest("https://control360.example:444/".toHttpUrl()).isEmpty())
        assertTrue(restored.loadForRequest("https://www.control360.example/".toHttpUrl()).isEmpty())
        assertTrue(restored.loadForRequest("http://control360.example/".toHttpUrl()).isEmpty())
        restored.clear()
        assertFalse(DjangoCookieJar(base, persistence).hasSession())
    }

    @Test
    fun failureUsesDjangoDetailsAndDoesNotRetryAWritingRequest() = runBlocking {
        MockWebServer().use { server ->
            val base = server.url("/")
            val jar = DjangoCookieJar(base, MemoryCookies())
            jar.saveFromResponse(base, listOf(requireNotNull(Cookie.parse(base, "sessionid=test; Path=/"))))
            server.enqueue(json("""{"csrfToken":"write-token"}"""))
            server.enqueue(json("""{"detail":"El pedido cambió de estado."}""").setResponseCode(409))
            val client = DjangoClient(base, jar, Gson())

            val error = runCatching {
                client.write { transition(12, TransitionDto("ready", null, null)) }
            }.exceptionOrNull() as OperationError

            assertEquals(409, error.status)
            assertEquals("El pedido cambió de estado.", error.message)
            assertEquals(2, server.requestCount)
            assertEquals("/api/v1/auth/csrf/", server.takeRequest().path)
            val write = server.takeRequest()
            assertEquals("/api/v1/orders/12/transition/", write.path)
            assertEquals("write-token", write.getHeader("X-CSRFToken"))
        }
    }

    @Test
    fun settingsRejectInsecureOriginsAndExternalAssistantRoutes() {
        assertEquals("https://control360.example/ops/", serverUrl(" https://control360.example/ops ").toString())
        assertEquals("api/v1/mobile/assistant/", assistantPath("/api/v1/mobile/assistant/"))
        assertThrows(OperationError::class.java) { serverUrl("http://control360.example/") }
        assertThrows(OperationError::class.java) { serverUrl("https://user:password@control360.example/") }
        assertThrows(OperationError::class.java) { assistantPath("https://remote.example/ai/") }
        assertThrows(OperationError::class.java) { assistantPath("../unrelated/") }
    }

    private fun json(value: String) = MockResponse().addHeader("Content-Type", "application/json").setBody(value)
}

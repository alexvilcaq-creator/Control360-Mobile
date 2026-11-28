package com.tecsup.control360mobile.data

import com.google.gson.Gson
import com.tecsup.control360mobile.data.remote.*
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.OrderAction
import com.tecsup.control360mobile.domain.OrderStatus
import com.tecsup.control360mobile.domain.Punch
import com.tecsup.control360mobile.domain.RequestStatus
import com.tecsup.control360mobile.domain.Role
import java.io.File
import java.net.Proxy
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class DjangoStagingTest {
    @Test
    fun exercisesThePublishedDjangoContractsOnADisposableLocalBackend() = runBlocking {
        val address = System.getenv("CONTROL360_TEST_URL").orEmpty()
        val testCertificate = System.getenv("CONTROL360_TEST_CA").orEmpty()
        val accounts = System.getenv("CONTROL360_TEST_LOGINS").orEmpty()
        assumeTrue("Requiere servidor HTTPS de pruebas en loopback", listOf(address, testCertificate, accounts).none(String::isBlank))
        val base = serverUrl(address)
        require(base.host in setOf("localhost", "127.0.0.1", "::1")) { "La prueba modifica datos en un Django local y desechable." }

        val credentials = File(accounts).readLines().associate { it.substringBefore(':') to it.substringAfter(':') }
        val trust = trustManager(File(testCertificate))
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        val persistence = MemoryCookies()
        fun client(cookies: MemoryCookies = persistence) = DjangoClient(
            base, DjangoCookieJar(base, cookies), Gson(),
            OkHttpClient.Builder().proxy(Proxy.NO_PROXY).sslSocketFactory(tls.socketFactory, trust),
        )

        val warehouse = client()
        val user = warehouse.login("demo_warehouse", credentials.getValue("demo_warehouse"))
        assertEquals(Role.WAREHOUSE, user.role)
        assertEquals(user, client().me())
        val dashboard = warehouse.read { dashboard().toModel(user.role) }
        assertTrue(dashboard.products > 0)
        assertEquals(7, dashboard.trend.size)

        val pending = warehouse.read { orders(null, "pending", 1).results }.first()
        val detail = warehouse.read { order(pending.id).toModel(user.role) }
        assertTrue(detail.items.isNotEmpty())
        assertTrue(detail.history.isNotEmpty())
        assertTrue(OrderAction.ACCEPT in detail.actions)
        val accepted = warehouse.write { transition(pending.id, TransitionDto("accept", null, null)).toModel(user.role) }
        assertEquals(OrderStatus.ACCEPTED, accepted.status)

        val product = warehouse.read { products(null, null, null, 1).results.first().toModel() }
        val scan = warehouse.read { scan(product.barcode ?: product.sku).toModel() }
        assertEquals(product.id, scan.id)
        assertTrue(warehouse.read { categories(1).results }.isNotEmpty())
        val state = warehouse.read { attendanceState().toModel() }
        assertTrue(state.linked)
        assertNotNull(state.shift)
        warehouse.read { attendanceRequests(1, null).results.map(AttendanceRequestDto::toModel) }
        warehouse.read { attendanceRecords(1).results.map(AttendanceRecordDto::toModel) }
        assertTrue("Usa una ficha y jornada de prueba disponible", state.canRequest)
        val punch = if (state.open) Punch.OUT else Punch.IN
        val submitted = warehouse.write { punch(PunchDto(punch.code)).toModel() }
        assertEquals(RequestStatus.PENDING, submitted.status)

        val event = warehouse.read { notices(1).results.firstOrNull() }
        event?.let { warehouse.write { markRead(it.id) } }
        warehouse.write { markAllRead() }

        val input = AssistantInputDto("Resume los pedidos pendientes", AssistantFocusDto("orders", listOf(pending.id), emptyList()))
        val assistant = runCatching { warehouse.write { ask("api/v1/mobile/assistant/", input) } }.exceptionOrNull()
        assertEquals(424, (assistant as OperationError).status)

        val fakeDeviceToken = "fixture:" + "x".repeat(42)
        warehouse.write { pushDevice("api/v1/mobile/device/", PushDeviceDto(fakeDeviceToken, true)) }
        warehouse.write { pushDevice("api/v1/mobile/device/", PushDeviceDto(fakeDeviceToken, false)) }

        val admin = client(MemoryCookies())
        assertEquals(Role.ADMIN, admin.login("demo_admin", credentials.getValue("demo_admin")).role)
        val decision = admin.write { decide(submitted.id, DecisionDto("approved", "")).toModel() }
        assertEquals(RequestStatus.APPROVED, decision.status)
        val updatedShift = warehouse.read { attendanceState().toModel() }
        assertEquals(punch == Punch.IN, updatedShift.open)
        val workers = admin.read { workers(1).results }
        assertTrue(workers.any { it.role == "warehouse" && it.active })
        val newBalance = admin.write { adjustStock(product.id, MovementInputDto(1, "Prueba de contrato móvil")) }
        assertEquals(product.stock + 1, newBalance.balance)
        admin.logout()
        warehouse.logout()
        assertFalse(client().hasSession())
    }

    private fun trustManager(cert: File): X509TrustManager {
        val certificate = cert.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null); setCertificateEntry("staging", certificate) }
        return TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).run {
            init(store)
            trustManagers.filterIsInstance<X509TrustManager>().single()
        }
    }
}

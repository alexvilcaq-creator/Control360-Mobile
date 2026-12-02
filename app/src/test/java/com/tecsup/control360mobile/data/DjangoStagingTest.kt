package com.tecsup.control360mobile.data

import com.google.gson.Gson
import com.tecsup.control360mobile.data.remote.*
import com.tecsup.control360mobile.domain.IncidentStatus
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.OrderAction
import com.tecsup.control360mobile.domain.OrderStatus
import com.tecsup.control360mobile.domain.ProductInput
import com.tecsup.control360mobile.domain.Punch
import com.tecsup.control360mobile.domain.RequestStatus
import com.tecsup.control360mobile.domain.Role
import java.io.File
import java.net.Proxy
import java.util.UUID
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
        assertNotNull(dashboard.assigned)
        assertNull(dashboard.paidToday)

        val pending = warehouse.read { orders(null, "pending", 1).results }.first()
        val detail = warehouse.read { order(pending.id).toModel(user.role) }
        assertTrue(detail.items.isNotEmpty())
        assertTrue(detail.history.isNotEmpty())
        assertTrue(OrderAction.ACCEPT in detail.actions)
        val accepted = warehouse.write { transition(pending.id, TransitionDto("accept", null, null)).toModel(user.role) }
        assertEquals(OrderStatus.ACCEPTED, accepted.status)
        val assigned = warehouse.read { orders(null, null, 1, assignedToMe = true).results }
        assertTrue(assigned.any { it.id == accepted.id })
        assertTrue(assigned.none { it.status == OrderStatus.PENDING.code })

        val product = warehouse.read { products(null, null, null, 1).results.first().toModel() }
        val scan = warehouse.read { scan(product.barcode ?: product.sku).toModel() }
        assertEquals(product.id, scan.id)
        val locations = warehouse.read { locations(1).results.map(LocationDto::toModel) }
        val orderShelf = requireNotNull(detail.items.first().locationDetail)
        assertTrue(orderShelf in locations)
        assertEquals(orderShelf, accepted.items.first().locationDetail)
        val mapProduct = warehouse.read { products(null, null, null, 1, ordering = "id").results.first().toWarehouseProduct() }
        val shelf = locations.single { it.id == mapProduct.locationId }
        assertEquals(listOf(shelf.zone, shelf.aisle, shelf.shelf).joinToString(" / "), mapProduct.locationLabel)
        assertEquals(product.locationId, scan.locationId)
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
        val assistant = runCatching { warehouse.write { ask(DEFAULT_ASSISTANT_PATH, input) } }.exceptionOrNull()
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
        val adminDashboard = admin.read { dashboard().toModel(Role.ADMIN) }
        assertNotNull(adminDashboard.pendingAttendance)

        val incident = warehouse.write {
            reportIncident(IncidentInputDto(product.id, "damaged", "Prueba de contrato móvil")).toModel()
        }
        assertEquals(IncidentStatus.OPEN, incident.status)
        assertFailsWithStatus(403) {
            warehouse.write { reviewIncident(incident.id, IncidentReviewDto("resolved", "No permitido")) }
        }
        val reviewed = admin.write {
            reviewIncident(incident.id, IncidentReviewDto("resolved", "Incidencia de prueba resuelta")).toModel()
        }
        assertEquals(IncidentStatus.RESOLVED, reviewed.status)
        assertTrue(warehouse.read { incidents("resolved", 1).results.any { it.id == reviewed.id } })

        val seller = client(MemoryCookies())
        assertEquals(Role.SELLER, seller.login("demo_seller", credentials.getValue("demo_seller")).role)
        val customer = seller.write {
            createCustomer(CustomerInputDto("Cliente móvil de prueba", "MOV-${UUID.randomUUID().toString().take(24)}",
                "compras@example.test", "5550100"))
        }
        assertTrue(seller.read { customers(customer.document, 1).results.any { it.id == customer.id } })
        val availability = seller.read { assistantStatus(DEFAULT_ASSISTANT_PATH) }
        assertFalse(availability.configured)
        assertTrue(availability.detail.orEmpty().contains("Gemini"))
        val password = "Vx#42-" + UUID.randomUUID()
        val employee = StaffAccountInputDto(
            "operario_${UUID.randomUUID().toString().take(12)}", "Persona", "Prueba",
            "", "warehouse", true, password,
        )
        assertFailsWithStatus(403) { seller.write { createAccount(employee) } }
        val employeeAccount = admin.write { createAccount(employee) }
        val employeeSession = client(MemoryCookies())
        assertEquals(Role.WAREHOUSE, employeeSession.login(employee.username, password).role)
        val disabled = admin.write { updateAccount(employeeAccount.id, employee.copy(active = false, password = null)) }
        assertFalse(disabled.active)
        assertFailsWithStatus(401) { employeeSession.me() }
        val available = seller.read { products(null, null, "available", 1) }
        assertTrue(available.count > 0)
        val item = available.results.first { it.locationId != null && it.stock >= 1 }
        assertTrue(seller.read { products(item.sku, null, null, 1).results.any { it.id == item.id } })
        val request = OrderInputDto(UUID.randomUUID().toString(), customer.id, listOf(OrderLineDto(item.id, 1)))
        assertFailsWithStatus(403) { warehouse.write { createOrder(request) } }
        val sent = seller.write { createOrder(request).toModel(Role.SELLER) }
        assertEquals(OrderStatus.PENDING, sent.status)
        assertEquals(sent.id, seller.write { createOrder(request).id })
        assertEquals(item.stock - 1, seller.read { product(item.id).stock })
        assertTrue(warehouse.read { orders(sent.id.toString(), "pending", 1).results.any { it.id == sent.id } })
        assertTrue(warehouse.read { notices(1).results.any { it.orderId == sent.id && it.kind == "new_order" } })
        val picked = warehouse.write { transition(sent.id, TransitionDto("accept", null, null)).toModel(Role.WAREHOUSE) }
        assertEquals(item.locationId, picked.items.single().locationDetail?.id)
        assertEquals(OrderStatus.ACCEPTED, picked.status)
        assertEquals("preparing", warehouse.write { transition(sent.id, TransitionDto("prepare", null, null)).status })
        assertEquals("ready", warehouse.write { transition(sent.id, TransitionDto("ready", null, null)).status })
        assertEquals("ready", seller.read { order(sent.id).status })
        assertEquals("ready", admin.read { order(sent.id).status })
        assertFailsWithStatus(403) { seller.read { accounts(1) } }
        assertFailsWithStatus(403) { seller.read { report("", "") } }
        assertFailsWithStatus(403) { warehouse.read { workers(1) } }
        val productDraft = ProductInput(
            "PRUEBA-${UUID.randomUUID()}", "", "Producto de prueba móvil", "", item.categoryId,
            item.locationId, "4.25", 2, true,
        )
        assertFailsWithStatus(403) { seller.write { createProduct(productDraft.toRequestBody()) } }
        val newProduct = admin.write { createProduct(productDraft.toRequestBody()) }
        assertEquals(item.locationId, newProduct.locationId)
        val updatedDraft = productDraft.copy(description = "Ficha verificada en la prueba móvil", locationId = null)
        assertFailsWithStatus(403) { seller.write { updateProduct(newProduct.id, updatedDraft.toRequestBody()) } }
        val updatedProduct = admin.write { updateProduct(newProduct.id, updatedDraft.toRequestBody()) }
        assertEquals(updatedDraft.description, updatedProduct.description)
        assertNull(updatedProduct.locationId)
        assertTrue(admin.read { accounts(1).results.isNotEmpty() })
        val month = java.time.LocalDate.now(java.time.ZoneId.of("America/Bogota"))
        assertTrue(admin.read { report(month.withDayOfMonth(1).toString(), month.toString()).activeWorkers } > 0)

        val ownOrders = seller.read { orders(null, null, 1).results }
        val ownOrder = ownOrders.first()
        assertTrue(ownOrders.all { it.seller == "demo_seller" })
        assertTrue(ownOrders.none { order -> order.actions.any { it in listOf("accept", "assign", "prepare", "ready") } })
        val otherOrder = admin.read { orders(null, null, 1).results.first { it.seller != "demo_seller" } }
        assertFailsWithStatus(404) { seller.read { order(otherOrder.id) } }
        assertFailsWithStatus(403) { seller.read { incidents(null, 1) } }
        assertFailsWithStatus(403) { warehouse.read { payments(null, 1) } }

        val paymentInput = PaymentInputDto("yape", null, "DEMO-PRUEBA")
        val payment = seller.write { recordPayment(ownOrder.id, paymentInput).toModel() }
        assertTrue(payment.isPaid)
        assertEquals(payment, seller.write { recordPayment(ownOrder.id, paymentInput).toModel() })
        assertEquals(payment, seller.read { order(ownOrder.id).toModel(Role.SELLER).payment })
        assertTrue(seller.read { payments(null, 1).results.any { it.id == payment.id } })
        assertTrue(seller.read { dashboard().toModel(Role.SELLER).paidCount ?: 0 } > 0)
        assertFailsWithStatus(403) { seller.write { voidPayment(payment.id, VoidPaymentDto("No permitido")) } }
        val voided = admin.write { voidPayment(payment.id, VoidPaymentDto("Cobro de prueba")).toModel() }
        assertFalse(voided.isPaid)
        assertEquals("Cobro de prueba", voided.voidReason)
        seller.logout()
        admin.logout()
        warehouse.logout()
        assertFalse(client().hasSession())
    }

    private suspend fun assertFailsWithStatus(status: Int, block: suspend () -> Unit) {
        val error = runCatching { block() }.exceptionOrNull()
        assertEquals(status, (error as? OperationError)?.status)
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

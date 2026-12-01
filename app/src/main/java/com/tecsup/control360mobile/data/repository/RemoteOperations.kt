package com.tecsup.control360mobile.data.repository

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.tecsup.control360mobile.data.local.OperationsCache
import com.tecsup.control360mobile.data.remote.*
import com.tecsup.control360mobile.domain.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal class RemoteOperations(
    private val session: Session,
    private val sessions: SessionManager,
    private val cache: OperationsCache,
    private val gson: Gson,
) : Control360Repository {
    private val role = session.account.role
    private val baseUrl = session.server?.toHttpUrlOrNull()

    override suspend fun dashboard(): Read<Dashboard> =
        cached("dashboard") { read { dashboard().toModel(role) } }

    override suspend fun orders(query: String, status: OrderStatus?, page: Int, assignedToMe: Boolean): Read<Page<Order>> {
        val assigned = assignedToMe && role == Role.WAREHOUSE
        val list = if (assigned) "orders/assigned" else "orders"
        return cached("$list/${status?.code}/$page/$query") {
            read { orders(query.orderSearch(), status?.code, page, true.takeIf { assigned }).toModel { it.toModel(role) } }
        }
    }

    override suspend fun order(id: Long): Read<Order> =
        cached("order/$id") { read { order(id).toModel(role) } }.also {
            visit(RecentKind.ORDER, id, it.value.code)
        }

    override suspend fun transition(id: Long, action: OrderAction, worker: Long?, note: String): Order {
        if (!action.allows(role)) throw OperationError("Tu rol no permite esta acción.")
        val changed = write {
            transition(id, TransitionDto(action.code, worker, note.trim().ifEmpty { null })).toModel(role)
        }
        save("order/$id", changed)
        return changed
    }

    override suspend fun workers(): List<Worker> {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede asignar operarios.")
        return allPages { page -> read { workers(page) } }
            .filter { it.active && it.role == Role.WAREHOUSE.code }
            .map { Worker(it.id, it.name) }
    }

    override suspend fun payments(query: String, page: Int): Page<Payment> {
        if (!role.canUsePayments) throw OperationError("Tu rol no tiene acceso a cobros.", 403)
        return read { payments(query.orderSearch(), page).toModel(PaymentDto::toModel) }
    }

    override suspend fun recordPayment(
        orderId: Long, method: PaymentMethod, cashReceived: String?, reference: String,
    ): Payment {
        if (!role.canUsePayments) throw OperationError("Tu rol no puede registrar cobros.", 403)
        return write { recordPayment(orderId, PaymentInputDto(method.code, cashReceived, reference.trim())).toModel() }
    }

    override suspend fun voidPayment(id: Long, reason: String): Payment {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede anular cobros.", 403)
        return write { voidPayment(id, VoidPaymentDto(reason.trim())).toModel() }
    }

    override suspend fun products(query: String, category: Long?, lowStock: Boolean, page: Int): Read<Page<Product>> =
        cached("products/$category/$lowStock/$page/$query") {
            read {
                products(query.takeIf(String::isNotBlank), category, "low".takeIf { lowStock }, page)
                    .toModel { it.toModel(baseUrl) }
            }
        }

    override suspend fun categories(): Read<List<Category>> = cached("categories") {
        allPages { page -> read { categories(page) } }.map { Category(it.id, it.name) }
    }

    override suspend fun warehouseLocations(): Read<List<WarehouseLocation>> = cached("warehouse/locations") {
        allPages { page -> read { locations(page).convert(LocationDto::toModel) } }
    }

    override suspend fun warehouseProducts(): List<WarehouseProduct> = allPages { page ->
        // Django pagina el catálogo completo. El plano cruza los IDs de ubicación de cada página.
        read { products(null, null, null, page, ordering = "id").convert(ProductDto::toWarehouseProduct) }
    }

    override suspend fun product(id: Long): Read<Product> =
        cached("product/$id") { read { product(id).toModel(baseUrl) } }.also {
            visit(RecentKind.PRODUCT, id, it.value.name)
        }

    override suspend fun scan(code: String): Read<Product> {
        val cleaned = code.trim()
        if (cleaned.isEmpty() || cleaned.length > 64) throw OperationError("Ingresa un código de 1 a 64 caracteres.")
        return cached("scan/$cleaned") { read { scan(cleaned).toModel(baseUrl) } }.also {
            if (it.cachedAt == null) save("product/${it.value.id}", it.value)
        }
    }

    override suspend fun adjustStock(id: Long, delta: Int, reason: String): StockAdjustment {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede ajustar el stock.")
        return write {
            adjustStock(id, MovementInputDto(delta, reason.trim())).let { StockAdjustment(it.balance, it.created) }
        }
    }

    override suspend fun incidents(status: IncidentStatus?, page: Int): Page<InventoryIncident> {
        if (!role.canUseIncidents) throw OperationError("Tu rol no tiene acceso a incidencias.", 403)
        return read { incidents(status?.code, page).toModel(IncidentDto::toModel) }
    }

    override suspend fun reportIncident(productId: Long?, kind: IncidentKind, description: String): InventoryIncident {
        if (!role.canUseIncidents) throw OperationError("Tu rol no puede reportar incidencias.", 403)
        return write { reportIncident(IncidentInputDto(productId, kind.code, description.trim())).toModel() }
    }

    override suspend fun reviewIncident(id: Long, status: IncidentStatus, note: String): InventoryIncident {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede revisar incidencias.", 403)
        return write { reviewIncident(id, IncidentReviewDto(status.code, note.trim())).toModel() }
    }

    override suspend fun attendanceState(): AttendanceState {
        if (role == Role.ADMIN) throw OperationError("La jornada personal está disponible para el personal operativo.", 403)
        return read { attendanceState().toModel() }
    }

    override suspend fun attendanceRequests(page: Int, status: RequestStatus?): Page<AttendanceRequest> =
        read { attendanceRequests(page, status?.code).toModel(AttendanceRequestDto::toModel) }

    override suspend fun attendanceRecords(page: Int): Page<AttendanceRecord> =
        read { attendanceRecords(page).toModel(AttendanceRecordDto::toModel) }

    override suspend fun punch(action: Punch): AttendanceRequest {
        if (role == Role.ADMIN) throw OperationError("La jornada personal está disponible para el personal operativo.", 403)
        return write { punch(PunchDto(action.code)).toModel() }
    }

    override suspend fun decide(id: Long, decision: RequestStatus, note: String): AttendanceRequest {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede revisar solicitudes.", 403)
        return write { decide(id, DecisionDto(decision.code, note.trim())).toModel() }
    }

    override suspend fun notices(page: Int): Page<Notice> = read { notices(page).toModel(NoticeDto::toModel) }

    override suspend fun markRead(id: Long?) = write { if (id == null) markAllRead() else markRead(id) }

    override suspend fun recent(): List<Recent> =
        sessions.privateData(session) { cache.recent(session.scope) }

    override suspend fun ask(question: String, scope: AiScope, path: String): AssistantAnswer {
        val route = assistantPath(path)
        if (route.isBlank()) throw AssistantNotConfigured()
        val orders = if (scope == AiScope.INVENTORY) emptyList() else
            read { orders(null, OrderStatus.PENDING.code, 1).results.map { it.id } }
        val products = if (scope == AiScope.ORDERS) emptyList() else
            read { products(null, null, "low", 1).results.map { it.id } }
        val request = AssistantInputDto(question, AssistantFocusDto(scope.code, orders, products))
        val response = try {
            write { ask(route, request) }
        } catch (error: OperationError) {
            if (error.status == 404 || error.status == 424) throw AssistantNotConfigured()
            throw error
        }
        if (response.answer.isBlank()) throw OperationError("El servicio no devolvió una respuesta de IA.")
        return AssistantAnswer(response.answer, response.model)
    }

    private suspend fun <T> read(block: suspend DjangoApi.() -> T): T =
        active { sessions.client(session).read(block) }

    private suspend fun <T> write(block: suspend DjangoApi.() -> T): T =
        active { sessions.client(session).write(block) }

    private suspend fun <T> active(block: suspend () -> T): T {
        sessions.check(session)
        try {
            return block().also { sessions.check(session) }
        } catch (error: OperationError) {
            if (error.status == 401) sessions.expire(session)
            throw error
        }
    }

    private suspend inline fun <reified T> cached(key: String, fetch: () -> T): Read<T> {
        val result = try {
            fetch()
        } catch (error: OperationError) {
            if (error !is NetworkError && error.status !in setOf(500, 502, 503, 504)) throw error
            val snapshot = sessions.privateData(session) { cache.get(session.scope, key) } ?: throw error
            val value = runCatching { gson.fromJson<T>(snapshot.json, object : TypeToken<T>() {}.type) }
                .getOrNull() ?: throw error
            return Read(value, snapshot.savedAt)
        }
        save(key, result)
        return Read(result)
    }

    private suspend fun save(key: String, value: Any?) {
        sessions.privateData(session) { attempt { cache.put(session.scope, key, gson.toJson(value)) } }
    }

    private suspend fun visit(kind: RecentKind, id: Long, title: String) {
        sessions.privateData(session) { attempt { cache.visit(session.scope, kind, id, title) } }
    }

    private suspend fun <T> allPages(fetch: suspend (Int) -> PageDto<T>): List<T> = buildList {
        var index = 1
        do {
            val page = fetch(index++)
            addAll(page.results)
        } while (page.next != null)
    }

    private fun <T, R> PageDto<T>.convert(map: (T) -> R) = PageDto(count, next, results.map(map))

    private fun String.orderSearch(): String? {
        val value = trim()
        val code = Regex("(?i)^PED-0*(\\d+)$").matchEntire(value)
        return (code?.groupValues?.get(1) ?: value).ifBlank { null }
    }
}

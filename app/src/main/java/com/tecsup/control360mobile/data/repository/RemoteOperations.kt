package com.tecsup.control360mobile.data.repository

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.tecsup.control360mobile.data.local.OperationsCache
import com.tecsup.control360mobile.data.remote.*
import com.tecsup.control360mobile.domain.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
        cached("dashboard") {
            coroutineScope {
                val overview = async { read { dashboard().toModel(role) } }
                when (role) {
                    Role.ADMIN -> {
                        val products = async { read { products(null, null, null, 1).count } }
                        val workers = async { read { workers(1).count } }
                        overview.await().copy(registeredProducts = products.await(), registeredWorkers = workers.await())
                    }
                    Role.SELLER -> {
                        val available = read { products(null, null, "available", 1).count }
                        overview.await().copy(availableProducts = available)
                    }
                    Role.WAREHOUSE -> overview.await()
                }
            }
        }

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

    override suspend fun customers(query: String, page: Int): Page<Customer> {
        checkOrderCreation()
        return read { customers(query.trim().ifBlank { null }, page).toModel { Customer(it.id, it.name, it.document) } }
    }

    override suspend fun createCustomer(input: CustomerInput): Customer {
        checkOrderCreation()
        return write {
            createCustomer(CustomerInputDto(input.name.trim(), input.document.trim(), input.email.trim(), input.phone.trim()))
                .let { Customer(it.id, it.name, it.document) }
        }
    }

    override suspend fun createOrder(submission: OrderSubmission): Order {
        checkOrderCreation()
        val input = OrderInputDto(submission.requestKey, submission.customerId, submission.lines.map {
            OrderLineDto(it.productId, it.quantity)
        })
        val created = write { createOrder(input).toModel(role) }
        save("order/${created.id}", created)
        return created
    }

    private fun checkOrderCreation() {
        if (!role.canCreateOrders) throw OperationError("Tu rol no permite registrar pedidos.", 403)
    }

    private fun checkAdmin() {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede acceder a esta operación.", 403)
    }

    override suspend fun staff(): StaffDirectory {
        checkAdmin()
        val profiles = allPages { page -> read { workers(page) } }
        val accounts = allPages { page -> read { accounts(page) } }
        return StaffDirectory(profiles.map(WorkerDto::staffProfile), accounts.map(StaffAccountDto::staffAccount))
    }

    override suspend fun saveWorker(id: Long?, input: StaffInput): StaffProfile {
        checkAdmin()
        val body = StaffInputDto(input.userId, input.document.trim(), input.position.trim())
        return write { (if (id == null) createWorker(body) else updateWorker(id, body)).staffProfile() }
    }

    override suspend fun saveAccount(id: Long?, input: StaffAccountInput): StaffAccount {
        checkAdmin()
        if (input.role == Role.ADMIN || id == session.account.id) {
            throw OperationError("Solo puedes gestionar cuentas de Ventas o Almacén.", 403)
        }
        if (id != null && read { account(id).role } == Role.ADMIN.code) {
            throw OperationError("La cuenta pertenece a Administración.", 403)
        }
        val body = StaffAccountInputDto(
            input.username.trim(), input.firstName.trim(), input.lastName.trim(), input.email.trim(),
            input.role.code, input.active, input.password,
        )
        return write { (if (id == null) createAccount(body) else updateAccount(id, body)).staffAccount() }
    }

    override suspend fun report(start: String, end: String): Read<Report> {
        checkAdmin()
        return Read(read {
            report(start, end).let {
                Report(it.activeWorkers, it.statuses.associate { row -> OrderStatus.fromCode(row.status) to row.count },
                    it.attendance.present, it.attendance.absent, it.attendance.late,
                    it.lowStock.map { product -> StockAlert(product.sku, product.name, product.stock, product.minimum) },
                    it.topProducts.map { product -> SoldProduct(product.sku, product.name, product.quantity) },
                )
            }
        })
    }

    override suspend fun saveProduct(id: Long?, input: ProductInput): Product {
        checkAdmin()
        val body = input.toRequestBody()
        return write { (if (id == null) createProduct(body) else updateProduct(id, body)).toModel(baseUrl) }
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

    override suspend fun assistantAvailability(path: String): AssistantAvailability {
        val route = assistantPath(path).ifBlank { DEFAULT_ASSISTANT_PATH }
        return try {
            read { assistantStatus(route) }.let { AssistantAvailability(it.configured, it.detail) }
        } catch (error: OperationError) {
            when (error.status) {
                // Earlier Control360 extensions published a POST-only route.
                405 -> AssistantAvailability(true)
                404 -> AssistantAvailability(false, "La extensión de Vendia IA aún no está publicada en Django.")
                424 -> AssistantAvailability(false, error.message)
                else -> throw error
            }
        }
    }

    override suspend fun ask(question: String, scope: AiScope, path: String): AssistantAnswer {
        val route = assistantPath(path).ifBlank { DEFAULT_ASSISTANT_PATH }
        val request = AssistantInputDto(question, AssistantFocusDto(scope.code, emptyList(), emptyList()))
        val response = try {
            write { ask(route, request) }
        } catch (error: OperationError) {
            when (error.status) {
                404 -> throw AssistantNotConfigured("La ruta de Vendia IA no está publicada. Verifica la ruta o instala la extensión en Django.")
                424 -> throw AssistantNotConfigured(error.message ?: "Gemini no está configurado en el servidor.")
                502, 503 -> throw OperationError("Gemini no pudo responder. Intenta de nuevo en unos minutos.", error.status)
                else -> throw error
            }
        }
        val answer = response.answer?.takeIf(String::isNotBlank)
        val model = response.model?.takeIf(String::isNotBlank)
        if (answer == null || model == null) throw OperationError("El servicio no devolvió una respuesta de IA válida.")
        return AssistantAnswer(answer, model)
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

private fun WorkerDto.staffProfile() = StaffProfile(id, user, name, Role.fromCode(role), document, position, active)

private fun StaffAccountDto.staffAccount() =
    StaffAccount(id, username, "$firstName $lastName".trim().ifBlank { username }, Role.fromCode(role), active,
        firstName, lastName, email)

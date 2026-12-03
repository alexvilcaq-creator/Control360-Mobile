package com.tecsup.control360mobile.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.tecsup.control360mobile.data.local.OperationsCache
import com.tecsup.control360mobile.domain.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal val vendiaZone: ZoneId = ZoneId.of("America/Lima")

internal fun String.operationDay(): LocalDate? = runCatching {
    Instant.parse(this).atZone(vendiaZone).toLocalDate()
}.getOrNull()

internal class FirebaseOperations(
    database: FirebaseFirestore,
    private val session: Session,
    private val sessions: SessionManager,
    private val cache: OperationsCache,
) : Control360Repository {
    private val store = FirebaseStore(database, session, sessions)
    val catalog = FirebaseCatalog(store)
    val checkout = FirebaseCheckout(store)
    private val orders = FirebaseOrders(store, catalog)
    val attendance = FirebaseAttendance(store)
    private val incidents = FirebaseIncidents(store)
    private val finance = FirebaseFinance(store)
    private val notices = FirebaseNotices(store, catalog, orders, attendance, incidents)
    private val role = session.account.role
    val assistantQueries = AssistantQueries(
        role = role,
        products = catalog::list,
        orders = { orders.list(assigned = role == Role.WAREHOUSE) },
        locations = catalog::locations,
        payments = finance::list,
        incidents = { incidents.list() },
        attendance = attendance::records,
        staff = { staff().accounts },
        schedules = ::assistantSchedules,
        locateItems = orders::locateItems,
    )
    private val assistant = FirebaseAssistant(store, assistantQueries)

    override suspend fun dashboard(): Read<Dashboard> = coroutineScope {
        val inventory = async { catalog.list() }
        val incoming = async { orders.list() }
        val personnel = async { if (role == Role.ADMIN) staff().accounts else emptyList() }
        val requests = async { if (role == Role.ADMIN) attendance.requests(RequestStatus.PENDING) else emptyList() }
        val shifts = async { if (role == Role.ADMIN) attendance.records() else emptyList() }
        val collections = async { if (role.canUsePayments) finance.list() else emptyList() }
        val issues = async { if (role.canUseIncidents) incidents.list() else emptyList() }
        val products = inventory.await()
        val active = products.filter(Product::active)
        val orders = incoming.await()
        val statuses = orders.groupingBy(Order::status).eachCount()
        val today = LocalDate.now(vendiaZone)
        val paid = collections.await().filter { it.isPaid && it.created.operationDay() == today }
        val workerAccounts = personnel.await()
        val recordsToday = shifts.await().filter { it.day == today.toString() }
        Read(Dashboard(
            pending = statuses[OrderStatus.PENDING] ?: 0,
            preparing = statuses[OrderStatus.PREPARING] ?: 0,
            products = active.size,
            lowStock = active.count(Product::lowStock),
            statuses = statuses,
            trend = (6 downTo 0).map { day ->
                val date = today.minusDays(day.toLong())
                TrendPoint(date.toString(), orders.count { it.created.operationDay() == date })
            },
            recent = orders.take(4),
            pendingAttendance = requests.await().size.takeIf { role == Role.ADMIN },
            present = recordsToday.count { it.clockOut == null }.takeIf { role == Role.ADMIN },
            paidToday = paid.sumOf { it.amount.toBigDecimal() }.toPlainString().takeIf { role.canUsePayments },
            paidCount = paid.size.takeIf { role.canUsePayments },
            openIncidents = issues.await().count { it.status != IncidentStatus.RESOLVED }.takeIf { role.canUseIncidents },
            assigned = orders.count { it.status in setOf(OrderStatus.ACCEPTED, OrderStatus.PREPARING, OrderStatus.READY) }
                .takeIf { role == Role.WAREHOUSE },
            activeWorkers = workerAccounts.count { it.active }.takeIf { role == Role.ADMIN },
            late = recordsToday.count { (it.lateMinutes ?: 0) > 0 }.takeIf { role == Role.ADMIN },
            availableProducts = active.count { it.stock > 0 }.takeIf { role == Role.SELLER },
            registeredProducts = products.size.takeIf { role == Role.ADMIN },
            registeredWorkers = workerAccounts.size.takeIf { role == Role.ADMIN },
        ))
    }

    override suspend fun orders(query: String, status: OrderStatus?, page: Int, assignedToMe: Boolean): Read<Page<Order>> {
        val values = orders.list(assignedToMe)
            .filter { status == null || it.status == status }
            .filter { query.isBlank() || it.code.contains(query, true) || it.customer.contains(query, true) || it.items.any { item -> item.sku.contains(query, true) } }
        return Read(values.asPage(page))
    }

    override suspend fun order(id: Long): Read<Order> {
        val order = orders.order(id)
        visit(RecentKind.ORDER, id, order.code)
        return Read(if (role.canUsePayments) order.copy(payment = finance.current(id)) else order)
    }

    override suspend fun transition(id: Long, action: OrderAction, worker: Long?, note: String): Order {
        if (!action.allows(role)) throw OperationError("Tu cuenta no puede realizar esta acción.", 403)
        if (action == OrderAction.CANCEL || action == OrderAction.DELIVER) {
            val snapshot = orders.snapshot(id)
            if (action == OrderAction.CANCEL || snapshot.getString("reservationId") != null) {
                checkout.finish(snapshot, action, note)
                return order(id).value
            }
        }
        orders.transition(id, action, worker, note)
        return order(id).value
    }

    override suspend fun workers(): List<Worker> = orders.workers().map { Worker(firebaseAccountId(it.id), it.text("name")) }
    suspend fun customerDirectory(): List<Customer> = orders.customers("")
    override suspend fun customers(query: String, page: Int): Page<Customer> = orders.customers(query.trim()).asPage(page)
    override suspend fun createCustomer(input: CustomerInput): Customer = orders.createCustomer(input)
    override suspend fun createOrder(submission: OrderSubmission): Order = order(checkout.submit(submission)).value

    override suspend fun staff(): StaffDirectory {
        store.requireAdmin()
        val accounts = staffRows()
            .map {
                StaffAccount(firebaseAccountId(it.id), it.text("email"), it.text("name"), Role.fromCode(it.text("role")),
                    it.flag("active"), it.text("name"), "", it.text("email"))
            }.sortedBy(StaffAccount::name)
        return StaffDirectory(emptyList(), accounts)
    }

    override suspend fun saveWorker(id: Long?, input: StaffInput): StaffProfile = pendingService("La vinculación de fichas de Django")
    override suspend fun saveAccount(id: Long?, input: StaffAccountInput): StaffAccount = pendingService("La administración de Firebase Authentication")

    override suspend fun report(start: String, end: String): Read<Report> = coroutineScope {
        store.requireAdmin()
        val first = LocalDate.parse(start)
        val last = LocalDate.parse(end)
        val catalog = async { catalog.list() }
        val orders = async { orders.list().filter { order -> order.created.operationDay()?.let { it in first..last } == true } }
        val attendance = async { attendance.records().filter { record -> LocalDate.parse(record.day) in first..last } }
        val accounts = async { staff().accounts.count(StaffAccount::active) }
        val sales = orders.await()
        val shifts = attendance.await()
        Read(Report(
            accounts.await(), sales.groupingBy(Order::status).eachCount(),
            shifts.size, null, shifts.count { (it.lateMinutes ?: 0) > 0 },
            catalog.await().filter { it.active && it.lowStock }.map { StockAlert(it.sku, it.name, it.stock, it.minimum) },
            sales.filter { it.status == OrderStatus.DELIVERED }.flatMap(Order::items).groupBy(OrderItem::productId)
                .values.map { items -> SoldProduct(items.first().sku, items.first().name, items.sumOf(OrderItem::quantity)) }
                .sortedByDescending(SoldProduct::quantity).take(10),
        ))
    }

    override suspend fun payments(query: String, page: Int): Page<Payment> = finance.list().filter {
        query.isBlank() || it.number.contains(query, true) || it.customer.contains(query, true) || "PED-${it.orderId}".contains(query, true)
    }.asPage(page)

    override suspend fun recordPayment(orderId: Long, method: PaymentMethod, cashReceived: String?, reference: String): Payment =
        finance.record(orderId, method, cashReceived, reference)

    override suspend fun voidPayment(id: Long, reason: String): Payment = finance.void(id, reason)

    override suspend fun products(query: String, category: Long?, lowStock: Boolean, page: Int): Read<Page<Product>> =
        Read(catalog.list().filter {
            (category == null || category == it.categoryId) && (!lowStock || (it.active && it.lowStock)) &&
                (query.isBlank() || it.name.contains(query, true) || it.sku.contains(query, true) || it.barcode?.contains(query, true) == true)
        }.asPage(page))

    override suspend fun categories(): Read<List<Category>> = Read(catalog.categories())
    override suspend fun warehouseLocations(): Read<List<WarehouseLocation>> = Read(catalog.locationsWithReferenceShelves())
    override suspend fun warehouseProducts(): List<WarehouseProduct> = catalog.list().filter(Product::active).map {
        WarehouseProduct(it.id, it.name, it.sku, it.stock, it.locationId, it.location)
    }

    override suspend fun product(id: Long): Read<Product> = Read(catalog.product(id)).also {
        visit(RecentKind.PRODUCT, id, it.value.name)
    }

    override suspend fun saveProduct(id: Long?, input: ProductInput): Product = catalog.saveProduct(id, input)

    override suspend fun scan(code: String): Read<Product> {
        val entries = catalog.list().filter { it.sku.equals(code.trim(), true) || it.barcode == code.trim() }
        if (entries.size > 1) throw OperationError("Hay más de un producto registrado con este código.", 409)
        val product = entries.singleOrNull() ?: throw OperationError("No se encontró el producto.", 404)
        visit(RecentKind.PRODUCT, product.id, product.name)
        return Read(product)
    }

    override suspend fun adjustStock(id: Long, delta: Int, reason: String): StockAdjustment = catalog.adjustStock(id, delta, reason)
    override suspend fun incidents(status: IncidentStatus?, page: Int): Page<InventoryIncident> =
        incidents.list(withHistory = true).filter { status == null || status == it.status }.asPage(page)

    override suspend fun reportIncident(productId: Long?, kind: IncidentKind, description: String): InventoryIncident =
        incidents.report(productId, kind, description)

    override suspend fun reviewIncident(id: Long, status: IncidentStatus, note: String): InventoryIncident = incidents.review(id, status, note)
    override suspend fun attendanceState(): AttendanceState = attendance.state()
    override suspend fun attendanceRequests(page: Int, status: RequestStatus?): Page<AttendanceRequest> = attendance.requests(status).asPage(page)
    override suspend fun attendanceRecords(page: Int): Page<AttendanceRecord> = attendance.records().asPage(page)
    override suspend fun punch(action: Punch): AttendanceRequest = attendance.punch(action)
    override suspend fun decide(id: Long, decision: RequestStatus, note: String): AttendanceRequest = attendance.decide(id, decision, note)
    override suspend fun notices(page: Int): Page<Notice> = notices.list().asPage(page)
    override suspend fun markRead(id: Long?) = notices.markRead(id)
    override suspend fun recent(): List<Recent> = sessions.privateData(session) { cache.recent(session.scope) }
    override suspend fun assistantAvailability(path: String) = assistant.availability()
    override suspend fun ask(question: String, scope: AiScope, path: String): AssistantAnswer =
        askConversation(question, AssistantContext()).answer

    suspend fun askConversation(question: String, context: AssistantContext): AssistantTurn = assistant.ask(question, context)

    private suspend fun staffRows() = store.rows(store.collection("personal")
        .whereIn("role", listOf(Role.SELLER.code, Role.WAREHOUSE.code)))

    private suspend fun assistantSchedules(): AssistantSchedules = coroutineScope {
        store.requireAdmin()
        val active = staffRows().filter { it.flag("active") }
        val visible = active.take(24)
        val schedules = visible.map { account -> async { attendance.schedule(account.id) } }.mapNotNull { it.await() }
        AssistantSchedules(visible.size, active.size, schedules)
    }

    private suspend fun visit(kind: RecentKind, id: Long, title: String) {
        sessions.privateData(session) { attempt { cache.visit(session.scope, kind, id, title) } }
    }

    private fun pendingService(operation: String): Nothing =
        throw OperationError("$operation requiere un servicio autorizado antes de habilitarse.", 501)
}

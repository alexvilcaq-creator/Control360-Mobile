package com.tecsup.control360mobile.data.repository

import com.tecsup.control360mobile.data.local.OperationsCache
import com.tecsup.control360mobile.domain.*
import java.text.Normalizer
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class DemoStore {
    companion object {
        fun account(role: Role): Account {
            val name = when (role) {
                Role.ADMIN -> "Carla Demo"
                Role.SELLER -> "Lucía Demo"
                Role.WAREHOUSE -> "Operario de almacén"
            }
            return Account(-1L - role.ordinal, "demo_${role.code}", name, role)
        }
    }

    val lock = Mutex()
    val warehouseWorker = Worker(1, account(Role.WAREHOUSE).name)
    val operators = listOf(warehouseWorker, Worker(2, "Diego Demo"))
    private val demoLocations = linkedMapOf<String, WarehouseLocation>()
    val locations: Collection<WarehouseLocation> get() = demoLocations.values
    val products = listOf(
        sample(1, "ABA-001", "Arroz extra · 5 kg", 38, 10, "Abarrotes", 1, "A · 01 · E2", "24.90", "2003600000010"),
        sample(2, "BEB-002", "Agua mineral · 625 ml", 6, 12, "Bebidas", 2, "B · 02 · E1", "1.90", "2003600000027"),
        sample(3, "LIM-001", "Detergente líquido · 1 L", 26, 8, "Limpieza", 3, "C · 01 · E3", "13.50", "2003600000034"),
        sample(4, "HOG-004", "Organizador multiuso", 14, 5, "Hogar", 4, "D · 03 · E1", "18.00", "2003600000041"),
        sample(5, "ABA-008", "Aceite vegetal · 1 L", 0, 10, "Abarrotes", 1, "A · 03 · E1", "8.90", "2003600000058"),
        sample(6, "BEB-006", "Jugo de naranja · 1 L", 20, 6, "Bebidas", 2, "B · 01 · E2", "6.50", "2003600000065"),
        sample(7, "LIM-007", "Jabón neutro · 500 ml", 4, 8, "Limpieza", 3, "C · 02 · E2", "7.30", "2003600000072"),
        sample(8, "HOG-011", "Paño de microfibra · 3 u", 18, 6, "Hogar", 4, "D · 01 · E4", "9.50", "2003600000089"),
        sample(9, "ABA-014", "Quinua blanca · 500 g", 17, 7, "Abarrotes", 1, "A · 02 · E1", "10.90", "2003600000096"),
        sample(10, "BEB-014", "Té helado · 500 ml", 12, 5, "Bebidas", 2, "B · 02 · E4", "3.90", "2003600000102"),
        sample(11, "LIM-011", "Limpiador cítrico · 900 ml", 31, 8, "Limpieza", 3, "C · 03 · E2", "10.20", "2003600000119"),
        sample(12, "ABA-021", "Pasta integral · 500 g", 22, 6, "Abarrotes", 1, "A · 01 · E3", "4.20", "2003600000126"),
        sample(13, "HOG-025", "Bolsa reutilizable grande", 3, 5, "Hogar", 4, "D · 02 · E1", "5.00", "2003600000133"),
        sample(14, "BEB-020", "Café tostado · 250 g", 15, 5, "Bebidas", 2, "B · 03 · E1", "16.00", "2003600000140"),
    ).toMutableList()
    val orders = listOf(
        OrderStatus.PENDING, OrderStatus.PREPARING, OrderStatus.PENDING, OrderStatus.ACCEPTED,
        OrderStatus.READY, OrderStatus.PENDING, OrderStatus.PREPARING, OrderStatus.DELIVERED,
        OrderStatus.DELIVERED, OrderStatus.PENDING, OrderStatus.ACCEPTED, OrderStatus.DELIVERED,
        OrderStatus.PENDING, OrderStatus.DELIVERED, OrderStatus.PREPARING, OrderStatus.DELIVERED,
    ).mapIndexed { index, status ->
        val id = 1084L - index
        val first = products[index % products.size]
        val second = products[(index + 2) % products.size]
        val lines = listOf(first.toLine(index % 4 + 1), second.toLine(2))
        val customer = listOf("Mercado Central", "Bodega Horizonte", "Comercial Aurora", "Tienda La Estación")[index % 4]
        val created = now().minusDays((index / 3).toLong()).minusMinutes(index * 14L).toString()
        val total = first.price.toBigDecimal() * lines[0].quantity.toBigDecimal() +
            second.price.toBigDecimal() * lines[1].quantity.toBigDecimal()
        val seller = account(if (index % 4 == 2) Role.ADMIN else Role.SELLER)
        val assignee = when {
            status == OrderStatus.PENDING -> null
            index % 3 == 0 -> operators.last()
            else -> warehouseWorker
        }
        val order = Order(
            id, customer, seller.name, assignee?.name, status, total.toPlainString(), created, created, items = lines,
            history = buildList {
                add(OrderEvent(id * 100, OrderStatus.PENDING, seller.name, null, created))
                if (assignee != null) add(OrderEvent(id * 100 + 1, status, assignee.name, null, created))
            },
        )
        DemoOrder(seller.role, assignee?.id, order)
    }.toMutableList()

    val customers = orders.map { it.value.customer }.distinct()
        .mapIndexed { index, name -> Customer(index + 1L, name, "DEMO-${index + 1}") }.toMutableList()
    private val submissions = mutableMapOf<Pair<Role, String>, Pair<OrderSubmission, Long>>()
    private val reservations = mutableSetOf<Long>()

    val payments = orders.filter { it.value.status == OrderStatus.DELIVERED }.mapIndexed { index, entry ->
        val order = entry.value
        order.id to Payment(
            id = index + 1L,
            number = paymentNumber(index + 1L),
            orderId = order.id,
            customer = order.customer,
            cashier = account(entry.seller).name,
            method = PaymentMethod.YAPE.code,
            amount = order.total,
            cashReceived = null,
            change = null,
            reference = "DEMO-${order.id}",
            created = now().minusMinutes(index * 27L).toString(),
            status = "paid",
        )
    }.toMap().toMutableMap()

    val incidents = mutableListOf(
        DemoIncident(
            Role.WAREHOUSE, InventoryIncident(
                1, products[1].name, account(Role.WAREHOUSE).name, IncidentKind.DISCREPANCY.code,
                "El conteo en el estante difiere de la existencia registrada.", IncidentStatus.OPEN, now().toString(),
            ),
        ),
    )

    val requests = mutableListOf(
        DemoRequest(
            Role.WAREHOUSE,
            AttendanceRequest(1, account(Role.WAREHOUSE).name, shift(Role.WAREHOUSE).name, now().toLocalDate().minusDays(1).toString(),
                Punch.IN, RequestStatus.APPROVED, now().minusDays(1).toString(), now().minusDays(1).toString(),
                account(Role.ADMIN).name, null),
        ),
    )
    val records = listOf(Role.WAREHOUSE, Role.SELLER).mapIndexed { index, staff ->
        val date = now().toLocalDate().minusDays(1).toString()
        val shift = shift(staff)
        DemoRecord(staff, AttendanceRecord(
            index + 1L, account(staff).name, shift.name, date,
            "${date}T${shift.starts}:00-05:00", "${date}T${shift.ends}:00-05:00",
        ))
    }.toMutableList()
    val notices = mutableListOf(
        DemoNotice(setOf(Role.ADMIN, Role.WAREHOUSE),
            Notice(3, "new_order", "El pedido PED-1084 está pendiente de preparación.", 1084, null, now().toString(), null)),
        DemoNotice(setOf(Role.ADMIN, Role.WAREHOUSE),
            Notice(2, "low_stock", "Agua mineral requiere reposición.", null, 2, now().minusMinutes(28).toString(), null)),
        DemoNotice(setOf(Role.ADMIN, Role.SELLER, Role.WAREHOUSE),
            Notice(1, "order_ready", "El pedido PED-1080 está listo para entregar.", 1080, null, now().minusHours(3).toString(), null)),
    )
    val openShifts = mutableMapOf<Role, AttendanceRequest>()

    data class DemoOrder(val seller: Role, val workerId: Long?, val value: Order)
    data class DemoIncident(val owner: Role, val value: InventoryIncident)
    data class DemoRequest(val role: Role, val request: AttendanceRequest)
    data class DemoRecord(val role: Role, val record: AttendanceRecord)
    data class DemoNotice(val recipients: Set<Role>, val value: Notice, val readBy: Map<Role, String> = emptyMap())

    fun shift(role: Role): Shift = when (role) {
        Role.SELLER -> Shift("Turno ventas", "09:00", "18:00", true)
        else -> Shift("Turno almacén", "08:00", "17:00", true)
    }

    fun notify(recipients: Set<Role>, kind: String, message: String, orderId: Long? = null) {
        val id = (notices.firstOrNull()?.value?.id ?: 0L) + 1
        notices.add(0, DemoNotice(recipients, Notice(id, kind, message, orderId, null, now().toString(), null)))
    }

    fun placeOrder(actor: Account, submission: OrderSubmission): DemoOrder {
        val key = actor.role to submission.requestKey
        submissions[key]?.let { (previous, id) ->
            if (previous != submission) throw OperationError("La solicitud corresponde a otro pedido.", 409)
            return orders.first { it.value.id == id }
        }
        val customer = customers.find { it.id == submission.customerId } ?: throw OperationError("El cliente de ejemplo no existe.", 404)
        val quantities = submission.lines.associate { it.productId to it.quantity }
        if (quantities.size !in 1..30 || quantities.size != submission.lines.size) {
            throw OperationError("Agrega hasta 30 productos diferentes.")
        }
        val selected = products.filter { it.id in quantities }
        if (selected.size != quantities.size || selected.any { !it.active || quantities.getValue(it.id) !in 1..minOf(it.stock, 99_999) }) {
            throw OperationError("Hay productos sin existencias suficientes.", 409)
        }
        val id = (orders.maxOfOrNull { it.value.id } ?: 0) + 1
        val stamped = now().toString()
        val lines = selected.map { product ->
            OrderItem(product.id, product.sku, product.name, quantities.getValue(product.id), product.location,
                locations.find { it.id == product.locationId })
        }
        val total = selected.sumOf { it.price.toBigDecimal() * quantities.getValue(it.id).toBigDecimal() }
        val order = Order(id, customer.name, actor.name, null, OrderStatus.PENDING, total.toPlainString(),
            stamped, stamped, items = lines,
            history = listOf(OrderEvent(id * 100, OrderStatus.PENDING, actor.name, null, stamped)))
        val entry = DemoOrder(actor.role, null, order)
        products.replaceAll { product ->
            quantities[product.id]?.let { product.copy(stock = product.stock - it, updated = stamped) } ?: product
        }
        orders.add(0, entry)
        submissions[key] = submission to id
        reservations.add(id)
        notify(setOf(Role.ADMIN, Role.WAREHOUSE), "new_order", "${order.code} está pendiente de preparación.", id)
        return entry
    }

    fun releaseReservation(order: Order, stamped: String) {
        if (!reservations.remove(order.id)) return
        val amounts = order.items.associate { it.productId to it.quantity }
        products.replaceAll { product ->
            amounts[product.id]?.let { product.copy(stock = product.stock + it, updated = stamped) } ?: product
        }
    }

    private fun sample(
        id: Long, sku: String, name: String, stock: Int, min: Int, category: String,
        categoryId: Long, location: String, price: String, barcode: String,
    ): Product {
        val shelf = demoLocations.getOrPut(location) {
            val (zone, aisle, level) = location.split('·').map(String::trim)
            WarehouseLocation(demoLocations.size + 1L, zone, aisle, level)
        }
        return Product(
            id, sku, barcode, name, "Artículo del catálogo de demostración.", category, categoryId,
            location, stock, min, price, true, now().toString(), locationId = shelf.id,
        )
    }

    private fun Product.toLine(quantity: Int) = OrderItem(id, sku, name, quantity, location, location?.let { demoLocations[it] })
}

internal class DemoOperations(
    private val store: DemoStore,
    private val session: Session,
    private val cache: OperationsCache,
    private val sessions: SessionManager,
) : Control360Repository {
    private val role = session.account.role

    override suspend fun dashboard(): Read<Dashboard> = local {
        val visible = store.orders.filter(::canSee)
        val distribution = visible.groupingBy { it.value.status }.eachCount()
        val today = now().toLocalDate()
        val trend = (6 downTo 0).map { days ->
            val date = today.minusDays(days.toLong()).toString()
            TrendPoint(date, visible.count { it.value.created.startsWith(date) })
        }
        val todaysPayments = visible.mapNotNull { store.payments[it.value.id] }
            .filter { it.isPaid && it.created.startsWith(today.toString()) }
        Read(Dashboard(
            distribution.getOrDefault(OrderStatus.PENDING, 0),
            distribution.getOrDefault(OrderStatus.PREPARING, 0), store.products.size,
            store.products.count { it.lowStock }, distribution, trend, visible.take(5).map(::forRole),
            pendingAttendance = store.requests.count { it.request.status == RequestStatus.PENDING }.takeIf { role == Role.ADMIN },
            present = store.openShifts.size.takeIf { role == Role.ADMIN },
            paidToday = todaysPayments.sumOf { it.amount.toBigDecimal() }.toPlainString().takeIf { role.canUsePayments },
            paidCount = todaysPayments.size.takeIf { role.canUsePayments },
            openIncidents = store.incidents.count {
                (role == Role.ADMIN || it.owner == role) && it.value.status != IncidentStatus.RESOLVED
            }.takeIf { role.canUseIncidents },
            assigned = visible.count { it.value.status in setOf(OrderStatus.ACCEPTED, OrderStatus.PREPARING) }
                .takeIf { role == Role.WAREHOUSE },
            availableProducts = store.products.count { it.active && it.stock > 0 }.takeIf { role == Role.SELLER },
        ))
    }

    override suspend fun orders(query: String, status: OrderStatus?, page: Int, assignedToMe: Boolean): Read<Page<Order>> = local {
        val term = query.key()
        Read(store.orders.filter { entry ->
            val order = entry.value
            canSee(entry) && (!assignedToMe || role != Role.WAREHOUSE || entry.workerId == store.warehouseWorker.id) &&
                (status == null || order.status == status) &&
                (order.code.key().contains(term) || order.customer.key().contains(term) ||
                    order.items.any { line -> line.sku.key().contains(term) })
        }.map(::forRole).page(page))
    }

    override suspend fun order(id: Long): Read<Order> = local {
        val order = visibleOrder(id)
        visit(RecentKind.ORDER, id, order.value.code)
        Read(forRole(order))
    }

    override suspend fun transition(id: Long, action: OrderAction, worker: Long?, note: String): Order = local {
        val entry = visibleOrder(id)
        val order = entry.value
        if (action !in forRole(entry).actions) throw OperationError("Acción de ejemplo no disponible para tu rol.", 409)
        val assigneeId = when (action) {
            OrderAction.ACCEPT -> store.warehouseWorker.id
            OrderAction.ASSIGN -> store.operators.firstOrNull { it.id == worker }?.id ?: throw OperationError("Selecciona un operario.")
            else -> entry.workerId
        }
        if (action == OrderAction.CANCEL && note.isBlank()) throw OperationError("Indica el motivo.")
        val stamped = now().toString()
        val event = OrderEvent(id * 100 + order.history.size, action.status, session.account.name, note, stamped)
        val updated = entry.copy(workerId = assigneeId, value = order.copy(
            status = action.status, updated = stamped, history = order.history + event,
            assignee = store.operators.firstOrNull { it.id == assigneeId }?.name,
        ))
        store.orders[store.orders.indexOf(entry)] = updated
        if (action == OrderAction.CANCEL) {
            store.releaseReservation(order, stamped)
            store.payments[id]?.takeIf(Payment::isPaid)?.let { store.payments[id] = it.copy(status = "voided", voidReason = "Pedido cancelado: $note") }
        }
        val recipients = setOfNotNull(Role.ADMIN, entry.seller, Role.WAREHOUSE.takeIf { assigneeId == store.warehouseWorker.id })
        store.notify(recipients, "order_${action.status.code}", "${order.code} · ${action.status.label}", id)
        forRole(updated)
    }

    override suspend fun workers(): List<Worker> = local {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede asignar operarios.", 403)
        store.operators
    }

    override suspend fun payments(query: String, page: Int): Page<Payment> = local {
        if (!role.canUsePayments) throw OperationError("Tu rol no tiene acceso a cobros.", 403)
        val term = query.key()
        store.orders.filter(::canSee).mapNotNull { store.payments[it.value.id] }
            .filter { listOf(it.number, it.customer, it.reference, it.orderId.toString(), "PED-${it.orderId}").any { value -> value.key().contains(term) } }
            .sortedByDescending { it.id }.page(page)
    }

    override suspend fun recordPayment(orderId: Long, method: PaymentMethod, cashReceived: String?, reference: String): Payment = local {
        if (!role.canUsePayments) throw OperationError("Tu rol no puede registrar cobros.", 403)
        val order = visibleOrder(orderId).value
        val received = cashReceived?.cashAmount()
        val total = order.total.toBigDecimal()
        if (method == PaymentMethod.CASH && (received == null || received < total)) {
            throw OperationError("El efectivo debe cubrir el total del pedido.")
        }
        if (method != PaymentMethod.CASH && cashReceived != null) throw OperationError("Indica efectivo solo para ese medio de pago.")
        val cleanReference = reference.trim()
        val digits = cleanReference.filterNot { it.isWhitespace() || it == '-' }
        if (cleanReference.length > 60 || (digits.length in 13..19 && digits.all(Char::isDigit))) {
            throw OperationError("Usa una referencia interna, como OP-1234.")
        }
        val cash = received?.stripTrailingZeros()?.toPlainString()
        store.payments[orderId]?.let { existing ->
            if (existing.method == method.code && existing.cashReceived == cash && existing.reference == cleanReference) return@local existing
            throw OperationError("El pedido ya tiene un cobro registrado.", 409)
        }
        if (order.status == OrderStatus.CANCELLED) throw OperationError("El pedido está cancelado.", 409)
        val id = (store.payments.values.maxOfOrNull { it.id } ?: 0L) + 1
        Payment(
            id, paymentNumber(id), orderId, order.customer, session.account.name, method.code, order.total, cash,
            received?.subtract(total)?.toPlainString(), cleanReference, now().toString(), "paid",
        ).also { store.payments[orderId] = it }
    }

    override suspend fun voidPayment(id: Long, reason: String): Payment = local {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede anular cobros.", 403)
        if (reason.isBlank() || reason.length > 250) throw OperationError("Indica el motivo de la anulación.")
        val payment = store.payments.values.firstOrNull { it.id == id } ?: notFound()
        if (!payment.isPaid) throw OperationError("Este cobro ya está anulado.", 409)
        payment.copy(status = "voided", voidReason = reason.trim()).also { store.payments[payment.orderId] = it }
    }

    override suspend fun products(query: String, category: Long?, lowStock: Boolean, page: Int): Read<Page<Product>> =
        local {
            val term = query.key()
            Read(store.products.filter {
                (role != Role.SELLER || it.active) && (category == null || it.categoryId == category) && (!lowStock || it.lowStock) &&
                    (it.name.key().contains(term) || it.sku.key().contains(term) || it.barcode.orEmpty().contains(term))
            }.page(page))
        }

    override suspend fun categories(): Read<List<Category>> = local {
        Read(store.products.map { Category(it.categoryId, it.category) }.distinct().sortedBy { it.name })
    }

    override suspend fun warehouseLocations(): Read<List<WarehouseLocation>> = local {
        Read(store.locations.sortedWith(compareBy(WarehouseLocation::zone, WarehouseLocation::aisle, WarehouseLocation::shelf)))
    }

    override suspend fun warehouseProducts(): List<WarehouseProduct> = local {
        store.products.filter { role != Role.SELLER || it.active }
            .map { WarehouseProduct(it.id, it.name, it.sku, it.stock, it.locationId, it.location) }
    }

    override suspend fun product(id: Long): Read<Product> = local {
        val product = store.products.firstOrNull { it.id == id && (role != Role.SELLER || it.active) } ?: notFound()
        visit(RecentKind.PRODUCT, id, product.name)
        Read(product)
    }

    override suspend fun scan(code: String): Read<Product> = local {
        val product = store.products.firstOrNull { it.active && (it.barcode == code.trim() || it.sku.equals(code.trim(), true)) }
            ?: notFound("No hay un producto de ejemplo con este código.")
        Read(product)
    }

    override suspend fun adjustStock(id: Long, delta: Int, reason: String): StockAdjustment = local {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede ajustar el stock.")
        val index = store.products.indexOfFirst { it.id == id }
        val product = store.products.getOrNull(index) ?: notFound()
        val stock = product.stock.toLong() + delta
        if (stock !in 0..Int.MAX_VALUE.toLong()) throw OperationError("El stock quedaría fuera del rango permitido.")
        val movement = StockAdjustment(stock.toInt(), now().toString())
        store.products[index] = product.copy(stock = movement.balance, updated = movement.created)
        movement
    }

    override suspend fun incidents(status: IncidentStatus?, page: Int): Page<InventoryIncident> = local {
        if (!role.canUseIncidents) throw OperationError("Tu rol no tiene acceso a incidencias.", 403)
        store.incidents.filter { role == Role.ADMIN || it.owner == role }.map { it.value }
            .filter { status == null || it.status == status }.sortedByDescending { it.id }.page(page)
    }

    override suspend fun reportIncident(productId: Long?, kind: IncidentKind, description: String): InventoryIncident = local {
        if (!role.canUseIncidents) throw OperationError("Tu rol no puede reportar incidencias.", 403)
        val product = productId?.let { id -> store.products.firstOrNull { it.id == id } ?: notFound() }
        if (product == null && kind != IncidentKind.OTHER) throw OperationError("Selecciona el producto afectado.")
        if (description.isBlank() || description.length > 500) throw OperationError("Describe la incidencia en hasta 500 caracteres.")
        val id = (store.incidents.maxOfOrNull { it.value.id } ?: 0L) + 1
        val incident = InventoryIncident(id, product?.name, session.account.name, kind.code, description.trim(), IncidentStatus.OPEN, now().toString())
        store.incidents += DemoStore.DemoIncident(role, incident)
        store.notify(setOf(Role.ADMIN), "incident_reported", "Incidencia #$id · ${kind.label}")
        incident
    }

    override suspend fun reviewIncident(id: Long, status: IncidentStatus, note: String): InventoryIncident = local {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede revisar incidencias.", 403)
        val index = store.incidents.indexOfFirst { it.value.id == id }
        val entry = store.incidents.getOrNull(index) ?: notFound()
        if (entry.value.status?.canChangeTo(status) != true) throw OperationError("La incidencia ya se encuentra en ese estado o quedó resuelta.", 409)
        if (note.isBlank() || note.length > 500) throw OperationError("Escribe una nota de revisión.")
        val event = IncidentEvent(session.account.name, status, note.trim(), now().toString())
        val changed = entry.value.copy(status = status, history = entry.value.history + event)
        store.incidents[index] = entry.copy(value = changed)
        store.notify(setOf(entry.owner), "incident_reviewed", "Incidencia #$id · ${status.label}")
        changed
    }

    override suspend fun attendanceState(): AttendanceState = local {
        if (role == Role.ADMIN) throw OperationError("La jornada personal está disponible para el personal operativo.", 403)
        attendance()
    }

    override suspend fun attendanceRequests(page: Int, status: RequestStatus?): Page<AttendanceRequest> = local {
        store.requests.filter { role == Role.ADMIN || it.role == role }
            .map { it.request }.filter { status == null || it.status == status }
            .sortedByDescending { it.id }.page(page)
    }

    override suspend fun attendanceRecords(page: Int): Page<AttendanceRecord> = local {
        val open = store.openShifts.filter { role == Role.ADMIN || role == it.key }.values.map {
            AttendanceRecord(it.id, it.worker, it.shift, it.day, it.requested, null)
        }
        val closed = store.records.filter { role == Role.ADMIN || it.role == role }.map { it.record }
        (open + closed).sortedByDescending { it.clockIn }.page(page)
    }

    override suspend fun punch(action: Punch): AttendanceRequest = local {
        val state = attendance()
        if (!state.canRequest || (action == Punch.OUT) != state.open) {
            throw OperationError("Esta solicitud de ejemplo no está disponible.")
        }
        val id = (store.requests.maxOfOrNull { it.request.id } ?: 0) + 1
        val request = AttendanceRequest(
            id, session.account.name, store.shift(role).name, now().toLocalDate().toString(), action,
            RequestStatus.PENDING, now().toString(), null, null, null,
        )
        store.requests += DemoStore.DemoRequest(role, request)
        store.notify(setOf(Role.ADMIN), "attendance_requested", "${session.account.name} solicitó ${action.label.lowercase()}.")
        request
    }

    override suspend fun decide(id: Long, decision: RequestStatus, note: String): AttendanceRequest = local {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede revisar solicitudes.", 403)
        if (decision == RequestStatus.PENDING || (decision == RequestStatus.REJECTED && note.isBlank())) {
            throw OperationError("Indica una decisión y el motivo si rechazas la solicitud.")
        }
        val index = store.requests.indexOfFirst { it.request.id == id }
        val entry = store.requests.getOrNull(index) ?: notFound()
        if (entry.request.status != RequestStatus.PENDING) throw OperationError("La solicitud ya fue revisada.", 409)
        val updated = entry.request.copy(
            status = decision, note = note, decided = now().toString(), reviewer = session.account.name,
        )
        if (decision == RequestStatus.APPROVED) {
            if (updated.punch == Punch.IN) {
                store.openShifts[entry.role] = updated
            } else {
                val start = store.openShifts.remove(entry.role) ?: throw OperationError("La jornada ya se cerró.", 409)
                store.records += DemoStore.DemoRecord(entry.role, AttendanceRecord(
                    start.id, start.worker, start.shift, start.day, start.requested, updated.requested,
                ))
            }
        }
        store.requests[index] = entry.copy(request = updated)
        store.notify(setOf(entry.role), "attendance_${decision.code}", "Solicitud de ${updated.punch.label.lowercase()} ${decision.label.lowercase()}.")
        updated
    }

    override suspend fun notices(page: Int): Page<Notice> = local {
        store.notices.filter { role in it.recipients }.map { entry ->
            val value = entry.value
            val visibleOrder = value.orderId?.takeIf { id -> store.orders.any { it.value.id == id && canSee(it) } }
            value.copy(orderId = visibleOrder, readAt = entry.readBy[role])
        }.page(page)
    }

    override suspend fun markRead(id: Long?): Unit = local {
        store.notices.replaceAll {
            if (role in it.recipients && (id == null || it.value.id == id) && role !in it.readBy) {
                it.copy(readBy = it.readBy + (role to now().toString()))
            } else it
        }
    }

    override suspend fun recent(): List<Recent> =
        sessions.privateData(session) { cache.recent(session.scope) }

    override suspend fun customers(query: String, page: Int): Page<Customer> = local {
        requireOrderAccess()
        val term = query.key()
        store.customers.filter { it.name.key().contains(term) || it.document.key().contains(term) }.page(page)
    }

    override suspend fun createCustomer(input: CustomerInput): Customer = local {
        requireOrderAccess()
        // The practice workspace does not retain contact details or real documents.
        val name = input.name.trim()
        val document = input.document.trim()
        if (name.isBlank() || document.isBlank()) throw OperationError("Escribe un nombre y un documento de ejemplo.")
        if (store.customers.any { it.document.equals(document, ignoreCase = true) }) {
            throw OperationError("Ese documento de ejemplo ya está registrado.", 409)
        }
        val id = (store.customers.maxOfOrNull { it.id } ?: 0) + 1
        Customer(id, name, document).also(store.customers::add)
    }

    override suspend fun createOrder(submission: OrderSubmission): Order = local {
        requireOrderAccess()
        forRole(store.placeOrder(session.account, submission))
    }

    private fun requireOrderAccess() {
        if (!role.canCreateOrders) throw OperationError("Tu rol no permite registrar pedidos.", 403)
    }
    override suspend fun staff(): StaffDirectory = serverRequired()
    override suspend fun saveWorker(id: Long?, input: StaffInput): StaffProfile = serverRequired()
    override suspend fun saveAccount(id: Long?, input: StaffAccountInput): StaffAccount = serverRequired()
    override suspend fun saveProduct(id: Long?, input: ProductInput): Product = serverRequired()
    override suspend fun report(start: String, end: String): Read<Report> = serverRequired()

    private fun serverRequired(): Nothing = throw OperationError("Inicia sesión en el servidor para realizar esta operación.")

    override suspend fun assistantAvailability(path: String): AssistantAvailability =
        AssistantAvailability(false, "Disponible con una cuenta conectada.")

    override suspend fun ask(question: String, scope: AiScope, path: String): AssistantAnswer =
        throw AssistantNotConfigured()

    private fun canSee(entry: DemoStore.DemoOrder): Boolean = when (role) {
        Role.ADMIN -> true
        Role.SELLER -> entry.seller == role
        Role.WAREHOUSE -> entry.value.status == OrderStatus.PENDING || entry.workerId == store.warehouseWorker.id
    }

    private fun visibleOrder(id: Long): DemoStore.DemoOrder =
        store.orders.firstOrNull { it.value.id == id && canSee(it) } ?: notFound()

    private fun forRole(entry: DemoStore.DemoOrder): Order {
        val order = entry.value
        val actions = buildList {
            if (order.status == OrderStatus.PENDING) addAll(listOf(OrderAction.ACCEPT, OrderAction.ASSIGN))
            if (order.status == OrderStatus.ACCEPTED) add(OrderAction.PREPARE)
            if (order.status == OrderStatus.PREPARING) add(OrderAction.READY)
            if (order.status == OrderStatus.READY) add(OrderAction.DELIVER)
            if (order.status == OrderStatus.PENDING ||
                (role == Role.ADMIN && order.status !in setOf(OrderStatus.DELIVERED, OrderStatus.CANCELLED))
            ) add(OrderAction.CANCEL)
        }
        return order.copy(
            actions = actions.filter { it.allows(role) },
            payment = store.payments[order.id].takeIf { role.canUsePayments },
        )
    }

    private fun attendance(): AttendanceState {
        val pending = store.requests.any { it.role == role && it.request.status == RequestStatus.PENDING }
        return AttendanceState(
            role != Role.ADMIN, store.shift(role),
            role in store.openShifts, pending, role != Role.ADMIN && !pending,
        )
    }

    private suspend fun visit(kind: RecentKind, id: Long, title: String) {
        sessions.privateData(session) { attempt { cache.visit(session.scope, kind, id, title) } }
    }

    private suspend fun <T> local(block: suspend () -> T): T = store.lock.withLock {
        sessions.check(session)
        block().also { sessions.check(session) }
    }

    private fun notFound(message: String = "El registro de ejemplo no existe."): Nothing =
        throw OperationError(message, 404)

    private fun <T> List<T>.page(page: Int): Page<T> {
        val items = drop((page - 1) * 12).take(12)
        return Page(items, size, page * 12 < size)
    }

    private fun String.key(): String = Normalizer.normalize(trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
}

private fun now() = OffsetDateTime.now(ZoneId.of("America/Bogota"))
private fun paymentNumber(id: Long) = "C360-${id.toString().padStart(6, '0')}"

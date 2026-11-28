package com.tecsup.control360mobile.data.repository

import com.tecsup.control360mobile.data.local.OperationsCache
import com.tecsup.control360mobile.domain.*
import java.text.Normalizer
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class DemoStore {
    val lock = Mutex()
    val products = listOf(
        sample(1, "ABA-001", "Arroz extra · 5 kg", 38, 10, "Abarrotes", 1, "A · 01 · E2", "24.90", "7751001000018"),
        sample(2, "BEB-002", "Agua mineral · 625 ml", 6, 12, "Bebidas", 2, "B · 02 · E1", "1.90", "7751001000025"),
        sample(3, "LIM-001", "Detergente líquido · 1 L", 26, 8, "Limpieza", 3, "C · 01 · E3", "13.50", "7751001000032"),
        sample(4, "HOG-004", "Organizador multiuso", 14, 5, "Hogar", 4, "D · 03 · E1", "18.00", "7751001000049"),
        sample(5, "ABA-008", "Aceite vegetal · 1 L", 0, 10, "Abarrotes", 1, "A · 03 · E1", "8.90", "7751001000056"),
        sample(6, "BEB-006", "Jugo de naranja · 1 L", 20, 6, "Bebidas", 2, "B · 01 · E2", "6.50", "7751001000063"),
        sample(7, "LIM-007", "Jabón neutro · 500 ml", 4, 8, "Limpieza", 3, "C · 02 · E2", "7.30", "7751001000070"),
        sample(8, "HOG-011", "Paño de microfibra · 3 u", 18, 6, "Hogar", 4, "D · 01 · E4", "9.50", "7751001000087"),
        sample(9, "ABA-014", "Quinua blanca · 500 g", 17, 7, "Abarrotes", 1, "A · 02 · E1", "10.90", "7751001000094"),
        sample(10, "BEB-014", "Té helado · 500 ml", 12, 5, "Bebidas", 2, "B · 02 · E4", "3.90", "7751001000100"),
        sample(11, "LIM-011", "Limpiador cítrico · 900 ml", 31, 8, "Limpieza", 3, "C · 03 · E2", "10.20", "7751001000117"),
        sample(12, "ABA-021", "Pasta integral · 500 g", 22, 6, "Abarrotes", 1, "A · 01 · E3", "4.20", "7751001000124"),
        sample(13, "HOG-025", "Bolsa reutilizable grande", 3, 5, "Hogar", 4, "D · 02 · E1", "5.00", "7751001000131"),
        sample(14, "BEB-020", "Café tostado · 250 g", 15, 5, "Bebidas", 2, "B · 03 · E1", "16.00", "7751001000148"),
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
        Order(
            id, customer, "Ventas Demo", "Alex Demo".takeIf { status != OrderStatus.PENDING },
            status, total.toPlainString(), created, created, items = lines,
            history = buildList {
                add(OrderEvent(id * 100, OrderStatus.PENDING, "Ventas Demo", null, created))
                if (status != OrderStatus.PENDING) add(OrderEvent(id * 100 + 1, status, "Almacén Demo", null, created))
            },
        )
    }.toMutableList()
    val requests = mutableListOf(
        DemoRequest(
            Role.WAREHOUSE,
            AttendanceRequest(1, "Alex Demo", "Turno almacén", now().toLocalDate().minusDays(1).toString(),
                Punch.IN, RequestStatus.APPROVED, now().minusDays(1).toString(), now().minusDays(1).toString(),
                "Administración Demo", null),
        ),
    )
    val notices = mutableListOf(
        Notice(3, "new_order", "El pedido PED-1084 está pendiente de preparación.", 1084, null, now().toString(), null),
        Notice(2, "low_stock", "Agua mineral requiere reposición.", null, 2, now().minusMinutes(28).toString(), null),
        Notice(1, "order_ready", "El pedido PED-1080 está listo para entregar.", 1080, null,
            now().minusHours(3).toString(), now().minusHours(2).toString()),
    )
    val openShifts = mutableMapOf<Role, AttendanceRequest>()

    data class DemoRequest(val role: Role, val request: AttendanceRequest)

    private fun sample(
        id: Long, sku: String, name: String, stock: Int, min: Int, category: String,
        categoryId: Long, location: String, price: String, barcode: String,
    ) = Product(
        id, sku, barcode, name, "Artículo de ejemplo del catálogo de Control360.", category, categoryId,
        location, stock, min, price, true, now().toString(),
    )

    private fun Product.toLine(quantity: Int) = OrderItem(id, sku, name, quantity, location)
}

internal class DemoOperations(
    private val store: DemoStore,
    private val session: Session,
    private val cache: OperationsCache,
    private val sessions: SessionManager,
) : Control360Repository {
    private val role = session.account.role
    private val operators = listOf(Worker(1, "Alex Demo"))

    override suspend fun dashboard(): Read<Dashboard> = local {
        val distribution = store.orders.groupingBy { it.status }.eachCount()
        val today = now().toLocalDate()
        val trend = (6 downTo 0).map { days ->
            val date = today.minusDays(days.toLong()).toString()
            TrendPoint(date, store.orders.count { it.created.startsWith(date) })
        }
        Read(Dashboard(
            distribution.getOrDefault(OrderStatus.PENDING, 0),
            distribution.getOrDefault(OrderStatus.PREPARING, 0), store.products.size,
            store.products.count { it.lowStock }, distribution, trend, store.orders.take(5).map(::forRole),
        ))
    }

    override suspend fun orders(query: String, status: OrderStatus?, page: Int): Read<Page<Order>> = local {
        val term = query.key()
        Read(store.orders.filter {
            (status == null || it.status == status) &&
                (it.code.key().contains(term) || it.customer.key().contains(term) ||
                    it.items.any { line -> line.sku.key().contains(term) })
        }.map(::forRole).page(page))
    }

    override suspend fun order(id: Long): Read<Order> = local {
        val order = store.orders.firstOrNull { it.id == id } ?: notFound()
        visit(RecentKind.ORDER, id, order.code)
        Read(forRole(order))
    }

    override suspend fun transition(id: Long, action: OrderAction, worker: Long?, note: String): Order = local {
        val index = store.orders.indexOfFirst { it.id == id }
        val order = store.orders.getOrNull(index) ?: notFound()
        if (action !in forRole(order).actions) throw OperationError("Acción de ejemplo no disponible para tu rol.", 409)
        val assignee = when (action) {
            OrderAction.ACCEPT -> session.account.name
            OrderAction.ASSIGN -> operators.firstOrNull { it.id == worker }?.name
                ?: throw OperationError("Selecciona un operario.")
            else -> order.assignee
        }
        if (action == OrderAction.CANCEL && note.isBlank()) throw OperationError("Indica el motivo.")
        val stamped = now().toString()
        val event = OrderEvent(id * 100 + order.history.size, action.status, session.account.name, note, stamped)
        forRole(order.copy(
            status = action.status, updated = stamped, history = order.history + event, assignee = assignee,
        )).also { store.orders[index] = it }
    }

    override suspend fun workers(): List<Worker> = operators

    override suspend fun products(query: String, category: Long?, lowStock: Boolean, page: Int): Read<Page<Product>> =
        local {
            val term = query.key()
            Read(store.products.filter {
                (category == null || it.categoryId == category) && (!lowStock || it.lowStock) &&
                    (it.name.key().contains(term) || it.sku.key().contains(term) || it.barcode.orEmpty().contains(term))
            }.page(page))
        }

    override suspend fun categories(): Read<List<Category>> = local {
        Read(store.products.map { Category(it.categoryId, it.category) }.distinct().sortedBy { it.name })
    }

    override suspend fun product(id: Long): Read<Product> = local {
        val product = store.products.firstOrNull { it.id == id } ?: notFound()
        visit(RecentKind.PRODUCT, id, product.name)
        Read(product)
    }

    override suspend fun scan(code: String): Read<Product> = local {
        val product = store.products.firstOrNull { it.barcode == code.trim() || it.sku.equals(code.trim(), true) }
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

    override suspend fun attendanceState(): AttendanceState = local { attendance() }

    override suspend fun attendanceRequests(page: Int, status: RequestStatus?): Page<AttendanceRequest> = local {
        store.requests.filter { role == Role.ADMIN || it.role == role }
            .map { it.request }.filter { status == null || it.status == status }
            .sortedByDescending { it.id }.page(page)
    }

    override suspend fun attendanceRecords(page: Int): Page<AttendanceRecord> = local {
        val yesterday = now().toLocalDate().minusDays(1)
        val closed = AttendanceRecord(1, "Alex Demo", "Turno almacén", yesterday.toString(),
            "${yesterday}T08:03:00-05:00", "${yesterday}T16:58:00-05:00")
        val open = store.openShifts.filter { role == Role.ADMIN || role == it.key }.values.map {
            AttendanceRecord(it.id, it.worker, it.shift, it.day, it.requested, null)
        }
        (open + listOf(closed)).page(page)
    }

    override suspend fun punch(action: Punch): AttendanceRequest = local {
        val state = attendance()
        if (!state.canRequest || (action == Punch.OUT) != state.open) {
            throw OperationError("Esta solicitud de ejemplo no está disponible.")
        }
        val id = (store.requests.maxOfOrNull { it.request.id } ?: 0) + 1
        val request = AttendanceRequest(
            id, session.account.name, "Turno almacén", now().toLocalDate().toString(), action,
            RequestStatus.PENDING, now().toString(), null, null, null,
        )
        store.requests += DemoStore.DemoRequest(role, request)
        request
    }

    override suspend fun decide(id: Long, decision: RequestStatus, note: String): AttendanceRequest = local {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede revisar solicitudes.")
        val index = store.requests.indexOfFirst { it.request.id == id }
        val entry = store.requests.getOrNull(index) ?: notFound()
        if (entry.request.status != RequestStatus.PENDING) throw OperationError("La solicitud ya fue revisada.", 409)
        val updated = entry.request.copy(
            status = decision, note = note, decided = now().toString(), reviewer = session.account.name,
        )
        if (decision == RequestStatus.APPROVED) {
            if (updated.punch == Punch.IN) store.openShifts[entry.role] = updated
            else store.openShifts.remove(entry.role)
        }
        store.requests[index] = entry.copy(request = updated)
        updated
    }

    override suspend fun notices(page: Int): Page<Notice> = local { store.notices.page(page) }

    override suspend fun markRead(id: Long?): Unit = local {
        store.notices.replaceAll {
            if ((id == null || it.id == id) && it.readAt == null) it.copy(readAt = now().toString()) else it
        }
    }

    override suspend fun recent(): List<Recent> =
        sessions.privateData(session) { cache.recent(session.scope) }

    override suspend fun ask(question: String, scope: AiScope, path: String): AssistantAnswer =
        throw AssistantNotConfigured()

    private fun forRole(order: Order): Order {
        val actions = buildList {
            if (order.status == OrderStatus.PENDING) addAll(listOf(OrderAction.ACCEPT, OrderAction.ASSIGN))
            if (order.status == OrderStatus.ACCEPTED) add(OrderAction.PREPARE)
            if (order.status == OrderStatus.PREPARING) add(OrderAction.READY)
            if (order.status == OrderStatus.READY) add(OrderAction.DELIVER)
            if (order.status == OrderStatus.PENDING ||
                (role == Role.ADMIN && order.status !in setOf(OrderStatus.DELIVERED, OrderStatus.CANCELLED))
            ) add(OrderAction.CANCEL)
        }
        return order.copy(actions = actions.filter { it.allows(role) })
    }

    private fun attendance(): AttendanceState {
        val pending = store.requests.any { it.role == role && it.request.status == RequestStatus.PENDING }
        return AttendanceState(
            role != Role.ADMIN, Shift("Turno almacén", "08:00", "17:00", true),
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

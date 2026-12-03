package com.tecsup.control360mobile.domain

enum class Role(val code: String, val label: String) {
    ADMIN("admin", "Administración"),
    SELLER("seller", "Ventas"),
    WAREHOUSE("warehouse", "Almacén");

    internal val canCreateOrders: Boolean get() = this == SELLER

    internal val canUsePayments: Boolean get() = this != WAREHOUSE
    internal val canUseIncidents: Boolean get() = this != SELLER

    companion object {
        fun fromCode(code: String): Role = entries.firstOrNull { it.code == code }
            ?: throw OperationError("El servidor devolvió un rol no compatible.")
    }
}

data class Account(val id: Long, val username: String, val name: String, val role: Role)

data class Session(val account: Account, val server: String? = null, val firebaseUid: String? = null) {
    val isFirebase: Boolean get() = firebaseUid != null
    val isDemo: Boolean get() = server == null && !isFirebase
    val scope: String get() = if (firebaseUid != null) "firebase#${firebaseUid}:${account.role.code}"
    else "${server ?: "demo"}#${account.id}:${account.role.code}"
}

enum class OrderStatus(val code: String, val label: String) {
    PENDING("pending", "Pendiente"),
    ACCEPTED("accepted", "Aceptado"),
    PREPARING("preparing", "En preparación"),
    READY("ready", "Listo"),
    DISPATCHING("dispatching", "Confirmando entrega"),
    DELIVERED("delivered", "Entregado"),
    CANCELING("canceling", "Cancelación en curso"),
    CANCELLED("cancelled", "Cancelado"),
    UNKNOWN("", "Estado desconocido");

    companion object {
        fun fromCode(code: String): OrderStatus = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

enum class OrderAction(val code: String, val label: String, val status: OrderStatus) {
    ACCEPT("accept", "Aceptar pedido", OrderStatus.ACCEPTED),
    ASSIGN("assign", "Asignar operario", OrderStatus.ACCEPTED),
    PREPARE("prepare", "Iniciar preparación", OrderStatus.PREPARING),
    READY("ready", "Marcar como listo", OrderStatus.READY),
    DELIVER("deliver", "Confirmar entrega", OrderStatus.DELIVERED),
    CANCEL("cancel", "Cancelar pedido", OrderStatus.CANCELLED);

    fun allows(role: Role): Boolean = when (this) {
        ACCEPT -> role == Role.WAREHOUSE
        ASSIGN -> role == Role.ADMIN
        PREPARE, READY -> role != Role.SELLER
        DELIVER, CANCEL -> role != Role.WAREHOUSE
    }
}

data class Order(
    val id: Long,
    val customer: String,
    val seller: String,
    val assignee: String?,
    val status: OrderStatus,
    val total: String,
    val created: String,
    val updated: String,
    val actions: List<OrderAction> = emptyList(),
    val items: List<OrderItem> = emptyList(),
    val history: List<OrderEvent> = emptyList(),
    val payment: Payment? = null,
) {
    val code: String get() = "PED-${id.toString().padStart(4, '0')}"
    internal val canRecordPayment: Boolean get() = payment == null && status.canRecordPayment
}

internal val OrderStatus.canRecordPayment: Boolean
    get() = this in setOf(OrderStatus.PENDING, OrderStatus.ACCEPTED, OrderStatus.PREPARING, OrderStatus.READY, OrderStatus.DELIVERED)

data class OrderItem(
    val productId: Long,
    val sku: String,
    val name: String,
    val quantity: Int,
    val location: String?,
    val locationDetail: WarehouseLocation? = null,
    val storageLocationId: Long? = locationDetail?.id,
) {
    internal val locationLabel: String? get() = locationDetail?.label ?: location?.trim()?.takeIf(String::isNotEmpty)
}

internal fun Order.preparationList(): String = buildString {
    appendLine("Lista de preparación · $code")
    items.forEach { item ->
        appendLine()
        appendLine("${item.quantity} u. · ${item.name} (${item.sku})")
        appendLine(item.locationLabel ?: "Sin ubicación asignada")
    }
}.trimEnd()

data class OrderEvent(
    val id: Long,
    val status: OrderStatus,
    val actor: String?,
    val note: String?,
    val created: String,
)

data class Worker(val id: Long, val name: String)

data class Category(val id: Long, val name: String)

data class Product(
    val id: Long,
    val sku: String,
    val barcode: String?,
    val name: String,
    val description: String,
    val category: String,
    val categoryId: Long,
    val location: String?,
    val stock: Int,
    val minimum: Int,
    val price: String,
    val active: Boolean,
    val updated: String,
    val photoUrl: String? = null,
    val locationId: Long? = null,
    val heldStock: Int? = null,
) {
    val lowStock: Boolean get() = stock <= minimum
}

data class StockAdjustment(val balance: Int, val created: String)

data class TrendPoint(val date: String, val count: Int)

data class Dashboard(
    val pending: Int,
    val preparing: Int,
    val products: Int,
    val lowStock: Int,
    val statuses: Map<OrderStatus, Int>,
    val trend: List<TrendPoint>,
    val recent: List<Order>,
    val pendingAttendance: Int? = null,
    val present: Int? = null,
    val paidToday: String? = null,
    val paidCount: Int? = null,
    val openIncidents: Int? = null,
    val assigned: Int? = null,
    val activeWorkers: Int? = null,
    val late: Int? = null,
    val availableProducts: Int? = null,
    val registeredProducts: Int? = null,
    val registeredWorkers: Int? = null,
)

enum class Punch(val code: String, val label: String) {
    IN("in", "Entrada"), OUT("out", "Salida");

    companion object {
        fun fromCode(code: String): Punch = entries.firstOrNull { it.code == code }
            ?: throw OperationError("El servidor devolvió un tipo de asistencia no compatible.")
    }
}

enum class RequestStatus(val code: String, val label: String) {
    PENDING("pending", "Pendiente"), APPROVED("approved", "Aprobada"), REJECTED("rejected", "Rechazada");

    companion object {
        fun fromCode(code: String): RequestStatus = entries.firstOrNull { it.code == code }
            ?: throw OperationError("El servidor devolvió un estado de asistencia no compatible.")
    }
}

data class Shift(val name: String, val starts: String, val ends: String, val workingToday: Boolean)
data class AttendanceState(
    val linked: Boolean,
    val shift: Shift?,
    val open: Boolean,
    val pending: Boolean,
    val canRequest: Boolean,
    val completedToday: Boolean = false,
)

data class AttendanceRequest(
    val id: Long,
    val worker: String,
    val shift: String,
    val day: String,
    val punch: Punch,
    val status: RequestStatus,
    val requested: String,
    val decided: String?,
    val reviewer: String?,
    val note: String?,
)

data class AttendanceRecord(
    val id: Long,
    val worker: String,
    val shift: String,
    val day: String,
    val clockIn: String,
    val clockOut: String?,
    val lateMinutes: Int? = null,
    val extraMinutes: Int? = null,
)

data class Notice(
    val id: Long,
    val kind: String,
    val message: String,
    val orderId: Long?,
    val productId: Long?,
    val created: String,
    val readAt: String?,
)

data class Page<out T>(val items: List<T>, val count: Int, val hasNext: Boolean)
data class Read<out T>(val value: T, val cachedAt: Long? = null)
enum class RecentKind { ORDER, PRODUCT }
data class Recent(val kind: RecentKind, val id: Long, val title: String)

enum class AiScope(val code: String, val label: String) {
    INVENTORY("inventory", "Inventario"),
    ORDERS("orders", "Pedidos"),
    WAREHOUSE("warehouse", "Almacén"),
}

data class AssistantAvailability(val ready: Boolean, val message: String? = null)
data class AssistantAnswer(val text: String, val model: String, val sections: List<AssistantSection> = emptyList())
data class AssistantSection(val title: String, val lines: List<String>, val links: List<AssistantLink> = emptyList())

sealed interface AssistantLink {
    val label: String
    data class Shelf(val id: Long, val location: String, override val label: String) : AssistantLink
    data class Order(val id: Long, override val label: String) : AssistantLink
    data class Product(val id: Long, override val label: String) : AssistantLink
}

open class OperationError(message: String, val status: Int? = null, cause: Throwable? = null) :
    Exception(message, cause)

class AssistantNotConfigured(message: String = "Vendia IA requiere una cuenta conectada a Django.") :
    OperationError(message)

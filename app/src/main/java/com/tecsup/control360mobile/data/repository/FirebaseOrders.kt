package com.tecsup.control360mobile.data.repository

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Filter
import com.tecsup.control360mobile.domain.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import java.util.UUID

internal class FirebaseOrders(private val store: FirebaseStore, private val catalog: FirebaseCatalog) {
    private val orders get() = store.collection("pedidos")

    suspend fun list(assigned: Boolean = false): List<Order> {
        val query = when (store.role) {
            Role.ADMIN -> orders
            Role.SELLER -> orders.whereEqualTo("sellerUid", store.uid)
            Role.WAREHOUSE -> if (assigned) orders.whereEqualTo("workerUid", store.uid) else orders.where(Filter.or(
                Filter.equalTo("status", OrderStatus.PENDING.code),
                Filter.equalTo("workerUid", store.uid),
            ))
        }
        return store.rows(query).map { it.order() }.sortedByDescending(Order::created)
    }

    suspend fun order(id: Long): Order = coroutineScope {
        val snapshot = store.row("pedidos", id).required()
        val order = snapshot.order()
        val located = async { locateItems(order.items) }
        order.copy(history = history(id), items = located.await())
    }

    suspend fun noticeOrders(): List<Order> = coroutineScope {
        list(assigned = store.role == Role.WAREHOUSE)
            .filter { it.status != OrderStatus.PENDING && it.status != OrderStatus.UNKNOWN }
            .map { order -> async { order.copy(history = history(order.id)) } }.awaitAll()
    }

    private suspend fun history(id: Long): List<OrderEvent> =
        store.rows(store.doc("pedidos", id).collection("eventos")).map {
            OrderEvent(
                it.number("id"), OrderStatus.fromCode(it.text("status")),
                it.getString("actor"), it.getString("note"), it.time("createdAt"),
            )
        }.sortedBy(OrderEvent::created)

    suspend fun locateItems(items: List<OrderItem>): List<OrderItem> = coroutineScope {
        if (items.isEmpty()) return@coroutineScope items
        val products = async { catalog.productLocations(items.map(OrderItem::productId)) }
        val locations = catalog.locations().associateBy(WarehouseLocation::id)
        resolveOrderLocations(items, products.await(), locations)
    }

    suspend fun snapshot(id: Long): DocumentSnapshot = store.row("pedidos", id).required()

    suspend fun workers(): List<DocumentSnapshot> {
        store.requireAdmin()
        return store.rows(store.collection("personal").whereEqualTo("role", Role.WAREHOUSE.code))
            .filter { it.flag("active") }
    }

    suspend fun transition(id: Long, action: OrderAction, worker: Long?, note: String): Order {
        if (!action.allows(store.role) || action !in preparationActions) {
            throw OperationError("Esta acción no está habilitada en Firestore.", 403)
        }
        val assignedWorker = if (action == OrderAction.ASSIGN) {
            workers().singleOrNull { firebaseAccountId(it.id) == worker }
                ?: throw OperationError("Selecciona un operario activo.", 422)
        } else null
        val reference = store.doc("pedidos", id)
        val event = reference.collection("eventos").document(UUID.randomUUID().toString())
        val eventId = newDocumentId()
        store.transaction { transaction ->
            val current = transaction.get(reference).required()
            if (action !in current.actions()) throw OperationError("El pedido cambió de estado. Actualiza la ficha.", 409)
            val change = mutableMapOf<String, Any>(
                "status" to action.status.code, "updatedAt" to nowOnServer(), "eventId" to event.id,
            )
            if (action == OrderAction.ACCEPT || assignedWorker != null) {
                change["workerUid"] = assignedWorker?.id ?: store.uid
                change["worker"] = assignedWorker?.text("name") ?: store.name
            }
            transaction.update(reference, change)
            transaction.set(event, mapOf(
                "id" to eventId, "status" to action.status.code, "actorUid" to store.uid,
                "actor" to store.name, "note" to note.trim().take(200), "createdAt" to nowOnServer(),
            ))
        }
        return order(id)
    }

    suspend fun customers(query: String): List<Customer> =
        store.rows(store.collection("clientes")).map { Customer(it.number("id"), it.text("name"), it.text("document")) }
            .filter { query.isBlank() || it.name.contains(query, true) || it.document.contains(query, true) }
            .sortedBy { it.name.lowercase() }

    suspend fun createCustomer(input: CustomerInput): Customer {
        if (store.role != Role.SELLER) throw OperationError("Solo Ventas puede registrar clientes.", 403)
        val id = newDocumentId()
        val reference = store.doc("clientes", id)
        val customer = Customer(id, input.name.trim(), input.document.trim())
        store.access {
            reference.set(mapOf(
                "id" to id, "name" to customer.name, "document" to customer.document,
                "email" to input.email.trim(), "phone" to input.phone.trim(),
                "sellerUid" to store.uid, "createdAt" to nowOnServer(),
            )).await()
        }
        return customer
    }

    private fun DocumentSnapshot.order(): Order = Order(
        number("id"), text("customer"), text("seller"), getString("worker"),
        OrderStatus.fromCode(text("status")), number("totalCents").asPrice(),
        time("createdAt"), time("updatedAt"), actions(), items(),
    )

    private fun DocumentSnapshot.items(): List<OrderItem> =
        (get("items") as? List<*>).orEmpty().map { value ->
        val row = value as? Map<*, *> ?: throw OperationError("El pedido contiene un producto inválido.", 422)
        val productId = (row["productId"] as? Number)?.toLong()
        val quantity = (row["quantity"] as? Number)?.toInt()
        if (productId == null || quantity == null || quantity <= 0) {
            throw OperationError("El pedido contiene un producto inválido.", 422)
        }
        val locationId = (row["locationId"] as? Number)?.toLong()
        OrderItem(productId, row["sku"] as? String ?: "", row["name"] as? String ?: "", quantity,
            null, storageLocationId = locationId)
    }

    private fun DocumentSnapshot.actions(): List<OrderAction> {
        val status = OrderStatus.fromCode(text("status"))
        val own = text("workerUid") == store.uid
        val actions = when (store.role) {
            Role.ADMIN -> when (status) {
                OrderStatus.PENDING, OrderStatus.ACCEPTED -> listOf(OrderAction.ASSIGN) +
                    listOfNotNull(OrderAction.PREPARE.takeIf { status == OrderStatus.ACCEPTED && text("workerUid").isNotBlank() })
                OrderStatus.PREPARING -> listOf(OrderAction.READY)
                OrderStatus.READY, OrderStatus.DISPATCHING -> listOf(OrderAction.DELIVER)
                else -> emptyList()
            }
            Role.WAREHOUSE -> when {
                status == OrderStatus.PENDING -> listOf(OrderAction.ACCEPT)
                own && status == OrderStatus.ACCEPTED -> listOf(OrderAction.PREPARE)
                own && status == OrderStatus.PREPARING -> listOf(OrderAction.READY)
                else -> emptyList()
            }
            Role.SELLER -> listOfNotNull(OrderAction.DELIVER.takeIf { status in setOf(OrderStatus.READY, OrderStatus.DISPATCHING) })
        }
        val cancellable = getString("reservationId") != null && getLong("paymentId") == null && when (store.role) {
            Role.ADMIN -> status in setOf(OrderStatus.PENDING, OrderStatus.ACCEPTED, OrderStatus.PREPARING, OrderStatus.READY, OrderStatus.CANCELING)
            Role.SELLER -> status in setOf(OrderStatus.PENDING, OrderStatus.CANCELING)
            Role.WAREHOUSE -> false
        }
        return if (cancellable) actions + OrderAction.CANCEL else actions
    }

    private companion object {
        val preparationActions = setOf(OrderAction.ACCEPT, OrderAction.ASSIGN, OrderAction.PREPARE, OrderAction.READY, OrderAction.DELIVER)
    }
}

internal fun resolveOrderLocations(
    items: List<OrderItem>,
    productLocations: Map<Long, Long?>,
    locations: Map<Long, WarehouseLocation>,
): List<OrderItem> = items.map { item ->
    val id = productLocations.getOrDefault(item.productId, item.storageLocationId)
    val location = locations[id]
    item.copy(location = null, locationDetail = location, storageLocationId = location?.id)
}

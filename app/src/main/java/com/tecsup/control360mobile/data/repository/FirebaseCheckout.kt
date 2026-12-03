package com.tecsup.control360mobile.data.repository

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Transaction
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.OrderAction
import com.tecsup.control360mobile.domain.OrderSubmission
import com.tecsup.control360mobile.domain.Role
import java.util.UUID

internal data class PendingReservation(
    val id: String,
    val customer: String,
    val seller: String,
    val requested: Int,
    val held: Int,
    val releasing: Boolean,
)

internal class FirebaseCheckout(private val store: FirebaseStore) {
    private val reservations get() = store.collection("reservasPedidos")

    suspend fun submit(submission: OrderSubmission): Long {
        if (store.role != Role.SELLER) throw OperationError("Solo Ventas puede enviar pedidos.", 403)
        val requested = submission.lines.associate { it.productId.toString() to it.quantity.toLong() }
        if (!requestKey.matches(submission.requestKey) || submission.customerId <= 0 ||
            requested.size !in 1..30 || requested.size != submission.lines.size ||
            submission.lines.any { it.productId <= 0 || it.quantity !in 1..99_999 }
        ) throw OperationError("Revisa el cliente, los productos y las cantidades del pedido.", 422)

        val reference = reservations.document("${store.uid}~${submission.requestKey}")
        val orderId = newDocumentId()
        store.transaction { tx ->
            val existing = tx.get(reference)
            if (existing.exists()) {
                if (existing.number("customerId") != submission.customerId || existing.quantities() != requested) {
                    throw OperationError("La solicitud ya corresponde a otro pedido.", 409)
                }
            } else {
                val customer = tx.get(store.doc("clientes", submission.customerId)).required()
                tx.set(reference, mapOf(
                    "id" to reference.id, "orderId" to orderId, "requestKey" to submission.requestKey,
                    "sellerUid" to store.uid, "seller" to store.name, "customerId" to submission.customerId,
                    "customer" to customer.text("name"), "requested" to requested, "held" to emptyMap<String, Any>(),
                    "items" to emptyList<Any>(), "totalCents" to 0, "state" to "reserving",
                    "lastMovement" to null, "resolutionNote" to "", "createdAt" to nowOnServer(), "updatedAt" to nowOnServer(),
                ))
            }
        }
        return resume(reference.id)
    }

    suspend fun pending(): List<PendingReservation> {
        val query = if (store.role == Role.ADMIN) reservations.whereIn("state", listOf("reserving", "aborting"))
        else reservations.whereEqualTo("sellerUid", store.uid)
        return store.rows(query).filter { it.text("state") in setOf("reserving", "aborting") }.map {
            PendingReservation(it.id, it.text("customer"), it.text("seller"), it.quantities().size,
                it.holds().size, it.text("state") == "aborting")
        }
    }

    suspend fun resume(id: String): Long {
        if (store.role != Role.SELLER) throw OperationError("Solo el vendedor del pedido puede enviarlo.", 403)
        val reference = reservations.document(id)
        try {
            while (reserveNext(reference)) {
                // Cada partida se confirma junto con su movimiento de inventario.
            }
            return publish(reference)
        } catch (error: OperationError) {
            if (error.status !in setOf(403, 404, 422)) throw error
            // Una partida inválida no debe dejar existencias retenidas si es posible devolverlas.
            abandon(id)
            val result = store.row(reference).required()
            if (result.text("state") in confirmedStates) return result.number("orderId")
            if (result.text("state") != "aborted") throw OperationError("Reintenta la misma reserva.", 503)
            throw OperationError(error.message ?: "No se pudo reservar el pedido.", 422, error)
        }
    }

    suspend fun abandon(id: String) {
        val reference = reservations.document(id)
        val release = store.transaction { tx ->
            when (tx.get(reference).required().text("state")) {
                "reserving" -> {
                    tx.update(reference, state("aborting"))
                    true
                }
                "aborting" -> true
                else -> false
            }
        }
        if (!release) return
        while (settleNext(reference, "aborting", restore = true)) {
            // Se puede continuar con las partidas restantes tras un cierre de la app.
        }
        store.transaction { tx ->
            val draft = tx.get(reference).required()
            if (draft.text("state") == "aborting" && draft.holds().isEmpty()) tx.update(reference, state("aborted"))
        }
    }

    suspend fun finish(order: DocumentSnapshot, action: OrderAction, note: String) {
        val reservationId = order.getString("reservationId")
            ?: throw OperationError("El pedido importado requiere verificar su inventario de origen.", 409)
        val reference = reservations.document(reservationId)
        val cancel = action == OrderAction.CANCEL
        val processing = if (cancel) "canceling" else "dispatching"
        val completed = if (cancel) "cancelled" else "dispatched"
        val finalStatus = if (cancel) "cancelled" else "delivered"
        val begun = store.transaction { tx ->
            val current = tx.get(order.reference).required()
            val draft = tx.get(reference).required()
            when (draft.text("state")) {
                completed -> false
                processing -> true
                "published" -> {
                    if (cancel && current.getLong("paymentId") != null) {
                        throw OperationError("Anula el cobro antes de cancelar el pedido.", 409)
                    }
                    val allowed = if (cancel) {
                        current.text("status") in if (store.role == Role.ADMIN) adminCancellation else setOf("pending")
                    } else current.text("status") == "ready"
                    if (!allowed) throw OperationError("El pedido ya no admite esta acción.", 409)
                    tx.update(reference, state(processing) + ("resolutionNote" to note.trim().take(200)))
                    writeOrderStep(tx, order.reference, processing, note)
                    true
                }
                else -> throw OperationError("Termina primero la operación que está en curso.", 409)
            }
        }
        if (!begun) return
        while (settleNext(reference, processing, restore = cancel)) {
            // La entrega consume la reserva y la cancelación la devuelve al stock disponible.
        }
        store.transaction { tx ->
            val draft = tx.get(reference).required()
            if (draft.text("state") == completed) return@transaction
            tx.get(order.reference).required()
            if (draft.text("state") != processing || draft.holds().isNotEmpty()) {
                throw OperationError("Todavía quedan partidas por confirmar.", 503)
            }
            tx.update(reference, state(completed))
            writeOrderStep(tx, order.reference, finalStatus, draft.text("resolutionNote"))
        }
    }

    private suspend fun reserveNext(reference: DocumentReference): Boolean = store.transaction { tx ->
        val draft = tx.get(reference).required()
        if (draft.text("state") != "reserving") return@transaction false
        val holds = draft.holds()
        val next = draft.quantities().entries.firstOrNull { it.key !in holds } ?: return@transaction false
        val product = tx.get(store.doc("productos", next.key.toLong())).required()
        val quantity = next.value
        if (!product.flag("active") || product.number("stock") < quantity) {
            throw OperationError("Las existencias de ${product.text("name")} cambiaron. Revisa las cantidades.", 422)
        }
        val item = mapOf(
            "productId" to product.number("id"), "quantity" to quantity, "sku" to product.text("sku"),
            "name" to product.text("name"), "locationId" to product.getLong("locationId"), "priceCents" to product.number("priceCents"),
        )
        val movement = move(tx, reference, product, "reserve", -quantity, quantity)
        tx.update(reference, mapOf(
            "held" to holds + (next.key to item), "items" to draft.items() + item,
            "totalCents" to draft.number("totalCents") + quantity * product.number("priceCents"),
            "lastMovement" to movement, "updatedAt" to nowOnServer(),
        ))
        true
    }

    private suspend fun settleNext(reference: DocumentReference, state: String, restore: Boolean): Boolean =
        store.transaction { tx ->
            val draft = tx.get(reference).required()
            if (draft.text("state") != state) return@transaction false
            val holds = draft.holds()
            val next = holds.entries.firstOrNull() ?: return@transaction false
            val product = tx.get(store.doc("productos", next.key.toLong())).required()
            val quantity = (next.value["quantity"] as Number).toLong()
            val movement = move(tx, reference, product, if (restore) "release" else "dispatch",
                if (restore) quantity else 0, -quantity)
            tx.update(reference, mapOf("held" to holds - next.key, "lastMovement" to movement, "updatedAt" to nowOnServer()))
            true
        }

    private suspend fun publish(reference: DocumentReference): Long = store.transaction { tx ->
        val draft = tx.get(reference).required()
        val id = draft.number("orderId")
        when (draft.text("state")) {
            "published", "canceling", "cancelled", "dispatching", "dispatched" -> return@transaction id
            "aborted" -> throw OperationError("La reserva fue liberada. Puedes enviar el pedido nuevamente.", 409)
            "aborting" -> throw OperationError("Termina de liberar la reserva desde Reservas pendientes.", 503)
        }
        if (draft.holds().keys != draft.quantities().keys) {
            throw OperationError("No se confirmaron todas las partidas. Reintenta el envío.", 503)
        }
        val order = store.doc("pedidos", id)
        val event = newEvent(tx, order, "pending", "")
        tx.set(order, mapOf(
            "id" to id, "customerId" to draft.number("customerId"), "customer" to draft.text("customer"),
            "sellerUid" to draft.text("sellerUid"), "seller" to draft.text("seller"), "workerUid" to null, "worker" to null,
            "status" to "pending", "totalCents" to draft.number("totalCents"), "items" to draft.items(),
            "eventId" to event, "paymentId" to null, "reservationId" to reference.id,
            "createdAt" to nowOnServer(), "updatedAt" to nowOnServer(),
        ))
        tx.update(reference, state("published"))
        id
    }

    private fun move(
        tx: Transaction, draft: DocumentReference, product: DocumentSnapshot, kind: String, delta: Long, held: Long,
    ): String {
        val movement = store.collection("movimientosStock").document(UUID.randomUUID().toString())
        val previous = product.number("stock")
        val balance = previous + delta
        val heldBalance = (product.getLong("heldStock") ?: 0) + held
        if (balance < 0 || heldBalance < 0 || balance + heldBalance > Int.MAX_VALUE) {
            throw OperationError("El saldo del producto no permite esta operación.", 422)
        }
        val reason = when (kind) {
            "reserve" -> "Reserva de pedido"
            "release" -> "Devolución de reserva"
            else -> "Entrega de pedido"
        }
        tx.update(product.reference, mapOf(
            "stock" to balance, "heldStock" to heldBalance, "movementId" to movement.id, "updatedAt" to nowOnServer(),
        ))
        tx.set(movement, mapOf(
            "productId" to product.number("id"), "previous" to previous, "delta" to delta, "balance" to balance,
            "reason" to reason, "actorUid" to store.uid, "createdAt" to nowOnServer(),
            "kind" to kind, "reservationId" to draft.id, "heldDelta" to held,
        ))
        return movement.id
    }

    private fun writeOrderStep(tx: Transaction, order: DocumentReference, status: String, note: String) {
        val event = newEvent(tx, order, status, note)
        tx.update(order, mapOf("status" to status, "eventId" to event, "updatedAt" to nowOnServer()))
    }

    private fun newEvent(tx: Transaction, order: DocumentReference, status: String, note: String): String {
        val event = order.collection("eventos").document(UUID.randomUUID().toString())
        tx.set(event, mapOf(
            "id" to newDocumentId(), "status" to status, "actorUid" to store.uid, "actor" to store.name,
            "note" to note.trim().take(200), "createdAt" to nowOnServer(),
        ))
        return event.id
    }

    private fun state(state: String) = mapOf("state" to state, "updatedAt" to nowOnServer())

    @Suppress("UNCHECKED_CAST")
    private fun DocumentSnapshot.holds() = get("held") as Map<String, Map<String, Any?>>

    @Suppress("UNCHECKED_CAST")
    private fun DocumentSnapshot.quantities() = get("requested") as Map<String, Long>

    @Suppress("UNCHECKED_CAST")
    private fun DocumentSnapshot.items() = get("items") as List<Map<String, Any?>>

    private companion object {
        val requestKey = Regex("[a-f0-9-]{36}")
        val adminCancellation = setOf("pending", "accepted", "preparing", "ready")
        val confirmedStates = setOf("published", "canceling", "cancelled", "dispatching", "dispatched")
    }
}

package com.tecsup.control360mobile.data.repository

import com.google.firebase.firestore.DocumentSnapshot
import com.tecsup.control360mobile.domain.*

internal class FirebaseFinance(private val store: FirebaseStore) {
    suspend fun list(): List<Payment> {
        val payments = store.collection("cobros")
        val query = if (store.role == Role.ADMIN) payments else payments.whereEqualTo("sellerUid", store.uid)
        return store.rows(query).map { it.payment() }.sortedByDescending(Payment::created)
    }

    suspend fun current(orderId: Long): Payment? {
        val id = store.row("pedidos", orderId).required().getLong("paymentId") ?: return null
        return store.row("cobros", id).required().payment()
    }

    suspend fun record(orderId: Long, method: PaymentMethod, cash: String?, reference: String): Payment {
        if (!store.role.canUsePayments) throw OperationError("Tu cuenta no puede registrar cobros.", 403)
        val cashCents = if (method == PaymentMethod.CASH) {
            runCatching { cash?.cashAmount()?.movePointRight(2)?.longValueExact() }.getOrNull()
                ?: throw OperationError("Escribe el efectivo recibido.", 422)
        } else null
        if (method != PaymentMethod.CASH && reference.isBlank()) {
            throw OperationError("Escribe la referencia de la operación.", 422)
        }
        val newId = newDocumentId()
        val orderRef = store.doc("pedidos", orderId)
        val paymentRef = store.doc("cobros", newId)
        val paymentId = store.transaction { transaction ->
            val order = transaction.get(orderRef).required()
            val total = order.number("totalCents")
            val status = OrderStatus.fromCode(order.text("status"))
            if (status == OrderStatus.CANCELLED || status == OrderStatus.UNKNOWN || total <= 0L) {
                throw OperationError("El pedido no admite cobros.", 409)
            }
            order.getLong("paymentId")?.let { return@transaction it }
            if (cashCents != null && cashCents < total) throw OperationError("El efectivo recibido es menor al total.", 422)
            transaction.set(paymentRef, mapOf(
                "id" to newId, "orderId" to orderId, "sellerUid" to order.text("sellerUid"),
                "customer" to order.text("customer"), "cashierUid" to store.uid, "cashier" to store.name,
                "method" to method.code, "amountCents" to total, "cashCents" to cashCents,
                "changeCents" to cashCents?.minus(total), "reference" to reference.trim(),
                "status" to "paid", "createdAt" to nowOnServer(), "voidReason" to null, "voidAt" to null, "voidUid" to null,
            ))
            transaction.update(orderRef, mapOf("paymentId" to newId, "updatedAt" to nowOnServer()))
            newId
        }
        return store.row("cobros", paymentId).required().payment()
    }

    suspend fun void(id: Long, reason: String): Payment {
        store.requireAdmin()
        if (reason.isBlank()) throw OperationError("Indica el motivo de la anulación.", 422)
        val paymentRef = store.doc("cobros", id)
        store.transaction { transaction ->
            val payment = transaction.get(paymentRef).required()
            if (payment.text("status") == "voided") return@transaction
            val orderRef = store.doc("pedidos", payment.number("orderId"))
            if (transaction.get(orderRef).required().getLong("paymentId") != id) {
                throw OperationError("El pedido tiene otro cobro activo.", 409)
            }
            transaction.update(paymentRef, mapOf(
                "status" to "voided", "voidReason" to reason.trim(), "voidAt" to nowOnServer(), "voidUid" to store.uid,
            ))
            transaction.update(orderRef, mapOf("paymentId" to null, "updatedAt" to nowOnServer()))
        }
        return store.row("cobros", id).required().payment()
    }

    private fun DocumentSnapshot.payment() = Payment(
        number("id"), "COB-${number("id")}", number("orderId"), text("customer"), text("cashier"), text("method"),
        number("amountCents").asPrice(), getLong("cashCents")?.asPrice(), getLong("changeCents")?.asPrice(),
        text("reference"), time("createdAt"), text("status"), getString("voidReason"),
    )
}

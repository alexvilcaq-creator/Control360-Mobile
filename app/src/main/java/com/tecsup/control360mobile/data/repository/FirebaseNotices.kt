package com.tecsup.control360mobile.data.repository

import com.tecsup.control360mobile.domain.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await

internal class FirebaseNotices(
    private val store: FirebaseStore,
    private val orders: FirebaseOrders,
    private val attendance: FirebaseAttendance,
) {
    private val receipts get() = store.collection("lecturasAvisos").document(store.uid).collection("avisos")

    suspend fun list(): List<Notice> = coroutineScope {
        val orderUpdates = async { orders.noticeOrders().flatMap { orderNotices(it, store.role) } }
        val requests = async { attendance.requests(null) }
        val opened = async { store.rows(receipts).associate { it.id to it.time("readAt") } }
        val attendanceUpdates = requests.await().map { request ->
            val worker = if (store.role == Role.ADMIN) " de ${request.worker}" else ""
            notice(
                "attendance_${request.status.code}", request.id,
                "Solicitud de ${request.punch.label.lowercase()}$worker · ${request.status.label}",
                request.decided ?: request.requested,
            )
        }
        val updates = orderUpdates.await() + attendanceUpdates
        val reads = opened.await()
        updates.sortedByDescending(Notice::created).map { it.copy(readAt = reads[it.id.toString()]) }
    }

    suspend fun markRead(id: Long?) {
        val ids = id?.let { listOf(it) } ?: list().filter { it.readAt == null }.map(Notice::id)
        ids.chunked(100).forEach { group ->
            store.access {
                val batch = store.db.batch()
                group.forEach { batch.set(receipts.document(it.toString()), mapOf("readAt" to nowOnServer())) }
                batch.commit().await()
            }
        }
    }
}

internal fun orderNotices(order: Order, role: Role): List<Notice> {
    val events = order.history.filter { it.status != OrderStatus.UNKNOWN && it.created.isNotBlank() }
    val assignment = if (role == Role.WAREHOUSE) events.lastOrNull { it.status == OrderStatus.ACCEPTED } else null
    val change = events.zipWithNext().lastOrNull { (before, after) ->
        after.status != OrderStatus.PENDING && before.status != after.status
    }?.second
    return listOfNotNull(
        assignment?.let { notice("order_assigned", order.id, "${order.code} · Asignado a tu cuenta", it.created, order.id) },
        change?.takeUnless { assignment != null && it.status == OrderStatus.ACCEPTED }?.let {
            notice("order_${it.status.code}", order.id, "${order.code} · ${it.status.label}", it.created, order.id)
        },
    )
}

private fun notice(kind: String, id: Long, message: String, created: String, orderId: Long? = null) =
    Notice(firebaseAccountId("$kind:$id:$created"), kind, message, orderId, null, created, null)

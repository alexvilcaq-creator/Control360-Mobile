package com.tecsup.control360mobile.data.repository

import com.tecsup.control360mobile.domain.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await

internal class FirebaseNotices(
    private val store: FirebaseStore,
    private val catalog: FirebaseCatalog,
    private val orders: FirebaseOrders,
    private val attendance: FirebaseAttendance,
    private val incidents: FirebaseIncidents,
) {
    private val receipts get() = store.collection("lecturasAvisos").document(store.uid).collection("avisos")

    suspend fun list(): List<Notice> = coroutineScope {
        val products = async { catalog.list().filter { it.active && it.lowStock } }
        val orders = async { orders.list() }
        val requests = async { attendance.requests(null) }
        val issues = async { if (store.role.canUseIncidents) incidents.list(withHistory = true) else emptyList() }
        val opened = async { store.rows(receipts).associate { it.id to it.time("readAt") } }
        val updates = buildList {
            products.await().forEach { add(notice("stock_low", it.id, "${it.name} tiene ${it.stock} unidades.", it.updated, productId = it.id)) }
            orders.await().forEach { add(notice("order_${it.status.code}", it.id, "${it.code} · ${it.status.label}", it.updated, orderId = it.id)) }
            requests.await().forEach { add(notice("attendance_${it.status.code}", it.id,
                "Solicitud de ${it.punch.label.lowercase()} · ${it.status.label}", it.decided ?: it.requested)) }
            issues.await().forEach { add(notice("incident_${it.status?.code}", it.id,
                "${it.kindLabel} · ${it.status?.label.orEmpty()}", it.history.lastOrNull()?.created ?: it.created)) }
        }
        val reads = opened.await()
        updates.sortedByDescending(Notice::created).map { it.copy(readAt = reads[it.id.toString()]) }
    }

    suspend fun markRead(id: Long?) {
        list().filter { it.readAt == null && (id == null || it.id == id) }.chunked(100).forEach { group ->
            store.access {
                val batch = store.db.batch()
                group.forEach { batch.set(receipts.document(it.id.toString()), mapOf("readAt" to nowOnServer())) }
                batch.commit().await()
            }
        }
    }

    private fun notice(
        kind: String, id: Long, message: String, created: String, orderId: Long? = null, productId: Long? = null,
    ) = Notice(firebaseAccountId("$kind:$id:$created"), kind, message, orderId, productId, created, null)
}

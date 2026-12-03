package com.tecsup.control360mobile.data.repository

import com.google.firebase.firestore.DocumentSnapshot
import com.tecsup.control360mobile.domain.*
import kotlinx.coroutines.tasks.await
import java.util.UUID

internal class FirebaseIncidents(private val store: FirebaseStore) {
    suspend fun list(withHistory: Boolean = false): List<InventoryIncident> {
        val incidents = store.collection("incidencias")
        val query = if (store.role == Role.ADMIN) incidents else incidents.whereEqualTo("reporterUid", store.uid)
        return store.rows(query).map { snapshot ->
            val history = if (withHistory && !snapshot.text("eventId").isBlank()) {
                store.rows(snapshot.reference.collection("eventos")).map {
                    IncidentEvent(it.text("reviewer"), it.incidentStatus(), it.text("note"), it.time("createdAt"))
                }.sortedBy(IncidentEvent::created)
            } else emptyList()
            snapshot.incident(history)
        }.sortedByDescending(InventoryIncident::created)
    }

    suspend fun report(productId: Long?, kind: IncidentKind, description: String): InventoryIncident {
        if (!store.role.canUseIncidents) throw OperationError("Tu cuenta no puede registrar incidencias.", 403)
        val id = newDocumentId()
        val reference = store.doc("incidencias", id)
        val product = productId?.let { store.row("productos", it).required().text("name") }
        store.access {
            reference.set(mapOf(
                "id" to id, "productId" to productId, "product" to product, "reporterUid" to store.uid,
                "reporter" to store.name, "kind" to kind.code, "description" to description.trim(),
                "status" to IncidentStatus.OPEN.code, "createdAt" to nowOnServer(), "eventId" to null,
            )).await()
        }
        return store.row("incidencias", id).required().incident()
    }

    suspend fun review(id: Long, status: IncidentStatus, note: String): InventoryIncident {
        store.requireAdmin()
        val reference = store.doc("incidencias", id)
        val event = reference.collection("eventos").document(UUID.randomUUID().toString())
        store.transaction { transaction ->
            val current = transaction.get(reference).required()
            if (current.incidentStatus()?.canChangeTo(status) != true) {
                throw OperationError("La incidencia ya cambió de estado.", 409)
            }
            transaction.update(reference, mapOf("status" to status.code, "eventId" to event.id))
            transaction.set(event, mapOf(
                "status" to status.code, "reviewer" to store.name, "note" to note.trim().take(200), "createdAt" to nowOnServer(),
            ))
        }
        val snapshot = store.row("incidencias", id).required()
        val history = store.rows(reference.collection("eventos")).map {
            IncidentEvent(it.text("reviewer"), it.incidentStatus(), it.text("note"), it.time("createdAt"))
        }.sortedBy(IncidentEvent::created)
        return snapshot.incident(history)
    }

    private fun DocumentSnapshot.incidentStatus() = IncidentStatus.entries.firstOrNull { it.code == text("status") }

    private fun DocumentSnapshot.incident(history: List<IncidentEvent> = emptyList()) = InventoryIncident(
        number("id"), getString("product"), text("reporter"), text("kind"), text("description"),
        incidentStatus(), time("createdAt"), history,
    )
}

package com.tecsup.control360mobile.domain

enum class IncidentKind(val code: String, val label: String) {
    DAMAGED("damaged", "Producto dañado"), DISCREPANCY("discrepancy", "Diferencia de inventario"),
    LOST("lost", "Producto extraviado"), LOCATION("location", "Ubicación incorrecta"), OTHER("other", "Otro problema"),
}

enum class IncidentStatus(val code: String, val label: String) {
    OPEN("open", "Abierta"), REVIEW("review", "En revisión"), RESOLVED("resolved", "Resuelta");

    internal fun canChangeTo(status: IncidentStatus): Boolean = this != RESOLVED && status != OPEN && status != this
}

data class InventoryIncident(
    val id: Long,
    val product: String?,
    val reporter: String,
    val kind: String,
    val description: String,
    val status: IncidentStatus?,
    val created: String,
    val history: List<IncidentEvent> = emptyList(),
) {
    val kindLabel: String get() = IncidentKind.entries.firstOrNull { it.code == kind }?.label ?: kind
}

data class IncidentEvent(val reviewer: String, val status: IncidentStatus?, val note: String, val created: String)

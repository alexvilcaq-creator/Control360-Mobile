package com.tecsup.control360mobile.domain

internal enum class WorkSiteKind(val label: String) {
    STORE("Tienda"),
    WAREHOUSE("Almacén"),
    BRANCH("Sucursal"),
}

internal data class GeoPoint(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
    }
}

internal data class WorkSite(
    val id: String,
    val name: String,
    val kind: WorkSiteKind,
    val address: String,
    val point: GeoPoint?,
) {
    val directionsDestination: String
        get() = point?.let { "${it.latitude},${it.longitude}" } ?: address
}

internal data class WorkSiteDraft(
    val name: String = "",
    val kind: WorkSiteKind = WorkSiteKind.WAREHOUSE,
    val address: String = "",
    val latitude: String = "",
    val longitude: String = "",
) {
    fun toSite(id: String): WorkSite {
        val cleanName = name.trim()
        val cleanAddress = address.trim()
        if (cleanName.isEmpty() || cleanName.length > 70) {
            throw OperationError("Escribe un nombre de hasta 70 caracteres.")
        }
        if (cleanAddress.length > 240) throw OperationError("Usa una dirección de hasta 240 caracteres.")
        val point = if (latitude.isBlank() && longitude.isBlank()) {
            null
        } else {
            val lat = latitude.trim().replace(',', '.').toDoubleOrNull()
            val lng = longitude.trim().replace(',', '.').toDoubleOrNull()
            if (lat == null || lat !in -90.0..90.0 || lng == null || lng !in -180.0..180.0) {
                throw OperationError("La latitud debe estar entre −90 y 90 y la longitud entre −180 y 180.")
            }
            GeoPoint(lat, lng)
        }
        if (cleanAddress.isEmpty() && point == null) {
            throw OperationError("Escribe una dirección o las dos coordenadas.")
        }
        return WorkSite(id, cleanName, kind, cleanAddress, point)
    }
}

internal data class AddressMatch(val address: String, val point: GeoPoint)

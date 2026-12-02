package com.tecsup.control360mobile.domain

data class WarehouseLocation(val id: Long, val zone: String, val aisle: String, val shelf: String) {
    val label: String get() = "Zona $zone · Pasillo $aisle · Estante $shelf"

    internal val aisleCode: String get() = if (zone.length == 1 && zone[0].isLetter() && aisle.toIntOrNull() != null) {
        "${zone.uppercase()}${aisle.toInt()}"
    } else aisle

    internal fun matchesLabel(value: String): Boolean {
        val parts = listOf(zone, aisle, shelf).map(String::trim)
        val target = value.trim()
        return target == label || target == parts.joinToString(" / ") || target == parts.joinToString(" · ")
    }
}

data class WarehouseProduct(
    val id: Long,
    val name: String,
    val sku: String,
    val stock: Int,
    val locationId: Long?,
    val locationLabel: String?,
)

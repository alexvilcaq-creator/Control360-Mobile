package com.tecsup.control360mobile.domain

import java.util.Locale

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

internal fun WarehouseLocation.normalizedAddress(): WarehouseLocation {
    fun String.code() = trim().replace(Regex("\\s+"), " ").uppercase(Locale.ROOT)
    val zoneCode = zone.code().removePrefix("ZONA ")
    val aisleCode = aisle.code().removePrefix("PASILLO ")
    val number = aisleCode.removePrefix(zoneCode).trim().toIntOrNull()?.takeIf { it > 0 }
    return copy(zone = zoneCode, aisle = number?.toString()?.padStart(2, '0') ?: aisleCode,
        shelf = shelf.code().removePrefix("ESTANTE "))
}

internal val WarehouseLocation.addressKey: String
    get() = listOf(zone, aisle, shelf).joinToString("~") {
        it.lowercase(Locale.ROOT).replace("%", "%25").replace("~", "%7e").replace("/", "%2f")
    }

data class WarehouseProduct(
    val id: Long,
    val name: String,
    val sku: String,
    val stock: Int,
    val locationId: Long?,
    val locationLabel: String?,
)

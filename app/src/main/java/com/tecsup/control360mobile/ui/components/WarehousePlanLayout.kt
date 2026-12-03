package com.tecsup.control360mobile.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import com.tecsup.control360mobile.domain.WarehouseLocation
import java.util.Locale

internal data class PlanRack(
    val aisle: String,
    val lower: Boolean,
    val bounds: Rect,
    val locations: List<WarehouseLocation>,
) {
    val key = "$aisle/$lower"
    val description = "Pasillo $aisle · fila ${if (lower) "inferior" else "superior"}"
}

internal data class PlanZone(val name: String, val bounds: Rect, val racks: List<PlanRack>)

internal class WarehousePlanLayout(locations: List<WarehouseLocation>) {
    val width = 420f
    val height = 505f
    val walls = Rect(9f, 47f, 405f, 481f)
    val packing = Rect(89.5f, 335f, 282f, 398f)
    val dispatch = Rect(298.5f, 335f, 390f, 472f)
    val receiving = Rect(24f, 432f, 123.5f, 472f)

    private val byAisle = locations.distinctBy(WarehouseLocation::id).groupBy { it.referenceAisle() }
    val additionalLocations = byAisle[null].orEmpty()
    val zones = listOf(
        zone("A", Rect(24f, 61f, 192.5f, 178f), 89f, 141f),
        zone("B", Rect(221.5f, 61f, 390f, 178f), 89f, 141f),
        zone("C", Rect(24f, 200f, 192.5f, 311f), 228f, 280f),
        zone("D", Rect(221.5f, 200f, 390f, 311f), 228f, 280f),
    )
    private val racks = zones.flatMap(PlanZone::racks)

    fun rack(key: String?): PlanRack? = racks.firstOrNull { it.key == key }

    fun rackFor(locationId: Long?, preferredKey: String? = null): PlanRack? {
        if (locationId == null) return null
        val candidates = racks.filter { rack -> rack.locations.any { it.id == locationId } }
        return candidates.firstOrNull { it.key == preferredKey } ?: candidates.firstOrNull(PlanRack::lower)
    }

    private fun zone(name: String, bounds: Rect, upper: Float, lower: Float): PlanZone {
        val racks = listOf(upper, lower).flatMapIndexed { row, top ->
            (1..2).map { number ->
                val left = bounds.left + if (number == 1) 12.5f else 90f
                val aisle = "$name$number"
                PlanRack(aisle, row == 1, Rect(left, top, left + 65f, top + 27f), byAisle[aisle].orEmpty())
            }
        }
        return PlanZone(name, bounds, racks)
    }
}

private fun WarehouseLocation.referenceAisle(): String? {
    val block = zone.trim().uppercase(Locale.ROOT).removePrefix("ZONA ").trim()
    if (block !in setOf("A", "B", "C", "D")) return null
    val code = aisle.trim().uppercase(Locale.ROOT).removePrefix("PASILLO ").trim()
    val number = code.removePrefix(block).trim().toIntOrNull()?.takeIf { it in 1..2 } ?: return null
    return "$block$number"
}

internal data class WarehouseCamera(val zoom: Float = 1f, val origin: Offset = Offset.Zero) {
    fun scale(plan: WarehousePlanLayout, viewport: Size): Float =
        minOf(viewport.width / plan.width, viewport.height / plan.height) * zoom

    fun clamp(plan: WarehousePlanLayout, viewport: Size): WarehouseCamera {
        val factor = scale(plan, viewport)
        return copy(origin = Offset(
            limit(origin.x, viewport.width, plan.width * factor),
            limit(origin.y, viewport.height, plan.height * factor),
        ))
    }

    fun move(plan: WarehousePlanLayout, viewport: Size, multiplier: Float, pan: Offset, pivot: Offset): WarehouseCamera {
        val nextZoom = (zoom * multiplier).coerceIn(1f, 3f)
        val nextOrigin = pivot + (origin - pivot) * (nextZoom / zoom) + pan
        return WarehouseCamera(nextZoom, nextOrigin).clamp(plan, viewport)
    }

    fun focus(plan: WarehousePlanLayout, viewport: Size, point: Offset): WarehouseCamera {
        val camera = copy(zoom = maxOf(zoom, 1.35f))
        return camera.copy(origin = viewport.center - point * camera.scale(plan, viewport)).clamp(plan, viewport)
    }

    fun visibleBounds(plan: WarehousePlanLayout, viewport: Size): Rect {
        val factor = scale(plan, viewport)
        return Rect(-origin / factor, Size(viewport.width / factor, viewport.height / factor))
    }

    private fun limit(start: Float, viewport: Float, content: Float): Float =
        if (content <= viewport) (viewport - content) / 2f else start.coerceIn(viewport - content, 0f)
}

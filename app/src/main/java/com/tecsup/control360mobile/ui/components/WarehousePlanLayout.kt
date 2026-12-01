package com.tecsup.control360mobile.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import com.tecsup.control360mobile.domain.WarehouseLocation

internal data class PlanShelf(val location: WarehouseLocation, val bounds: Rect)
internal data class PlanZone(val name: String, val bounds: Rect, val shelves: List<PlanShelf>)

internal class WarehousePlanLayout(locations: List<WarehouseLocation>) {
    val width = 420f
    private val margin = 20f
    private val aisle = 24f
    private val zoneWidth = (width - 2 * margin - aisle) / 2
    val zones: List<PlanZone>
    val clearances: List<Float>
    val areaTop: Float
    val wallBottom: Float
    val height: Float

    init {
        val groups = locations.groupBy(WarehouseLocation::zone).entries.toList()
        var top = margin
        val paths = mutableListOf<Float>()
        zones = buildList {
            groups.chunked(2).forEach { pair ->
                val bottom = pair.mapIndexed { column, (name, shelves) ->
                    val left = margin + column * (zoneWidth + aisle)
                    zone(name, shelves, left, top).also { add(it) }.bounds.bottom
                }.max()
                paths += bottom + aisle / 2
                top = bottom + aisle
            }
        }
        clearances = paths
        areaTop = top
        wallBottom = areaTop + 150f
        height = wallBottom + 34f
    }

    private fun zone(name: String, locations: List<WarehouseLocation>, left: Float, top: Float): PlanZone {
        val padding = 9f
        val shelfWidth = (zoneWidth - 3 * padding) / 2
        val shelfHeight = 44f
        val shelves = locations.mapIndexed { index, location ->
            val x = left + padding + (index % 2) * (shelfWidth + padding)
            val y = top + 37f + (index / 2) * (shelfHeight + 19f)
            PlanShelf(location, Rect(x, y, x + shelfWidth, y + shelfHeight))
        }
        return PlanZone(name, Rect(left, top, left + zoneWidth, shelves.last().bounds.bottom + padding), shelves)
    }
}

internal data class WarehouseCamera(val zoom: Float = 1f, val origin: Offset = Offset.Zero) {
    fun scale(plan: WarehousePlanLayout, viewport: Size): Float = viewport.width / plan.width * zoom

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
        val camera = copy(zoom = maxOf(zoom, 1.28f))
        return camera.copy(origin = viewport.center - point * camera.scale(plan, viewport)).clamp(plan, viewport)
    }

    fun visibleBounds(plan: WarehousePlanLayout, viewport: Size): Rect {
        val factor = scale(plan, viewport)
        return Rect(-origin / factor, Size(viewport.width / factor, viewport.height / factor))
    }

    private fun limit(start: Float, viewport: Float, content: Float): Float =
        if (content <= viewport) (viewport - content) / 2f else start.coerceIn(viewport - content, 0f)
}

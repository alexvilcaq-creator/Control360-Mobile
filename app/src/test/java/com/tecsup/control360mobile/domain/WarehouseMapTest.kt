package com.tecsup.control360mobile.domain

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.tecsup.control360mobile.ui.components.WarehouseCamera
import com.tecsup.control360mobile.ui.components.WarehousePlanLayout
import com.tecsup.control360mobile.viewmodel.WarehouseCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehouseMapTest {
    @Test
    fun preparationListIncludesOnlyPickingDetailsAndSupportsLegacyLocations() {
        val shelf = WarehouseLocation(40, "A", "01", "E2")
        val order = Order(
            42, "Cliente de prueba", "Ventas", null, OrderStatus.ACCEPTED, "12.95", "", "",
            items = listOf(
                OrderItem(1, "ABA-001", "Arroz", 2, "A / 01 / E2", shelf),
                OrderItem(2, "LIM-001", "Detergente", 1, "C · 01 · E3"),
                OrderItem(3, "BEB-004", "Agua", 1, null),
            ),
        )

        val list = order.preparationList()
        assertTrue(list.contains("PED-0042"))
        assertTrue(list.contains("2 u. · Arroz (ABA-001)\nZona A · Pasillo 01 · Estante E2"))
        assertTrue(list.contains("C · 01 · E3"))
        assertTrue(list.contains("Sin ubicación asignada"))
        assertFalse(list.contains(order.customer))
        assertFalse(list.contains(order.total))
        assertTrue(shelf.matchesLabel("A / 01 / E2"))
        assertTrue(shelf.matchesLabel("A · 01 · E2"))
        assertFalse(shelf.matchesLabel("C / 01 / E2"))
    }

    @Test
    fun catalogJoinsByIdAndFindsNamesAndExactSkus() {
        val tea = WarehouseProduct(10, "Té frío", "BEB-010", 6, 701, "B / 2 / E1")
        val sugar = WarehouseProduct(12, "Azúcar", "ABA-012", 19, 702, "C / 2 / E1")
        val unplaced = WarehouseProduct(23, "Galletas", "ABA-023", 0, null, null)
        val catalog = WarehouseCatalog(listOf(tea, tea, sugar, unplaced))

        assertEquals(listOf(tea), catalog.at(701))
        assertEquals(listOf(sugar), catalog.at(702))
        assertTrue(catalog.at(999).isEmpty())
        assertEquals(listOf(tea), catalog.search("te frio"))
        assertEquals(listOf(sugar), catalog.search(" aba-012 "))
        assertEquals(listOf(unplaced), catalog.search("Galletas"))
    }

    @Test
    fun planKeepsDistinctShelvesAndCanFocusAZoneBeyondTheOverview() {
        val locations = (1L..32L).map { id ->
            WarehouseLocation(id, "Zona ${id / 6}", "02", "E${id % 6}")
        }
        val plan = WarehousePlanLayout(locations)
        val shelves = plan.zones.flatMap { it.shelves }
        assertEquals(locations.map { it.id }, shelves.map { it.location.id })
        assertEquals(shelves.size, shelves.map { it.bounds }.distinct().size)

        val viewport = Size(312f, 388f)
        val camera = WarehouseCamera().clamp(plan, viewport)
        val target = shelves.last().bounds.center
        assertFalse(camera.visibleBounds(plan, viewport).contains(target))
        val focused = camera.focus(plan, viewport, target)
        assertTrue(focused.visibleBounds(plan, viewport).contains(target))
        assertEquals(3f, focused.move(plan, viewport, 10f, Offset.Zero, Offset.Zero).zoom)
        assertEquals(1f, focused.move(plan, viewport, .01f, Offset.Zero, Offset.Zero).zoom)
    }
}

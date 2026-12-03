package com.tecsup.control360mobile.domain

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.tecsup.control360mobile.data.repository.resolveOrderLocations
import com.tecsup.control360mobile.ui.components.WarehouseCamera
import com.tecsup.control360mobile.ui.components.WarehousePlanLayout
import com.tecsup.control360mobile.viewmodel.WarehouseCatalog
import com.tecsup.control360mobile.viewmodel.resolveOrderShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehouseMapTest {
    @Test
    fun referenceShelvesReuseRegisteredAddressesAndShowProductsSharingA1() {
        val a1 = WarehouseLocation(401, "Zona A", "Pasillo A01", "Estante a1")
        val extra = WarehouseLocation(402, "A", "01", "E3")
        val registered = listOf(a1, extra)
        val remaining = missingReferenceShelves(registered)
        assertEquals(listOf("A2", "B1", "B2", "C1", "C2", "D1", "D2"), remaining.map(WarehouseLocation::shelf))
        assertTrue(missingReferenceShelves(registered + remaining).isEmpty())

        val plan = WarehousePlanLayout(registered + remaining.mapIndexed { index, shelf -> shelf.copy(id = 500L + index) })
        val first = WarehouseProduct(1, "Arroz", "ABA-001", 4, a1.id, a1.label)
        val second = WarehouseProduct(2, "Avena", "ABA-002", 3, a1.id, a1.label)
        val last = WarehouseProduct(3, "Aceite", "ABA-003", 2, extra.id, extra.label)
        val rack = checkNotNull(plan.rackFor(a1.id))
        val existing = rack.locations.single { it.referenceShelfName() == "A1" }
        assertEquals(401L, existing.id)
        assertEquals(listOf(first, second), WarehouseCatalog(listOf(first, second, last)).at(existing.id))
    }

    @Test
    fun currentProductLocationDrivesBothPickingAndTheMap() {
        val original = WarehouseLocation(40, "A", "01", "A1")
        val current = WarehouseLocation(41, "B", "02", "B1")
        val locations = listOf(original, current).associateBy(WarehouseLocation::id)
        val line = OrderItem(10, "BEB-010", "Té", 2, null)
        val products = WarehouseCatalog(listOf(WarehouseProduct(10, "Té", "BEB-010", 6, current.id, current.label)))

        assertEquals(current.id, products.at(current.id).single().locationId)
        val oldOrder = resolveOrderLocations(listOf(line), mapOf(10L to current.id), locations).single()
        assertEquals(current, resolveOrderShelf(locations.values.toList(), oldOrder.storageLocationId, oldOrder.locationLabel))
        assertEquals("B2", WarehousePlanLayout(locations.values.toList()).rackFor(oldOrder.storageLocationId)?.aisle)
        val saved = line.copy(locationDetail = original, storageLocationId = original.id)
        assertEquals(current.label, resolveOrderLocations(listOf(saved), mapOf(10L to current.id), locations).single().locationLabel)
        assertEquals(null, resolveOrderLocations(listOf(saved), mapOf(10L to null), locations).single().locationLabel)
        assertEquals(original.label, resolveOrderLocations(listOf(saved), emptyMap(), locations).single().locationLabel)
    }

    @Test
    fun alternateSpellingOfTheSameShelfUsesOneAddressKey() {
        val first = WarehouseLocation(30, "A", "01", "A1")
        val second = WarehouseLocation(31, " Zona a ", "Pasillo A1", "Estante a1")
        assertEquals(first.addressKey, second.normalizedAddress().addressKey)
        assertEquals("a~01~a1", first.addressKey)
    }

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
    fun referenceGeometryStaysFixedWhenFirestoreLocationsChange() {
        val first = WarehouseLocation(1, "B", "02", "E1")
        val second = WarehouseLocation(2, "Zona B", "Pasillo B02", "E4")
        val extraAisle = WarehouseLocation(3, "A", "03", "E2")
        val extraZone = WarehouseLocation(4, "E", "01", "E1")
        val initial = WarehousePlanLayout(listOf(first))
        val plan = WarehousePlanLayout(listOf(extraZone, second, first, extraAisle))
        val racks = plan.zones.flatMap { it.racks }

        assertEquals(listOf("A", "B", "C", "D"), plan.zones.map { it.name })
        assertEquals(initial.zones.map { it.bounds }, plan.zones.map { it.bounds })
        assertEquals(initial.zones.flatMap { it.racks }.map { it.bounds }, racks.map { it.bounds })
        assertEquals(16, racks.map { it.bounds }.distinct().size)
        assertEquals(listOf("A1", "A2", "A1", "A2"), plan.zones[0].racks.map { it.aisle })
        assertTrue(plan.zones[1].bounds.left > plan.zones[0].bounds.right)
        assertTrue(plan.zones[2].bounds.top > plan.zones[0].bounds.bottom)
        assertTrue(plan.dispatch.left > plan.packing.right && plan.receiving.top > plan.packing.bottom)
        assertEquals(setOf(extraAisle, extraZone), plan.additionalLocations.toSet())
        assertEquals(setOf(first, second), plan.rackFor(first.id)?.locations?.toSet())
        assertTrue(plan.rackFor(second.id)?.lower == true)
        assertTrue(plan.rackFor(first.id, "B2/false")?.lower == false)
        assertEquals(null, plan.rackFor(extraZone.id))
    }

    @Test
    fun cameraFitsReferenceAndFocusesTheActualOrderShelf() {
        val shelf = WarehouseLocation(40, "D", "02", "E2")
        val plan = WarehousePlanLayout(listOf(shelf))
        val viewport = Size(312f, 370f)
        val camera = WarehouseCamera().clamp(plan, viewport)
        val target = checkNotNull(plan.rackFor(shelf.id)).bounds.center
        assertTrue(camera.visibleBounds(plan, viewport).contains(target))
        assertTrue(camera.visibleBounds(plan, viewport).contains(plan.walls.bottomRight - Offset(1f, 1f)))
        val focused = camera.focus(plan, viewport, target)
        assertTrue(focused.visibleBounds(plan, viewport).contains(target))
        assertEquals(3f, focused.move(plan, viewport, 10f, Offset.Zero, Offset.Zero).zoom)
        assertEquals(1f, focused.move(plan, viewport, .01f, Offset.Zero, Offset.Zero).zoom)
        assertEquals(shelf, resolveOrderShelf(listOf(shelf), shelf.id, "Una etiqueta anterior"))
        assertEquals(shelf, resolveOrderShelf(listOf(shelf), 999, "D / 02 / E2"))
        assertEquals(null, resolveOrderShelf(listOf(shelf, shelf.copy(id = 41)), 999, "D / 02 / E2"))
    }
}

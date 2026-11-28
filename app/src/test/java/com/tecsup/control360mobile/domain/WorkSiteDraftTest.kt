package com.tecsup.control360mobile.domain

import org.junit.Assert.*
import org.junit.Test

class WorkSiteDraftTest {
    @Test
    fun addressOnlyKeepsItsAddressWithoutCreatingCoordinates() {
        val site = WorkSiteDraft("  Almacén principal  ", address = "  Dirección comercial registrada  ").toSite("stored")
        assertEquals("Almacén principal", site.name)
        assertNull(site.point)
        assertEquals("Dirección comercial registrada", site.directionsDestination)
    }

    @Test
    fun acceptsSignedDecimalCoordinatesWithoutAnAddress() {
        val site = WorkSiteDraft(
            "Punto verificado", kind = WorkSiteKind.BRANCH, latitude = "-90,0", longitude = "180.0",
        ).toSite("stored")
        assertEquals(GeoPoint(-90.0, 180.0), site.point)
        assertEquals("-90.0,180.0", site.directionsDestination)
    }

    @Test
    fun rejectsMissingIncompleteAndOutOfRangeCoordinates() {
        val draft = WorkSiteDraft("Almacén", address = "Dirección registrada")
        assertThrows(OperationError::class.java) { WorkSiteDraft("Almacén").toSite("stored") }
        assertThrows(OperationError::class.java) { draft.copy(latitude = "2").toSite("stored") }
        assertThrows(OperationError::class.java) { draft.copy(latitude = "90.01", longitude = "0").toSite("stored") }
        assertThrows(OperationError::class.java) { draft.copy(latitude = "0", longitude = "-180.01").toSite("stored") }
        assertThrows(OperationError::class.java) { draft.copy(latitude = "NaN", longitude = "0").toSite("stored") }
    }
}

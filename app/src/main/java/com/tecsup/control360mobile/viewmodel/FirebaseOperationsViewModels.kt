package com.tecsup.control360mobile.viewmodel

import com.tecsup.control360mobile.data.repository.FirebaseAttendance
import com.tecsup.control360mobile.data.repository.FirebaseCatalog
import com.tecsup.control360mobile.data.repository.FirebaseCatalogSettings
import com.tecsup.control360mobile.data.repository.FirebaseCheckout
import com.tecsup.control360mobile.data.repository.FirebaseOperations
import com.tecsup.control360mobile.data.repository.FirebaseShiftSchedule
import com.tecsup.control360mobile.data.repository.FirebaseStockMovement
import com.tecsup.control360mobile.data.repository.PendingReservation
import com.tecsup.control360mobile.domain.Customer
import com.tecsup.control360mobile.domain.CustomerInput
import com.tecsup.control360mobile.domain.Read

internal class FirebaseCatalogViewModel(private val catalog: FirebaseCatalog) :
    DetailViewModel<FirebaseCatalogSettings>({ Read(catalog.settings()) }) {
    fun addCategory(name: String) = change("Categoría registrada.") { current ->
        current.copy(categories = (current.categories + catalog.addCategory(name)).sortedBy { it.name.lowercase() })
    }

    fun addLocation(zone: String, aisle: String, shelf: String) = change("Ubicación registrada.") { current ->
        current.copy(locations = (current.locations + catalog.addLocation(zone, aisle, shelf)).sortedBy { it.label })
    }
}

internal class FirebaseMovementsViewModel(catalog: FirebaseCatalog, id: Long) :
    DetailViewModel<List<FirebaseStockMovement>>({ Read(catalog.movements(id)) })

internal class FirebaseReservationsViewModel(private val checkout: FirebaseCheckout) :
    DetailViewModel<List<PendingReservation>>({ Read(checkout.pending()) }) {
    fun resume(id: String) = change("Pedido enviado al almacén.") {
        checkout.resume(id)
        checkout.pending()
    }

    fun release(id: String) = change("Existencias devueltas.") {
        checkout.abandon(id)
        checkout.pending()
    }
}

internal class FirebaseShiftViewModel(private val attendance: FirebaseAttendance, private val uid: String) :
    DetailViewModel<FirebaseShiftSchedule?>({ Read(attendance.schedule(uid)) }) {
    fun save(schedule: FirebaseShiftSchedule) = change("Turno guardado.") {
        attendance.saveSchedule(uid, schedule)
        attendance.schedule(uid)
    }
}

internal class FirebaseCustomersViewModel(private val repository: FirebaseOperations) :
    DetailViewModel<List<Customer>>({ Read(repository.customerDirectory()) }) {
    fun create(input: CustomerInput) = change("Cliente registrado.") { customers ->
        (customers + repository.createCustomer(input)).sortedBy(Customer::name)
    }
}

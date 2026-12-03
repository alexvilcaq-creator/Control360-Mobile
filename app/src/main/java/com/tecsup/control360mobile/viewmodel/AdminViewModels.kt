package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.data.repository.FirebaseAccounts
import com.tecsup.control360mobile.data.repository.FirebaseAttendance
import com.tecsup.control360mobile.data.repository.FirebaseProfile
import com.tecsup.control360mobile.domain.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal data class ProductEditorData(
    val product: Product?,
    val categories: List<Category>,
    val locations: List<WarehouseLocation>,
)

internal class ProductEditorViewModel(private val repository: Control360Repository, private val id: Long?) :
    DetailViewModel<ProductEditorData>({
        coroutineScope {
            val categories = async { repository.categories() }
            val locations = async { repository.warehouseLocations() }
            val product = id?.let { async { repository.product(it) } }
            val groups = categories.await()
            val shelves = locations.await()
            val existing = product?.await()
            Read(
                ProductEditorData(existing?.value, groups.value, shelves.value),
                listOfNotNull(groups.cachedAt, shelves.cachedAt, existing?.cachedAt).minOrNull(),
            )
        }
    }) {
    fun save(input: ProductInput) = change("Producto guardado.") {
        it.copy(product = repository.saveProduct(id, input))
    }
}

internal class StaffViewModel(private val repository: Control360Repository) :
    DetailViewModel<StaffDirectory>({ Read(repository.staff()) }) {
    fun saveWorker(id: Long?, input: StaffInput) = change("Ficha de trabajador guardada.") { directory ->
        val profile = repository.saveWorker(id, input)
        directory.copy(profiles = (directory.profiles.filterNot { it.id == profile.id } + profile).sortedBy { it.name })
    }

    fun saveAccount(id: Long?, input: StaffAccountInput) = change("Cuenta guardada.") { directory ->
        val account = repository.saveAccount(id, input)
        directory.copy(accounts = (directory.accounts.filterNot { it.id == account.id } + account).sortedBy { it.name })
    }
}

internal data class FirebaseStaffDirectory(
    val profiles: List<FirebaseProfile>,
    val shifts: Map<String, AttendanceState>,
)

internal class FirebaseStaffViewModel(
    private val accounts: FirebaseAccounts, private val admin: FirebaseProfile, attendance: FirebaseAttendance,
) : DetailViewModel<FirebaseStaffDirectory>({
    coroutineScope {
        val profiles = async { accounts.directory(admin) }
        Read(FirebaseStaffDirectory(profiles.await(), attendance.states()))
    }
}) {
    fun setActive(uid: String, active: Boolean) = change(if (active) "Acceso activado." else "Acceso desactivado.") { people ->
        accounts.setStaffActive(admin, uid, active)
        people.copy(profiles = people.profiles.map { if (it.uid == uid) it.copy(active = active) else it })
    }

    fun edit(uid: String, name: String, role: Role) = change("Perfil actualizado.") { people ->
        accounts.editStaff(admin, uid, name, role)
        people.copy(profiles = people.profiles.map { if (it.uid == uid) it.copy(name = name.trim(), role = role) else it }
            .sortedBy(FirebaseProfile::name))
    }
}

internal class ReportsViewModel(private val repository: Control360Repository) : ViewModel() {
    private val _report = MutableStateFlow<Content<Report>>(Content.Loading)
    val report = _report.asStateFlow()
    val end = LocalDate.now()
    val start = end.withDayOfMonth(1)

    init { load(start.toString(), end.toString()) }

    fun load(start: String, end: String) {
        val first = runCatching { LocalDate.parse(start) }.getOrNull()
        val last = runCatching { LocalDate.parse(end) }.getOrNull()
        if (first == null || last == null || first.year < 1900 || last.year > 9998 ||
            ChronoUnit.DAYS.between(first, last) !in 0..365
        ) {
            _report.value = Content.Failed("Indica un período de hasta 366 días en formato AAAA-MM-DD.")
            return
        }
        _report.value = Content.Loading
        viewModelScope.launch {
            _report.value = attempt { repository.report(first.toString(), last.toString()) }.toContent()
        }
    }
}

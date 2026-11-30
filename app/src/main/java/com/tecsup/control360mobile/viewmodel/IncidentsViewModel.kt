package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.data.remote.NetworkError
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.Control360Repository
import com.tecsup.control360mobile.domain.IncidentKind
import com.tecsup.control360mobile.domain.IncidentStatus
import com.tecsup.control360mobile.domain.InventoryIncident
import com.tecsup.control360mobile.domain.Read
import com.tecsup.control360mobile.domain.Role
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class IncidentsViewModel(private val repository: Control360Repository, val role: Role) :
    PagedViewModel<IncidentStatus?, InventoryIncident>(null, { status, page -> Read(repository.incidents(status, page)) }) {

    private val _action = MutableStateFlow(ActionStatus())
    val action = _action.asStateFlow()

    fun clearAction() {
        if (!_action.value.running) _action.value = ActionStatus()
    }

    fun report(productId: Long?, kind: IncidentKind, description: String) {
        if (!role.canUseIncidents || description.isBlank()) return
        if (productId == null && kind != IncidentKind.OTHER) return
        save("Incidencia registrada.") { repository.reportIncident(productId, kind, description) }
    }

    fun review(incident: InventoryIncident, status: IncidentStatus, note: String) {
        if (role != Role.ADMIN || note.isBlank() || incident.status?.canChangeTo(status) != true) return
        save("Revisión registrada.") { repository.reviewIncident(incident.id, status, note) }
    }

    private fun save(message: String, submit: suspend () -> InventoryIncident) {
        if (_action.value.running) return
        _action.value = ActionStatus(running = true)
        viewModelScope.launch {
            _action.value = attempt(submit).fold(
                { ActionStatus(feedback = message) },
                { error -> ActionStatus(error = if (error is NetworkError) {
                    "Actualiza la lista para verificar el registro antes de volver a enviarlo."
                } else error.toUiMessage()) },
            )
            if (_action.value.feedback != null) refresh()
        }
    }
}

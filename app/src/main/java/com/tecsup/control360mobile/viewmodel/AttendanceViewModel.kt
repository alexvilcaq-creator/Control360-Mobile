package com.tecsup.control360mobile.viewmodel

import androidx.lifecycle.viewModelScope
import com.tecsup.control360mobile.data.remote.NetworkError
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class AttendanceTab { REQUESTS, RECORDS }
internal data class AttendanceFilters(
    val tab: AttendanceTab = AttendanceTab.REQUESTS,
    val pendingOnly: Boolean = false,
)

internal sealed interface AttendanceItem {
    data class Request(val value: AttendanceRequest) : AttendanceItem
    data class Record(val value: AttendanceRecord) : AttendanceItem
}

internal data class ActionStatus(val running: Boolean = false, val feedback: String? = null, val error: String? = null)

internal class AttendanceViewModel(
    private val repository: Control360Repository,
    val admin: Boolean,
) : PagedViewModel<AttendanceFilters, AttendanceItem>(AttendanceFilters(pendingOnly = admin), { filters, page ->
    val results = when (filters.tab) {
        AttendanceTab.REQUESTS -> repository.attendanceRequests(page, RequestStatus.PENDING.takeIf { filters.pendingOnly })
            .let { Page(it.items.map(AttendanceItem::Request), it.count, it.hasNext) }
        AttendanceTab.RECORDS -> repository.attendanceRecords(page)
            .let { Page(it.items.map(AttendanceItem::Record), it.count, it.hasNext) }
    }
    Read(results)
}) {
    private val _shift = MutableStateFlow<Content<AttendanceState>>(Content.Loading)
    val shift = _shift.asStateFlow()
    private val _action = MutableStateFlow(ActionStatus())
    val action = _action.asStateFlow()
    private var shiftRequest: Job? = null

    init { loadShift() }

    fun loadShift() {
        if (admin || shiftRequest?.isActive == true) return
        _shift.value = Content.Loading
        shiftRequest = viewModelScope.launch {
            _shift.value = attempt { Read(repository.attendanceState()) }.toContent()
        }
    }

    fun punch(action: Punch) {
        val state = (_shift.value as? Content.Ready)?.data ?: return
        if (admin || !state.canRequest || (action == Punch.OUT) != state.open) return
        act("Solicitud enviada para revisión.") { repository.punch(action) }
    }

    fun decide(id: Long, decision: RequestStatus, note: String) {
        if (!admin || decision == RequestStatus.PENDING) return
        if (decision == RequestStatus.REJECTED && note.isBlank()) return
        act("Revisión registrada por Control360.") { repository.decide(id, decision, note) }
    }

    private fun act(success: String, send: suspend () -> AttendanceRequest) {
        if (_action.value.running) return
        _action.value = ActionStatus(running = true)
        viewModelScope.launch {
            val result = attempt(send)
            _action.value = result.fold(
                { ActionStatus(feedback = success) },
                { error ->
                    ActionStatus(error = if (error is NetworkError) {
                        "Consulta el historial para verificar si la solicitud se registró antes de volver a enviarla."
                    } else error.toUiMessage())
                },
            )
            refresh()
            loadShift()
        }
    }
}

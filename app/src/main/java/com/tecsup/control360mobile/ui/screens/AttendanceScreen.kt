package com.tecsup.control360mobile.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.*
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.AttendanceItem
import com.tecsup.control360mobile.viewmodel.AttendanceTab
import com.tecsup.control360mobile.viewmodel.AttendanceViewModel

@Composable
internal fun AttendanceScreen(viewModel: AttendanceViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val shift by viewModel.shift.collectAsStateWithLifecycle()
    val action by viewModel.action.collectAsStateWithLifecycle()
    var punch by rememberSaveable { mutableStateOf<Punch?>(null) }
    var review by rememberSaveable { mutableStateOf<Long?>(null) }

    ScreenColumn(modifier) {
        IllustratedHeader(
            if (viewModel.admin) "Asistencia del personal" else "Mi asistencia",
            if (viewModel.admin) "Solicitudes y jornadas del personal" else "Consulta tu turno y registra solicitudes.",
            R.drawable.art_team, R.drawable.ic_attendance,
        )
        if (!viewModel.admin) {
            ContentPanel(shift, viewModel::loadShift) { current, _ ->
                ShiftPanel(current, action.running) { punch = it }
            }
        }
        action.feedback?.let { InfoLine(it, R.drawable.ic_check, Emerald) }
        action.error?.let { InfoLine(it, R.drawable.ic_warning, Coral) }
        if (action.running) LinearProgressIndicator(Modifier.fillMaxWidth())
        FilterRow {
            SelectFilter(if (viewModel.admin) "Solicitudes" else "Mis solicitudes", state.filters.tab == AttendanceTab.REQUESTS) {
                viewModel.filters(state.filters.copy(tab = AttendanceTab.REQUESTS))
            }
            SelectFilter(if (viewModel.admin) "Jornadas" else "Mis jornadas", state.filters.tab == AttendanceTab.RECORDS) {
                viewModel.filters(state.filters.copy(tab = AttendanceTab.RECORDS))
            }
            if (viewModel.admin && state.filters.tab == AttendanceTab.REQUESTS) {
                SelectFilter("Solo pendientes", state.filters.pendingOnly) {
                    viewModel.filters(state.filters.copy(pendingOnly = !state.filters.pendingOnly))
                }
            }
        }
        ContentPanel(state.content, viewModel::refresh) { items, _ ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeading("Historial", "Actualizar") { viewModel.refresh(); viewModel.loadShift() }
                if (items.isEmpty()) StatePanel(
                    "Sin registros de asistencia", "Las solicitudes y jornadas guardadas aparecerán aquí.",
                    R.drawable.ic_attendance,
                )
                items.forEach { item ->
                    when (item) {
                        is AttendanceItem.Request -> RequestCard(
                            item.value,
                            viewModel.admin && item.value.status == RequestStatus.PENDING && !action.running,
                        ) { review = item.value.id }
                        is AttendanceItem.Record -> RecordCard(item.value)
                    }
                }
                MoreButton(state.nextPage != null, state.loadingMore, state.moreError, viewModel::more)
            }
        }
    }
    punch?.let { request ->
        AlertDialog(
            onDismissRequest = { punch = null },
            title = { Text("Solicitar ${request.label.lowercase()}") },
            text = { Text("La solicitud se enviará a administración con la hora de registro.") },
            confirmButton = { TextButton({ punch = null; viewModel.punch(request) }) { Text("Enviar solicitud") } },
            dismissButton = { TextButton({ punch = null }) { Text("Volver") } },
        )
    }
    review?.let { request ->
        ReviewDialog({ review = null }) { decision, note ->
            review = null
            viewModel.decide(request, decision, note)
        }
    }
}

@Composable
private fun ShiftPanel(state: AttendanceState, busy: Boolean, onPunch: (Punch) -> Unit) {
    Panel(color = PanelHigh) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconTile(R.drawable.ic_attendance, Emerald, 45.dp)
                RowTitle(state.shift?.name ?: "Mi jornada", if (state.open) "Jornada abierta" else "Sin entrada abierta")
            }
            state.shift?.let {
                DataRow("Horario", "${it.starts.take(5)} – ${it.ends.take(5)}")
                if (!it.workingToday) Text("Día fuera del turno habitual.", color = Mist, style = MaterialTheme.typography.bodySmall)
            }
            when {
                !state.linked -> InfoLine("Pide a Administración que asigne tu ficha y turno desde Gestionar cuentas.", tint = Amber)
                state.pending -> InfoLine("Tienes una solicitud pendiente de revisión.", tint = Amber)
                state.completedToday -> InfoLine("Ya completaste la jornada de hoy.", R.drawable.ic_check, Emerald)
                state.canRequest -> {
                    val action = if (state.open) Punch.OUT else Punch.IN
                    PrimaryButton(
                        "Solicitar ${action.label.lowercase()}", { onPunch(action) },
                        Modifier.fillMaxWidth(), busy = busy, icon = R.drawable.ic_check,
                    )
                }
                else -> Text("Por ahora no hay una marcación disponible.", color = Mist, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun RequestCard(request: AttendanceRequest, canReview: Boolean, review: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconTile(R.drawable.ic_attendance, request.status.tint, 38.dp)
            RowTitle(request.punch.label, request.worker, Modifier.weight(1f))
            Tag(request.status.label, request.status.tint, dot = false)
        }
        Spacer(Modifier.height(7.dp))
        DataRow("Solicitud", formatDate(request.requested))
        DataRow("Turno", request.shift)
        request.decided?.let { DataRow("Revisión", formatDate(it)) }
        request.note?.takeIf { it.isNotBlank() }?.let { Text(it, color = Mist, style = MaterialTheme.typography.bodySmall) }
        if (canReview) TextButton(review) { Text("Revisar solicitud") }
    }
}

@Composable
private fun RecordCard(record: AttendanceRecord) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconTile(R.drawable.ic_calendar, Sky, 38.dp)
            RowTitle(formatDay(record.day), "${record.worker} · ${record.shift}", Modifier.weight(1f))
            Tag(if (record.clockOut == null) "Abierta" else "Cerrada", Sky)
        }
        Spacer(Modifier.height(7.dp))
        DataRow("Entrada", formatDate(record.clockIn))
        DataRow("Salida", record.clockOut?.let(::formatDate) ?: "Pendiente")
        record.lateMinutes?.takeIf { it > 0 }?.let { DataRow("Tardanza", "$it min") }
        record.extraMinutes?.takeIf { it > 0 }?.let { DataRow("Tiempo extra", "$it min") }
    }
}

@Composable
private fun ReviewDialog(dismiss: () -> Unit, confirm: (RequestStatus, String) -> Unit) {
    var approve by rememberSaveable { mutableStateOf(true) }
    var note by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Revisar solicitud") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterRow {
                    SelectFilter("Aprobar", approve) { approve = true }
                    SelectFilter("Rechazar", !approve) { approve = false }
                }
                OutlinedTextField(
                    note, { note = it.take(500) },
                    label = { Text(if (approve) "Observación (opcional)" else "Motivo del rechazo") }, maxLines = 4,
                )
            }
        },
        confirmButton = {
            TextButton(
                { confirm(if (approve) RequestStatus.APPROVED else RequestStatus.REJECTED, note) },
                enabled = approve || note.isNotBlank(),
            ) { Text("Confirmar revisión") }
        },
        dismissButton = { TextButton(dismiss) { Text("Volver") } },
    )
}

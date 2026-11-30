package com.tecsup.control360mobile.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.IncidentKind
import com.tecsup.control360mobile.domain.IncidentStatus
import com.tecsup.control360mobile.domain.InventoryIncident
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.ActionStatus
import com.tecsup.control360mobile.viewmodel.Content
import com.tecsup.control360mobile.viewmodel.IncidentsViewModel

@Composable
internal fun IncidentsScreen(viewModel: IncidentsViewModel, productId: Long?) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val action by viewModel.action.collectAsStateWithLifecycle()
    val admin = viewModel.role == Role.ADMIN
    var report by rememberSaveable(productId) { mutableStateOf(productId != null) }
    var reviewId by rememberSaveable { mutableStateOf<Long?>(null) }

    LaunchedEffect(action.feedback) {
        if (action.feedback != null) {
            report = false
            reviewId = null
        }
    }

    ScreenList {
        item("header") {
            IllustratedHeader(
                if (admin) "Revisión de incidencias" else "Mis incidencias",
                if (admin) "Revisa y resuelve los problemas reportados." else "Reporta problemas y consulta su estado.",
                R.drawable.warehouse_hero, R.drawable.ic_warning,
            )
        }
        item("report") {
            PrimaryButton(
                "Reportar incidencia", { viewModel.clearAction(); report = true }, Modifier.fillMaxWidth(),
                busy = action.running, icon = R.drawable.ic_warning,
            )
        }
        action.feedback?.let { item("feedback") { InfoLine(it, R.drawable.ic_check, Emerald) } }
        item("filter") {
            FilterRow {
                SelectFilter("Todas", state.filters == null) { viewModel.filters(null) }
                IncidentStatus.entries.forEach { status ->
                    SelectFilter(status.label, state.filters == status) { viewModel.filters(status) }
                }
            }
        }
        when (val content = state.content) {
            is Content.Ready -> {
                item("count") { SectionHeading("${state.total} incidencias", "Actualizar", viewModel::refresh) }
                if (content.data.isEmpty()) item("empty") {
                    StatePanel("Sin incidencias", "Los reportes de este estado aparecerán aquí.", R.drawable.ic_warning)
                }
                items(content.data.distinctBy { it.id }, key = { it.id }, contentType = { "incident" }) { incident ->
                    IncidentCard(incident, admin && !action.running && incident.status?.canChangeTo(IncidentStatus.RESOLVED) == true) {
                        viewModel.clearAction()
                        reviewId = incident.id
                    }
                }
                item("more") { MoreButton(state.nextPage != null, state.loadingMore, state.moreError, viewModel::more) }
            }
            Content.Loading, is Content.Failed -> item("status") {
                ContentPanel(content, viewModel::refresh) { _, _ -> }
            }
        }
    }

    if (report) {
        ReportIncidentDialog(productId != null, action, {
            report = false
            viewModel.clearAction()
        }) { kind, description -> viewModel.report(productId, kind, description) }
    }
    val incident = (state.content as? Content.Ready)?.data?.find { it.id == reviewId }
    if (admin && incident != null) {
        ReviewIncidentDialog(incident, action, {
            reviewId = null
            viewModel.clearAction()
        }) { status, note -> viewModel.review(incident, status, note) }
    }
}

@Composable
private fun IncidentCard(incident: InventoryIncident, canReview: Boolean, onReview: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val tint = when (incident.status) {
        IncidentStatus.RESOLVED -> Emerald
        IncidentStatus.REVIEW -> Sky
        IncidentStatus.OPEN -> Amber
        null -> Mist
    }
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                IconTile(R.drawable.ic_warning, tint, 38.dp)
                RowTitle(incident.kindLabel, incident.product ?: "Incidencia general", Modifier.weight(1f))
                Tag(incident.status?.label ?: "Desconocida", tint, dot = false)
            }
            Text(incident.description, style = MaterialTheme.typography.bodyMedium)
            Text("${incident.reporter} · ${formatDate(incident.created)}", color = Mist, style = MaterialTheme.typography.bodySmall)
            if (incident.history.isNotEmpty()) {
                TextButton({ expanded = !expanded }) { Text(if (expanded) "Ocultar revisiones" else "Ver revisiones") }
                if (expanded) incident.history.asReversed().forEach { event ->
                    HorizontalDivider(color = Border)
                    Text("${event.status?.label.orEmpty()} · ${event.reviewer}", style = MaterialTheme.typography.titleSmall)
                    Text(event.note, style = MaterialTheme.typography.bodyMedium)
                    Text(formatDate(event.created), color = Mist, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (canReview) TextButton(onReview) { Text("Revisar incidencia") }
        }
    }
}

@Composable
private fun ReportIncidentDialog(
    hasProduct: Boolean,
    action: ActionStatus,
    onDismiss: () -> Unit,
    onSubmit: (IncidentKind, String) -> Unit,
) {
    var kind by rememberSaveable { mutableStateOf(if (hasProduct) IncidentKind.DAMAGED else IncidentKind.OTHER) }
    var description by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!action.running) onDismiss() },
        title = { Text(if (hasProduct) "Reportar incidencia del producto" else "Reportar problema general") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hasProduct) {
                    FilterRow {
                        IncidentKind.entries.forEach { option -> SelectFilter(option.label, kind == option) { kind = option } }
                    }
                } else {
                    Text("Para reportar un artículo, abre su ficha en Inventario.", color = Mist)
                }
                OutlinedTextField(
                    description, { description = it.take(500) }, Modifier.fillMaxWidth(),
                    label = { Text("Describe el problema") }, maxLines = 4, enabled = !action.running,
                )
                action.error?.let { InfoLine(it, R.drawable.ic_warning, Coral) }
                if (action.running) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton({ onSubmit(kind, description) }, enabled = description.isNotBlank() && !action.running) { Text("Enviar reporte") }
        },
        dismissButton = { TextButton(onDismiss, enabled = !action.running) { Text("Volver") } },
    )
}

@Composable
private fun ReviewIncidentDialog(
    incident: InventoryIncident,
    action: ActionStatus,
    onDismiss: () -> Unit,
    onSubmit: (IncidentStatus, String) -> Unit,
) {
    val options = IncidentStatus.entries.filter { incident.status?.canChangeTo(it) == true }
    if (options.isEmpty()) return
    var status by rememberSaveable { mutableStateOf(options.first()) }
    var note by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!action.running) onDismiss() },
        title = { Text("Revisar incidencia") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(incident.description)
                FilterRow {
                    options.forEach { option -> SelectFilter(option.label, status == option) { status = option } }
                }
                OutlinedTextField(note, { note = it.take(500) }, label = { Text("Nota de revisión") }, maxLines = 4, enabled = !action.running)
                action.error?.let { InfoLine(it, R.drawable.ic_warning, Coral) }
                if (action.running) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton({ onSubmit(status, note) }, enabled = note.isNotBlank() && !action.running) { Text("Guardar revisión") }
        },
        dismissButton = { TextButton(onDismiss, enabled = !action.running) { Text("Volver") } },
    )
}
